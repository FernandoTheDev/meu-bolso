package br.com.fernandothedev.exemplo;

import static br.com.fernandothedev.exemplo.MainActivity.GREEN;
import static br.com.fernandothedev.exemplo.MainActivity.MUTED;
import static br.com.fernandothedev.exemplo.MainActivity.PRIMARY;
import static br.com.fernandothedev.exemplo.MainActivity.RED;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.security.KeyStore;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Open Finance pessoal via Pluggy Passport (uso do casal, sem servidor).
 *
 * Cada perfil cola as próprias credenciais do Passport. O Client Secret
 * fica criptografado com chave do Android Keystore, nunca em texto puro,
 * nunca no backup, no CSV ou em registro. A sincronização só lê: contas
 * e transações viram lançamentos locais e o app segue funcionando
 * offline com o que já sincronizou.
 *
 * A lógica de leitura/sinal/dedupe mora em PluggyImport, testável fora
 * do aparelho. Aqui ficam tela, HTTP e a aplicação nos dados do Bolso.
 */
public class OpenFinance {

    static final String PREF_CONFIG = "openfinance_config";
    static final String PREF_TOMBSTONES = "openfinance_tombstones";
    static final String SECRET_PREFIX = "openfinance_secret_";
    static final String KEY_ALIAS_PREFIX = "meu_bolso_openfinance_";
    static final Locale PT = new Locale("pt", "BR");

    final MainActivity a;
    final BolsoFeatures f;
    LinearLayout panelBody;
    final Map<String, TextView> statusViews = new HashMap<String, TextView>();
    String syncingProfileId = null;

    public OpenFinance(MainActivity activity, BolsoFeatures features) {
        this.a = activity;
        this.f = features;
    }

    SharedPreferences prefs() { return a.prefs; }

    // ---------- configuração por perfil ----------

    static class Config {
        String clientId = "";
        List<String> itemIds = new ArrayList<String>();
        long lastSync = 0;
        String lastStatus = "";
        boolean hasSecret = false;
        // Checkpoint por conta vinculada: último ponto de parada da
        // leitura incremental. Não é segredo; fica na configuração.
        Map<String, PluggyImport.Checkpoint> checkpoints =
                new LinkedHashMap<String, PluggyImport.Checkpoint>();

        boolean ready() {
            return !clientId.isEmpty() && hasSecret && !itemIds.isEmpty();
        }
    }

    Config configFor(String profileId) {
        Config cfg = new Config();
        try {
            JSONObject root = new JSONObject(prefs().getString(PREF_CONFIG, "{}"));
            JSONObject o = root.optJSONObject(profileId);
            if (o != null) {
                cfg.clientId = o.optString("clientId", "");
                cfg.lastSync = o.optLong("lastSync", 0);
                cfg.lastStatus = o.optString("lastStatus", "");
                cfg.checkpoints = PluggyImport.decodeCheckpoints(
                        o.optString("checkpoints", "{}"));
                JSONArray items = o.optJSONArray("itemIds");
                if (items != null) {
                    for (int i = 0; i < items.length(); i++) {
                        String id = items.optString(i, "").trim();
                        if (!id.isEmpty()) cfg.itemIds.add(id);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        cfg.hasSecret = prefs().contains(SECRET_PREFIX + profileId);
        return cfg;
    }

    void saveConfig(String profileId, Config cfg) {
        try {
            JSONObject root = new JSONObject(prefs().getString(PREF_CONFIG, "{}"));
            JSONObject o = new JSONObject();
            o.put("clientId", cfg.clientId);
            JSONArray items = new JSONArray();
            for (String id : cfg.itemIds) items.put(id);
            o.put("itemIds", items);
            o.put("lastSync", cfg.lastSync);
            o.put("lastStatus", cfg.lastStatus);
            o.put("checkpoints", PluggyImport.encodeCheckpoints(cfg.checkpoints));
            root.put(profileId, o);
            prefs().edit().putString(PREF_CONFIG, root.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static boolean anyConfigured(SharedPreferences prefs) {
        try {
            JSONObject root = new JSONObject(prefs.getString(PREF_CONFIG, "{}"));
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String profileId = keys.next();
                JSONObject o = root.optJSONObject(profileId);
                if (o != null && !o.optString("clientId", "").isEmpty()
                        && prefs.contains(SECRET_PREFIX + profileId)) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    // ---------- segredo no Android Keystore ----------

    SecretKey secretKey(String profileId, boolean create) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        String alias = KEY_ALIAS_PREFIX + profileId;
        if (ks.containsAlias(alias)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(alias, null)).getSecretKey();
        }
        if (!create) return null;
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }

    void storeSecret(String profileId, String secret) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(profileId, true));
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(secret.getBytes(Charset.forName("UTF-8")));
        byte[] packed = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
        prefs().edit().putString(SECRET_PREFIX + profileId,
                Base64.encodeToString(packed, Base64.NO_WRAP)).apply();
    }

    String readSecret(String profileId) throws Exception {
        String stored = prefs().getString(SECRET_PREFIX + profileId, null);
        if (stored == null) return null;
        SecretKey key = secretKey(profileId, false);
        if (key == null) throw new Exception("chave ausente");
        byte[] packed = Base64.decode(stored, Base64.NO_WRAP);
        if (packed.length <= 12) throw new Exception("segredo inválido");
        byte[] iv = new byte[12];
        System.arraycopy(packed, 0, iv, 0, 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] plain = cipher.doFinal(packed, 12, packed.length - 12);
        return new String(plain, Charset.forName("UTF-8"));
    }

    void deleteSecret(String profileId) {
        deleteSecret(prefs(), profileId);
    }

    static void deleteSecret(SharedPreferences prefs, String profileId) {
        prefs.edit().remove(SECRET_PREFIX + profileId).apply();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            String alias = KEY_ALIAS_PREFIX + profileId;
            if (ks.containsAlias(alias)) ks.deleteEntry(alias);
        } catch (Exception ignored) {
        }
    }

    /** Desconecta um perfil: apaga credenciais, mantém o que já importou. */
    void disconnect(String profileId) {
        clearProfile(prefs(), profileId);
    }

    public static void clearProfile(SharedPreferences prefs, String profileId) {
        deleteSecret(prefs, profileId);
        try {
            JSONObject root = new JSONObject(prefs.getString(PREF_CONFIG, "{}"));
            root.remove(profileId);
            prefs.edit().putString(PREF_CONFIG, root.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Apagar todos os dados também apaga credenciais e exclusões lembradas. */
    public static void clearAll(SharedPreferences prefs) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.remove(PREF_CONFIG).remove(PREF_TOMBSTONES);
        for (String key : new ArrayList<String>(prefs.getAll().keySet())) {
            if (key.startsWith(SECRET_PREFIX)) editor.remove(key);
        }
        editor.apply();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            java.util.Enumeration<String> aliases = ks.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (alias.startsWith(KEY_ALIAS_PREFIX)) ks.deleteEntry(alias);
            }
        } catch (Exception ignored) {
        }
    }

    // ---------- exclusões lembradas (tombstones) ----------

    public static Set<String> tombstones(SharedPreferences prefs) {
        Set<String> out = new HashSet<String>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(PREF_TOMBSTONES, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String ref = arr.optString(i, "");
                if (!ref.isEmpty()) out.add(ref);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static void saveTombstones(SharedPreferences prefs, Set<String> set) {
        JSONArray arr = new JSONArray();
        for (String ref : set) arr.put(ref);
        prefs.edit().putString(PREF_TOMBSTONES, arr.toString()).apply();
    }

    public static void addTombstone(SharedPreferences prefs, String refId) {
        if (refId == null || refId.isEmpty()) return;
        Set<String> set = tombstones(prefs);
        if (set.add(refId)) saveTombstones(prefs, set);
    }

    public static void removeTombstone(SharedPreferences prefs, String refId) {
        if (refId == null || refId.isEmpty()) return;
        Set<String> set = tombstones(prefs);
        if (set.remove(refId)) saveTombstones(prefs, set);
    }

    /** Tombstones vão no backup (não são segredo); credenciais nunca vão. */
    public static JSONArray tombstonesJson(SharedPreferences prefs) {
        JSONArray arr = new JSONArray();
        for (String ref : tombstones(prefs)) arr.put(ref);
        return arr;
    }

    public static void mergeTombstones(SharedPreferences prefs, JSONArray arr) {
        if (arr == null) return;
        Set<String> set = tombstones(prefs);
        boolean changed = false;
        for (int i = 0; i < arr.length(); i++) {
            String ref = arr.optString(i, "");
            if (!ref.isEmpty() && set.add(ref)) changed = true;
        }
        if (changed) saveTombstones(prefs, set);
    }

    // ---------- tela ----------

    public void openPanel() {
        LinearLayout content = f.openPanel("Open Finance",
                "Seus bancos no Bolso, somente leitura.");
        panelBody = a.col();
        content.addView(panelBody);
        fillPanel();
    }

    void fillPanel() {
        if (panelBody == null) return;
        panelBody.removeAllViews();
        statusViews.clear();

        boolean anyReady = false;
        for (Profile profile : a.profiles) {
            if (configFor(profile.id).ready()) anyReady = true;
        }
        if (!anyReady) {
            TextView intro = a.tvW("Cada pessoa conecta os próprios bancos "
                    + "no Pluggy Passport e cola as credenciais no perfil dela. "
                    + "Depois, é só puxar a tela inicial para baixo para "
                    + "sincronizar.", 13.5f, MUTED, 500);
            intro.setLineSpacing(a.dp(3), 1f);
            panelBody.addView(intro);
            a.addSpace(panelBody, 14);
            Button passport = a.bigButton("Abrir o Pluggy Passport", 1);
            passport.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        a.startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse(PluggyImport.PASSPORT_URL)));
                    } catch (Exception e) {
                        a.snack("Não achei um navegador para abrir o Passport");
                    }
                }
            });
            panelBody.addView(passport, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            a.addSpace(panelBody, 10);
            TextView steps = a.tvW("No Passport: conecte o banco, abra "
                    + "Acesso via API e copie Client ID, Client Secret e o "
                    + "itemId de cada banco.", 13, MUTED, 500);
            steps.setLineSpacing(a.dp(3), 1f);
            panelBody.addView(steps);
        }

        for (Profile profile : a.profiles) {
            a.addSpace(panelBody, anyReady ? 18 : 26);
            panelBody.addView(profileCard(profile));
        }

        a.addSpace(panelBody, 18);
        TextView note = a.tvW("O segredo fica criptografado neste aparelho "
                + "e não entra em backup. Evite lançar na mão dentro da conta "
                + "vinculada: o saldo é conferido com o banco a cada "
                + "sincronização.", 12.5f, MUTED, 500);
        note.setLineSpacing(a.dp(3), 1f);
        panelBody.addView(note);
        a.addSpace(panelBody, 8);
    }

    LinearLayout profileCard(final Profile profile) {
        final Config cfg = configFor(profile.id);
        LinearLayout wrap = a.col();
        LinearLayout head = a.row();
        head.addView(a.avatarView(profile, 40));
        LinearLayout mid = a.col();
        mid.setPadding(a.dp(12), 0, 0, 0);
        mid.addView(a.tvW(profile.name, 17, MainActivity.INK, 800));
        mid.addView(a.tvW(cfg.ready() ? "Conectado" : "Não configurado",
                12.5f, cfg.ready() ? GREEN : MUTED, 600));
        head.addView(mid, a.weightLp());
        wrap.addView(head);
        a.addSpace(wrap, 12);

        LinearLayout card = a.sectionCard();
        card.setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(16));

        // Na frente, só o essencial: última sincronização e o botão.
        final TextView status = a.tvW(statusText(cfg), 13, MUTED, 500);
        status.setLineSpacing(a.dp(3), 1f);
        card.addView(status);
        statusViews.put(profile.id, status);
        a.addSpace(card, 14);

        // Credenciais mascaradas e recolhidas: print de tela não mostra
        // identificador nenhum, e a tela não vira um formulário gigante.
        final LinearLayout credentialFields = a.col();
        f.fieldLabel(credentialFields, "Client ID");
        final EditText clientIdField = f.textField(credentialFields,
                "Client ID do Passport");
        clientIdField.setText(cfg.clientId);
        clientIdField.setSingleLine(true);
        clientIdField.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        a.addSpace(credentialFields, 14);

        f.fieldLabel(credentialFields, "Client Secret");
        final EditText secretField = f.textField(credentialFields, cfg.hasSecret
                ? "Salvo neste aparelho — deixe vazio para manter"
                : "Client Secret do Passport");
        secretField.setSingleLine(true);
        secretField.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        a.addSpace(credentialFields, 14);

        f.fieldLabel(credentialFields, "ItemIds dos bancos, um por linha");
        final EditText itemsField = f.textField(credentialFields,
                "itemId de cada banco conectado");
        itemsField.setSingleLine(false);
        itemsField.setMinLines(2);
        itemsField.setGravity(Gravity.TOP | Gravity.START);
        StringBuilder joined = new StringBuilder();
        for (String id : cfg.itemIds) {
            if (joined.length() > 0) joined.append('\n');
            joined.append(id);
        }
        itemsField.setText(joined.toString());
        itemsField.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        boolean syncing = profile.id.equals(syncingProfileId);
        Button save = a.bigButton(syncing ? "Sincronizando..."
                : (cfg.ready() ? "Sincronizar agora" : "Salvar e sincronizar"), 0);
        save.setEnabled(!syncing);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (credentialFields.getVisibility() == View.VISIBLE) {
                    if (saveFromFields(profile, clientIdField, secretField,
                            itemsField)) {
                        startSync(profile);
                    }
                } else {
                    startSync(profile);
                }
            }
        });
        card.addView(save, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (cfg.ready()) {
            credentialFields.setVisibility(View.GONE);
            a.addSpace(card, 6);
            final TextView toggle = a.tvW("Credenciais", 13.5f, PRIMARY, 700);
            toggle.setPadding(0, a.dp(8), 0, a.dp(8));
            a.pressEffect(toggle);
            toggle.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    boolean show = credentialFields.getVisibility() != View.VISIBLE;
                    credentialFields.setVisibility(show ? View.VISIBLE : View.GONE);
                    toggle.setText(show ? "Ocultar credenciais" : "Credenciais");
                    int type = show ? InputType.TYPE_CLASS_TEXT
                            : InputType.TYPE_CLASS_TEXT
                                    | InputType.TYPE_TEXT_VARIATION_PASSWORD;
                    clientIdField.setInputType(type);
                    itemsField.setInputType(type);
                }
            });
            card.addView(toggle);
        }
        card.addView(credentialFields);

        if (cfg.ready()) {
            // Conferência do mês recolhida: abre só quando ele quer conferir.
            final LinearLayout check = monthCheckCard(profile);
            check.setVisibility(View.GONE);
            final TextView checkToggle = a.tvW("Conferência do mês",
                    13.5f, PRIMARY, 700);
            checkToggle.setPadding(0, a.dp(8), 0, a.dp(8));
            a.pressEffect(checkToggle);
            checkToggle.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    boolean show = check.getVisibility() != View.VISIBLE;
                    check.setVisibility(show ? View.VISIBLE : View.GONE);
                    checkToggle.setText(show ? "Ocultar conferência"
                            : "Conferência do mês");
                }
            });
            card.addView(checkToggle);
            card.addView(check);
        }

        if (cfg.ready() || cfg.hasSecret || !cfg.clientId.isEmpty()) {
            a.addSpace(card, 10);
            final TextView disconnect = a.tvW("Desconectar", 13, RED, 600);
            disconnect.setPadding(0, a.dp(6), 0, a.dp(6));
            a.pressEffect(disconnect);
            disconnect.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    a.confirmSheet(R.drawable.ic_trash,
                            "Desconectar " + profile.name + "?",
                            "As credenciais do Passport deste perfil serão "
                                    + "apagadas deste aparelho. Contas e "
                                    + "lançamentos já sincronizados ficam.",
                            "Desconectar", true, new Runnable() {
                                public void run() {
                                    disconnect(profile.id);
                                    a.dirty.add(TabKind.PROFILE);
                                    fillPanel();
                                    a.snack("Open Finance de " + profile.name
                                            + " desconectado");
                                }
                            });
                }
            });
            card.addView(disconnect);
        }
        wrap.addView(card);
        return wrap;
    }

    /**
     * Conferência do mês atual para fechar a conta com o banco sem
     * adivinhar: total de gastos do fluxo, quanto está em Outros e os
     * maiores lançamentos em Outros, tocáveis para recategorizar ou
     * marcar como movimentação interna. Mês pela data do lançamento.
     */
    LinearLayout monthCheckCard(final Profile profile) {
        long now = System.currentTimeMillis();
        String[] months = {"janeiro", "fevereiro", "março", "abril", "maio",
                "junho", "julho", "agosto", "setembro", "outubro",
                "novembro", "dezembro"};
        int monthIdx = PluggyImport.monthIndex(now) % 12;
        long flowOut = 0, flowIn = 0, excludedIn = 0, excludedOut = 0;
        final List<Tx> month = new ArrayList<Tx>();
        final List<Tx> outros = new ArrayList<Tx>();
        Map<String, Long> excludedReasons =
                new LinkedHashMap<String, Long>();
        for (Tx t : a.txs) {
            if (!profile.id.equals(t.profileId)) continue;
            if (!PluggyImport.sameMonth(t.ts, now)) continue;
            month.add(t);
            if (a.countable(t)) {
                if (t.income) flowIn += t.cents; else flowOut += t.cents;
                if (t.catKind == CategoryKind.OUTROS) outros.add(t);
            } else {
                if (t.income) excludedIn += t.cents;
                else excludedOut += t.cents;
                String reason = a.auditReason(t);
                Long v = excludedReasons.get(reason);
                excludedReasons.put(reason, (v == null ? 0 : v) + t.cents);
            }
        }
        Collections.sort(month, new Comparator<Tx>() {
            public int compare(Tx x, Tx y) {
                if (y.ts != x.ts) return y.ts > x.ts ? 1 : -1;
                return y.cents > x.cents ? 1 : (y.cents < x.cents ? -1 : 0);
            }
        });
        Collections.sort(outros, new Comparator<Tx>() {
            public int compare(Tx x, Tx y) {
                return y.cents > x.cents ? 1 : (y.cents < x.cents ? -1 : 0);
            }
        });
        LinearLayout box = a.col();
        box.setBackground(a.rounded(MainActivity.TONAL, 16));
        box.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(14));
        box.addView(a.tvW(months[monthIdx].substring(0, 1).toUpperCase(PT)
                + months[monthIdx].substring(1), 15, MainActivity.INK, 800));
        a.addSpace(box, 8);
        box.addView(a.tvW("Receitas contadas  " + a.money(flowIn)
                + "  •  excluídas  " + a.money(excludedIn), 13,
                MainActivity.INK, 600));
        a.addSpace(box, 4);
        box.addView(a.tvW("Gastos contados  " + a.money(flowOut)
                + "  •  excluídos  " + a.money(excludedOut), 13,
                MainActivity.INK, 600));
        if (!excludedReasons.isEmpty()) {
            a.addSpace(box, 8);
            box.addView(a.tvW("Fora dos indicadores, por motivo", 12.5f,
                    MUTED, 700));
            for (Map.Entry<String, Long> e : excludedReasons.entrySet()) {
                a.addSpace(box, 3);
                box.addView(a.wrapLabel(a.tvW(e.getKey() + "  "
                        + a.money(e.getValue()), 12, MUTED, 500)));
            }
        }
        if (outros.isEmpty()) {
            a.addSpace(box, 8);
            box.addView(a.tvW("Nada em Outros.", 13, MUTED, 500));
        } else {
            addCheckList(box, "Maiores em Outros — toque para ajustar",
                    outros, 6);
        }

        // Auditoria por lançamento: entra ou não entra, categoria e
        // motivo, lendo a mesma regra única dos indicadores.
        a.addSpace(box, 14);
        final LinearLayout auditBox = a.col();
        auditBox.setVisibility(View.GONE);
        final TextView auditToggle = a.tvW("Auditoria do mês",
                13.5f, PRIMARY, 700);
        auditToggle.setPadding(0, a.dp(8), 0, a.dp(8));
        a.pressEffect(auditToggle);
        auditToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = auditBox.getVisibility() != View.VISIBLE;
                auditBox.setVisibility(show ? View.VISIBLE : View.GONE);
                auditToggle.setText(show ? "Ocultar auditoria"
                        : "Auditoria do mês");
            }
        });
        box.addView(auditToggle);
        final LinearLayout auditList = a.col();
        final String[] filters = {"todos", "excluidos", "receitas", "gastos"};
        final String[] filterLabels = {"Todos", "Excluídos", "Receitas",
                "Gastos"};
        LinearLayout filterRow = a.row();
        final TextView[] filterViews = new TextView[filters.length];
        for (int i = 0; i < filters.length; i++) {
            final int idx = i;
            TextView chip = a.tvW(filterLabels[i], 12.5f,
                    i == 0 ? PRIMARY : MUTED, 700);
            chip.setPadding(a.dp(10), a.dp(7), a.dp(10), a.dp(7));
            chip.setBackground(a.rounded(
                    i == 0 ? MainActivity.MINT_SOFT
                            : MainActivity.CARD, 999));
            a.pressEffect(chip);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    for (int j = 0; j < filterViews.length; j++) {
                        filterViews[j].setTextColor(
                                j == idx ? PRIMARY : MUTED);
                        filterViews[j].setBackground(a.rounded(
                                j == idx ? MainActivity.MINT_SOFT
                                        : MainActivity.CARD, 999));
                    }
                    fillAuditList(auditList, month, filters[idx]);
                }
            });
            filterViews[i] = chip;
            filterRow.addView(chip);
            if (i < filters.length - 1) {
                View sp = new View(a);
                filterRow.addView(sp, a.lp(a.dp(6), a.dp(1)));
            }
        }
        auditBox.addView(filterRow);
        auditBox.addView(auditList);
        fillAuditList(auditList, month, "todos");
        box.addView(auditBox);
        return box;
    }

    void fillAuditList(LinearLayout list, List<Tx> month,
                       String filter) {
        list.removeAllViews();
        int shown = 0;
        for (final Tx t : month) {
            boolean counts = a.countable(t);
            if ("excluidos".equals(filter) && counts) continue;
            if ("receitas".equals(filter) && !t.income) continue;
            if ("gastos".equals(filter) && t.income) continue;
            shown++;
            a.addSpace(list, 10);
            LinearLayout row = a.row();
            LinearLayout mid = a.col();
            mid.addView(a.wrapLabel(a.tvW(t.desc, 13.5f,
                    MainActivity.INK, 600)));
            mid.addView(a.wrapLabel(a.tvW(a.dateStr(t.ts) + " • " + t.cat
                    + " • " + (counts ? "Entra" : "Fora") + " • "
                    + a.auditReason(t), 12, MUTED, 500)));
            row.addView(mid, a.weightLp());
            TextView val = a.fitMoney(a.num(a.tvW(
                    (t.income ? "+ " : "− ") + a.money(t.cents), 13.5f,
                    counts ? (t.income ? GREEN : MainActivity.INK) : MUTED,
                    700)), 13.5f);
            val.setGravity(Gravity.END);
            row.addView(val, a.lp(a.dp(112),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            a.pressEffect(row);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { a.openTxDetail(t, row); }
            });
            list.addView(row);
        }
        if (shown == 0) {
            a.addSpace(list, 10);
            list.addView(a.tvW("Nada neste filtro.", 13, MUTED, 500));
        }
    }

    void addCheckList(LinearLayout box, String title,
                      List<Tx> list, int max) {
        if (list.isEmpty()) return;
        a.addSpace(box, 14);
        box.addView(a.tvW(title, 13.5f, MainActivity.INK, 800));
        int shown = Math.min(max, list.size());
        for (int i = 0; i < shown; i++) {
            final Tx t = list.get(i);
            a.addSpace(box, 10);
            LinearLayout row = a.row();
            LinearLayout mid = a.col();
            mid.addView(a.wrapLabel(a.tvW(t.desc, 13.5f, MainActivity.INK, 600)));
            mid.addView(a.tvW(a.dateStr(t.ts) + " • " + t.cat
                    + (a.hasSuggestion(t)
                            ? " • " + a.suggestionLabel(t) : ""),
                    12, MUTED, 500));
            row.addView(mid, a.weightLp());
            TextView val = a.fitMoney(a.num(a.tvW(
                    (t.income ? "+ " : "− ") + a.money(t.cents), 13.5f,
                    t.income ? GREEN : MainActivity.INK, 700)), 13.5f);
            val.setGravity(Gravity.END);
            row.addView(val, a.lp(a.dp(112), ViewGroup.LayoutParams.WRAP_CONTENT));
            a.pressEffect(row);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { a.openTxDetail(t, row); }
            });
            box.addView(row);
        }
    }

    String statusText(Config cfg) {
        if (cfg.lastSync > 0) {
            String when = new SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", PT)
                    .format(new Date(cfg.lastSync));
            String base = "Última sincronização: " + when + ".";
            if (cfg.lastStatus.isEmpty()) return base;
            String shortStatus = cfg.lastStatus;
            int cut = shortStatus.indexOf(". ");
            if (cut > 0 && shortStatus.length() > 90) {
                shortStatus = shortStatus.substring(0, cut + 1);
            }
            return base + " " + shortStatus;
        }
        if (!cfg.lastStatus.isEmpty()) return cfg.lastStatus;
        return cfg.ready()
                ? "Pronto para sincronizar."
                : "Cole as credenciais do Passport deste perfil para começar.";
    }

    boolean saveFromFields(Profile profile, EditText clientIdField,
                           EditText secretField, EditText itemsField) {
        String clientId = clientIdField.getText().toString().trim();
        String secret = secretField.getText().toString().trim();
        PluggyImport.ItemIds items = PluggyImport.parseItemIds(
                itemsField.getText().toString());
        if (clientId.isEmpty()) {
            a.snack("Cole o Client ID do Passport de " + profile.name);
            return false;
        }
        if (items.error != null) {
            a.snack(items.error);
            return false;
        }
        Config cfg = configFor(profile.id);
        if (secret.isEmpty() && !cfg.hasSecret) {
            a.snack("Cole o Client Secret do Passport de " + profile.name);
            return false;
        }
        try {
            if (!secret.isEmpty()) storeSecret(profile.id, secret);
        } catch (Exception e) {
            a.snack("Não consegui guardar o segredo com segurança neste aparelho");
            return false;
        }
        cfg.clientId = clientId;
        cfg.itemIds = items.ids;
        cfg.hasSecret = true;
        saveConfig(profile.id, cfg);
        secretField.setText("");
        a.hideKeyboard();
        return true;
    }

    // ---------- sincronização ----------

    static class SyncData {
        final List<PluggyImport.Account> accounts = new ArrayList<PluggyImport.Account>();
        final List<PluggyImport.Tx> txs = new ArrayList<PluggyImport.Tx>();
        final List<String> errors = new ArrayList<String>();
        int skippedZero = 0;
        int pagesFetched = 0;
        int txsFetched = 0;
        long fetchedSince = -1; // -1 histórico completo, senão janela
        // Contas lidas até o fim sem erro: só elas avançam o checkpoint.
        final Set<String> succeededAccounts = new HashSet<String>();
        final Map<String, List<PluggyImport.Tx>> fetchedByAccount =
                new HashMap<String, List<PluggyImport.Tx>>();
    }

    void setStatus(final String profileId, final String text) {
        a.handler.post(new Runnable() {
            public void run() {
                TextView view = statusViews.get(profileId);
                if (view != null) view.setText(text);
            }
        });
    }

    interface SyncDone {
        void onDone(boolean ok, int newCount, int updatedCount);
    }

    boolean isSyncing() { return syncingProfileId != null; }

    boolean hasConfiguredProfile() {
        for (Profile profile : a.profiles) {
            if (configFor(profile.id).ready()) return true;
        }
        return false;
    }

    /** Swipe na home: sincroniza os perfis configurados, um por vez. */
    void syncConfiguredProfiles(final SyncDone done) {
        final List<Profile> ready =
                new ArrayList<Profile>();
        for (Profile profile : a.profiles) {
            if (configFor(profile.id).ready()) ready.add(profile);
        }
        if (ready.isEmpty() || isSyncing()) {
            if (done != null) done.onDone(false, 0, 0);
            return;
        }
        syncNext(ready, 0, 0, 0, true, done);
    }

    void syncNext(final List<Profile> ready, final int index,
                  final int newTotal, final int updatedTotal,
                  final boolean okSoFar, final SyncDone done) {
        if (index >= ready.size()) {
            if (done != null) done.onDone(okSoFar, newTotal, updatedTotal);
            return;
        }
        startSync(ready.get(index), new SyncDone() {
            public void onDone(boolean ok, int newCount, int updatedCount) {
                syncNext(ready, index + 1, newTotal + newCount,
                        updatedTotal + updatedCount, okSoFar && ok, done);
            }
        });
    }

    void startSync(final Profile profile) {
        startSync(profile, null);
    }

    void startSync(final Profile profile, final SyncDone done) {
        if (syncingProfileId != null) {
            a.snack("Já tem uma sincronização andando");
            if (done != null) done.onDone(false, 0, 0);
            return;
        }
        final Config cfg = configFor(profile.id);
        final String secret;
        try {
            secret = readSecret(profile.id);
        } catch (Exception e) {
            a.snack("Não consegui ler o segredo salvo. Cole o Client Secret de novo.");
            if (done != null) done.onDone(false, 0, 0);
            return;
        }
        if (!cfg.ready() || secret == null) {
            a.snack("Faltam credenciais do Passport de " + profile.name);
            if (done != null) done.onDone(false, 0, 0);
            return;
        }
        syncingProfileId = profile.id;
        fillPanel();
        setStatus(profile.id, "Conectando na Pluggy...");
        new Thread(new Runnable() {
            public void run() {
                final SyncData data = new SyncData();
                String fatal = null;
                try {
                    String token = authenticate(cfg.clientId, secret);
                    int bankIndex = 0;
                    for (String itemId : cfg.itemIds) {
                        bankIndex++;
                        setStatus(profile.id, "Lendo banco " + bankIndex
                                + " de " + cfg.itemIds.size() + "...");
                        try {
                            fetchItem(token, itemId, profile, cfg, data);
                        } catch (SyncException e) {
                            data.errors.add(e.getMessage());
                        }
                    }
                } catch (SyncException e) {
                    fatal = e.getMessage();
                } catch (Exception e) {
                    fatal = "Sem internet ou conexão interrompida. "
                            + "Seus dados locais ficaram como estavam.";
                }
                final String fatalMessage = fatal;
                a.handler.post(new Runnable() {
                    public void run() {
                        finishSync(profile, cfg, data, fatalMessage, done);
                    }
                });
            }
        }).start();
    }

    static class SyncException extends Exception {
        SyncException(String message) { super(message); }
    }

    String authenticate(String clientId, String secret) throws Exception {
        HttpResult result = request("POST", PluggyImport.API_BASE + "/auth", null,
                PluggyImport.authBody(clientId, secret));
        if (result.code < 200 || result.code >= 300) {
            throw new SyncException(PluggyImport.httpErrorMessage(result.code));
        }
        String token = PluggyImport.parseAuthToken(result.body);
        if (token == null) {
            throw new SyncException("A Pluggy respondeu sem chave de acesso. "
                    + "Confira as credenciais e tente de novo.");
        }
        return token;
    }

    void fetchItem(String token, String itemId, Profile profile,
                   Config cfg, SyncData data) throws Exception {
        HttpResult accountsResult = request("GET",
                PluggyImport.API_BASE + "/accounts?itemId=" + Uri.encode(itemId),
                token, null);
        if (accountsResult.code < 200 || accountsResult.code >= 300) {
            throw new SyncException(PluggyImport.httpErrorMessage(accountsResult.code));
        }
        List<PluggyImport.Account> accounts = PluggyImport.parseAccounts(accountsResult.body);
        if (accounts.isEmpty()) {
            throw new SyncException("Essa conexão não trouxe nenhuma conta. "
                    + "Confira no Passport se o banco terminou de conectar.");
        }
        for (PluggyImport.Account account : accounts) {
            data.accounts.add(account);
            String externalId = PluggyImport.accountExternalId(profile.id, account.id);
            // Incremental: continua do último ponto de parada da conta,
            // com sobreposição curta para pendente que virou postado e
            // correção do banco. Sem checkpoint, lê o histórico uma vez.
            long since = PluggyImport.fetchSince(cfg.checkpoints.get(externalId));
            if (data.fetchedSince < 0 || (since > 0 && since < data.fetchedSince)) {
                data.fetchedSince = since;
            }
            List<PluggyImport.Tx> mine = new ArrayList<PluggyImport.Tx>();
            data.fetchedByAccount.put(externalId, mine);
            setStatus(profile.id, "Lendo extrato de " + account.displayName + "...");
            String url = PluggyImport.API_BASE + "/v2/transactions?accountId="
                    + Uri.encode(account.id);
            int pages = 0;
            while (url != null && pages < PluggyImport.MAX_PAGES_PER_ACCOUNT) {
                HttpResult pageResult = request("GET", url, token, null);
                if (pageResult.code < 200 || pageResult.code >= 300) {
                    throw new SyncException(PluggyImport.httpErrorMessage(pageResult.code));
                }
                PluggyImport.Page page = PluggyImport.parseTransactions(
                        pageResult.body, account, profile.id, profile.name,
                        System.currentTimeMillis(), f.catLearningOf(profile.id),
                        a.buildDebtContext());
                data.pagesFetched++;
                data.txsFetched += page.txs.size();
                for (PluggyImport.Tx t : page.txs) {
                    if (PluggyImport.inFetchWindow(t, since)) {
                        data.txs.add(t);
                        mine.add(t);
                    }
                }
                data.skippedZero += page.skippedZero;
                pages++;
                // Página inteira antes da janela: já passou do checkpoint.
                if (PluggyImport.pageBeforeWindow(page.txs, since)) break;
                url = page.next;
            }
            // teto de páginas com next pendente: leitura incompleta,
            // checkpoint não avança e a próxima sync relê o histórico
            if (url == null) data.succeededAccounts.add(externalId);
        }
    }

    static class HttpResult {
        int code;
        String body = "";
    }

    HttpResult request(String method, String url, String apiKey, String body)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestMethod(method);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "MeuBolso/1.3.5");
        if (apiKey != null) conn.setRequestProperty("X-API-KEY", apiKey);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            OutputStream out = conn.getOutputStream();
            out.write(body.getBytes(Charset.forName("UTF-8")));
            out.close();
        }
        HttpResult result = new HttpResult();
        result.code = conn.getResponseCode();
        InputStream stream = result.code >= 200 && result.code < 300
                ? conn.getInputStream() : conn.getErrorStream();
        if (stream != null) {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, Charset.forName("UTF-8")));
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) > 0) {
                sb.append(buffer, 0, read);
                if (sb.length() > 16 * 1024 * 1024) break;
            }
            reader.close();
            result.body = sb.toString();
        }
        conn.disconnect();
        return result;
    }

    // ---------- aplicação nos dados locais ----------

    void finishSync(Profile profile, Config cfg, SyncData data,
                    String fatalMessage, SyncDone done) {
        syncingProfileId = null;
        if (fatalMessage != null && data.accounts.isEmpty()) {
            cfg.lastStatus = fatalMessage;
            saveConfig(profile.id, cfg);
            fillPanel();
            a.snack(fatalMessage);
            if (done != null) done.onDone(false, 0, 0);
            return;
        }

        int[] counts = applyImport(profile, data);
        long syncTs = System.currentTimeMillis();
        // Checkpoint avança só nas contas lidas até o fim; conta que
        // falhou mantém o ponto antigo e relê na próxima sincronização.
        for (String externalId : data.succeededAccounts) {
            cfg.checkpoints.put(externalId, PluggyImport.advanceCheckpoint(
                    cfg.checkpoints.get(externalId),
                    data.fetchedByAccount.get(externalId), syncTs, true));
        }
        cfg.lastSync = syncTs;
        StringBuilder status = new StringBuilder();
        if (counts[0] == 0 && counts[1] == 0) {
            status.append("Já estava atualizado.");
        } else {
            status.append("Atualizado: ").append(counts[0])
                    .append(counts[0] == 1 ? " novo" : " novos")
                    .append(", ").append(counts[1])
                    .append(counts[1] == 1 ? " atualizado" : " atualizados")
                    .append(".");
        }
        if (counts[3] > 0) {
            status.append(" ").append(counts[3])
                    .append(counts[3] == 1
                            ? " movimentação interna fora do fluxo."
                            : " movimentações internas fora do fluxo.");
        }
        if (!data.errors.isEmpty()) {
            status.append(" Parte não sincronizou: ").append(data.errors.get(0));
        }
        cfg.lastStatus = status.toString();
        saveConfig(profile.id, cfg);
        a.onDataChanged();
        fillPanel();
        a.snack("Open Finance de " + profile.name + ": " + status.toString());
        if (done != null) {
            done.onDone(data.errors.isEmpty(), counts[0], counts[1]);
        }
    }

    /**
     * Cria/atualiza contas e lançamentos. Retorna {novos, atualizados,
     * respeitados, internas, centavosInternos, emOutros} para o resumo
     * pós-sincronização mostrar o que foi reclassificado.
     */
    int[] applyImport(Profile profile, SyncData data) {
        // Contas vinculadas, uma por conta do banco, separadas por perfil.
        Map<String, PluggyImport.Account> byExternal =
                new HashMap<String, PluggyImport.Account>();
        for (PluggyImport.Account remote : data.accounts) {
            String externalId = PluggyImport.accountExternalId(profile.id, remote.id);
            byExternal.put(externalId, remote);
            BolsoFeatures.Account local = f.accountById(externalId);
            if (local == null) {
                local = new BolsoFeatures.Account();
                local.id = externalId;
                local.initialCents = 0;
                f.accounts.add(local);
            }
            local.name = PluggyImport.cleanAccountName(remote.displayName);
            local.type = remote.isCredit() ? AccountType.CARD
                    : ("SAVINGS".equalsIgnoreCase(remote.subtype)
                    ? AccountType.SAVINGS : AccountType.BANK);
            local.typeRaw = "";
        }

        Set<String> existingRefs = new HashSet<String>();
        Map<String, Tx> byRef = new HashMap<String, Tx>();
        Set<Long> usedIds = new HashSet<Long>();
        for (Tx t : a.txs) {
            usedIds.add(t.id);
            if (t.kind == TxKind.OPENFINANCE && t.refId != null && !t.refId.isEmpty()) {
                existingRefs.add(t.refId);
                byRef.put(t.refId, t);
            }
        }

        PluggyImport.Plan plan = PluggyImport.plan(
                data.txs, existingRefs, tombstones(prefs()), profile.name);
        long seq = System.currentTimeMillis() * 1000;
        for (PluggyImport.Tx incoming : plan.toCreate) {
            Tx t = new Tx();
            do { seq++; } while (usedIds.contains(seq));
            usedIds.add(seq);
            t.id = seq;
            fillTx(t, incoming, profile);
            a.txs.add(t);
        }
        int changedUpdates = 0;
        for (PluggyImport.Tx incoming : plan.toUpdate) {
            Tx t = byRef.get(incoming.externalId);
            if (t == null) continue;
            String before = t.income + "|" + t.cents + "|" + t.desc + "|" + t.ts
                    + "|" + t.cat + "|" + t.tags + "|" + t.suggestedCat;
            fillTx(t, incoming, profile);
            String after = t.income + "|" + t.cents + "|" + t.desc + "|" + t.ts
                    + "|" + t.cat + "|" + t.tags + "|" + t.suggestedCat;
            if (!before.equals(after)) changedUpdates++;
        }
        ensureCategory("Cartão de crédito");
        ensureCategory(PluggyImport.CAT_DEBT);
        // Categorias que só o import cria (Jogos de azar, Taxas,
        // Rendimentos, Movimentação interna) entram na lista do app.
        for (PluggyImport.Tx incoming : data.txs) {
            ensureCategory(incoming.cat);
            if (incoming.suggestedCat != null && !incoming.suggestedCat.isEmpty()) {
                ensureCategory(incoming.suggestedCat);
            }
        }
        markStalePendingDuplicates(profile, data);
        // Reprocessa o histórico gravado com as regras de fatura e
        // dívida atuais, inclusive lançamento fora da janela do
        // checkpoint: fatura externa antiga excluída volta como
        // saída, fatura vinculada com compras continua fora, e
        // correção manual/aprendizado são preservados.
        a.migrateExistingCategories();
        // Conciliação Caixa x banco antes de conferir saldo: a
        // sombra da loja sai do fluxo/saldo e o ajuste de saldo
        // não reintroduz o valor duplicado.
        a.runReconciliation();

        // Saldo conferido com o banco: a diferença entre o saldo real e a
        // soma do extrato importado vira um ajuste visível, categoria
        // Ajuste, que não conta como entrada nem gasto do mês.
        for (Map.Entry<String, PluggyImport.Account> entry : byExternal.entrySet()) {
            reconcileBalance(profile, entry.getKey(), entry.getValue());
        }

        a.sortTxs();
        a.save();
        f.save();
        int internalCount = 0;
        long internalCents = 0;
        int outrosCount = 0;
        Set<String> counted = new HashSet<String>();
        for (PluggyImport.Tx incoming : data.txs) {
            if (!counted.add(incoming.externalId)) continue;
            if (!incoming.countsFlow
                    && incoming.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
                internalCount++;
                internalCents += incoming.cents;
            } else if (incoming.countsFlow && incoming.catKind == CategoryKind.OUTROS) {
                outrosCount++;
            }
        }
        return new int[]{plan.toCreate.size(), changedUpdates,
                plan.skippedTombstone, internalCount,
                (int) Math.min(Integer.MAX_VALUE, internalCents), outrosCount};
    }

    /**
     * Duplicado antigo: o PENDING entrou numa sincronização anterior e
     * agora só o POSTED equivalente veio. O antigo sai do fluxo (tag
     * duplicado-pendente), sem sumir do extrato nem mexer no saldo.
     */
    void markStalePendingDuplicates(Profile profile, SyncData data) {
        Set<String> incomingRefs = new HashSet<String>();
        for (PluggyImport.Tx incoming : data.txs) incomingRefs.add(incoming.externalId);
        for (Tx local : a.txs) {
            if (local.kind != TxKind.OPENFINANCE) continue;
            if (!profile.id.equals(local.profileId)) continue;
            if (local.refId == null || incomingRefs.contains(local.refId)) continue;
            if (TagKind.has(local.tagMask, TagKind.DUPLICADO_PENDENTE)) continue;
            for (PluggyImport.Tx incoming : data.txs) {
                if (incoming.status != PluggyStatus.POSTED) continue;
                if (PluggyImport.sameMovement(local.accountId, local.income,
                        local.cents, local.desc, local.ts,
                        incoming.accountExternalId, incoming.income,
                        incoming.cents, incoming.desc, incoming.ts)) {
                    local.setTags((local.tags == null ? "open-finance" : local.tags)
                            + ",duplicado-pendente");
                    break;
                }
            }
        }
    }

    /**
     * Grava o lançamento importado. A decisão de categoria (reclassificar
     * antigo, preservar manual) mora em PluggyImport.mergeCategory,
     * testável fora do aparelho.
     */
    void fillTx(Tx t, PluggyImport.Tx incoming,
                Profile profile) {
        PluggyImport.MergedCategory merged = PluggyImport.mergeCategory(
                t.cat, t.catSource, t.suggestedCat, t.suggestionDismissed,
                incoming);
        t.income = incoming.income;
        t.cents = incoming.cents;
        t.desc = incoming.desc;
        t.ts = incoming.ts;
        t.profileId = profile.id;
        t.profileName = profile.name;
        t.kind = TxKind.OPENFINANCE; t.kindRaw = "";
        t.refId = incoming.externalId;
        t.accountId = incoming.accountExternalId;
        t.catKey = incoming.catKey;
        t.setCat(merged.cat);
        t.catSource = merged.source;
        t.setSuggestedCat(merged.suggestedCat);
        t.suggestionDismissed = merged.suggestionDismissed;
        t.setTags(merged.tags);
    }

    void ensureCategory(String cat) {
        for (String existing : f.allCategories()) {
            if (existing.equals(cat)) return;
        }
        f.customCategories.add(cat);
    }

    void reconcileBalance(Profile profile, String accountExternalId,
                          PluggyImport.Account remote) {
        if (!remote.hasBalance) return;
        // No cartão, balance é o valor da fatura: a conta local fica
        // negativa nesse valor, e o pagamento abate até zerar.
        long target = remote.isCredit()
                ? -Math.abs(remote.balanceCents) : remote.balanceCents;
        String refId = "pluggy:balance:" + profile.id + ":" + remote.id;
        Tx adjustment = null;
        long sum = 0;
        for (Tx t : a.txs) {
            if (!accountExternalId.equals(t.accountId)) continue;
            if (refId.equals(t.refId)) adjustment = t;
            else if (TagKind.has(t.tagMask, TagKind.CONCILIADO_BANCO)) {
                // sombra do Caixa: dinheiro já está no crédito
            } else sum += t.income ? t.cents : -t.cents;
        }
        long diff = target - sum;
        if (diff == 0) {
            if (adjustment != null) a.txs.remove(adjustment);
            return;
        }
        if (adjustment == null) {
            adjustment = new Tx();
            long maxId = 0;
            for (Tx t : a.txs) if (t.id > maxId) maxId = t.id;
            adjustment.id = Math.max(maxId + 1, System.currentTimeMillis() * 1000);
            a.txs.add(adjustment);
        }
        adjustment.income = diff > 0;
        adjustment.cents = Math.abs(diff);
        adjustment.desc = remote.isCredit()
                ? "Fatura atual conferida no banco (Open Finance)"
                : "Saldo conferido no banco (Open Finance)";
        adjustment.setCat("Ajuste");
        adjustment.ts = System.currentTimeMillis();
        adjustment.profileId = profile.id;
        adjustment.profileName = profile.name;
        adjustment.kind = TxKind.OPENFINANCE; adjustment.kindRaw = "";
        adjustment.refId = refId;
        adjustment.accountId = accountExternalId;
        adjustment.setTags("open-finance,ajuste-saldo");
    }
}
