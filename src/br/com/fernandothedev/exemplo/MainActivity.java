package br.com.fernandothedev.exemplo;

import android.animation.ValueAnimator;
import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.MetricAffectingSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Meu Bolso 12.0 — controle de gastos pessoal do Fernando.
 * Identidade "bolso.": verde-petróleo + lima sobre off-white, fonte Sora, ícones vetoriais.
 *
 * Arquitetura v6: casca persistente (conteúdo + navegação criados uma vez).
 * Cada aba é uma página construída uma única vez e mantida viva em cache:
 * trocar de aba só alterna a visibilidade com transição curta, preservando
 * rolagem, filtro, conversa e campos. Ações locais atualizam só o que mudou.
 * Diálogos são bottom sheets próprios da marca; feedbacks são snackbars próprios.
 * v7: assistente é chat de verdade (cabeçalho fixo, mensagens roláveis,
 * chips horizontais e composer fixo), formulário com segmented control e
 * salvar fixo, insets do sistema respeitados e sombras sem corte.
 * v8: nova linguagem visual — superfícies planas e tonais, quase nada de
 * borda/sombra, listas com divisores hairline, tipografia e respiro como
 * hierarquia, botão preenchido só na ação principal e sem FAB.
 * v9: componentes próprios da marca — bolhas planas animadas, botão de
 * ocultar em vidro fosco (glass) e toggle desenhado à mão com a moedinha
 * lima; nenhum widget padrão do Android visível.
 * v10: tema claro/escuro, perfis em conjunto, gráficos, custos fixos,
 * caixinhas e mini modelo local do assistente.
 * v11: assistente conversacional (9 mil frases, 49 intenções, ações pela
 * conversa com confirmação) e gráficos tocáveis com detalhe por
 * categoria/mês/pessoa/dia, análises por dia da semana, semana e mês.
 * v12: memória de longo prazo do assistente, diálogo de planejamento com
 * slot filling (viagem, compra, evento, sonho), check-ins com notificação
 * consentida e mini modelo destilado de corpus sintético massivo.
 */
public class MainActivity extends Activity {
    // ---------- paleta bolso. (claro/escuro: valores trocam com o tema) ----------
    static int BG, INK, PRIMARY, PRIMARY2, ACCENT, MINT_SOFT, CARD, LINE, MUTED,
            GREEN, RED, TONAL, TONAL_SOFT, HAIRLINE, RED_SOFT, TRACK_OFF;
    static final int ON_ACCENT = Color.rgb(20, 20, 20);
    static final int ON_PRIMARY = Color.WHITE;
    boolean darkTheme = false;
    ThemeMode themeMode = ThemeMode.SYSTEM; // enum; string só nas prefs
    String themeModeRaw = "";

    void applyPalette(boolean dark) {
        darkTheme = dark;
        if (!dark) {
            BG = Color.rgb(250, 247, 242);
            INK = Color.rgb(20, 20, 20);
            PRIMARY = Color.rgb(11, 61, 58);
            PRIMARY2 = Color.rgb(16, 84, 76);
            MINT_SOFT = Color.rgb(223, 240, 231);
            CARD = Color.WHITE;
            LINE = Color.rgb(233, 226, 214);
            MUTED = Color.rgb(122, 114, 102);
            GREEN = Color.rgb(14, 122, 79);
            RED = Color.rgb(200, 80, 60);
            TONAL = Color.rgb(242, 237, 228);
            TONAL_SOFT = Color.rgb(246, 242, 235);
            HAIRLINE = Color.rgb(232, 225, 213);
            RED_SOFT = Color.rgb(248, 227, 220);
            TRACK_OFF = Color.rgb(226, 218, 203);
        } else {
            BG = Color.rgb(10, 16, 14);
            INK = Color.rgb(238, 244, 240);
            PRIMARY = Color.rgb(56, 138, 118);
            PRIMARY2 = Color.rgb(34, 104, 92);
            MINT_SOFT = Color.rgb(27, 45, 39);
            CARD = Color.rgb(21, 31, 27);
            LINE = Color.rgb(42, 58, 51);
            MUTED = Color.rgb(158, 170, 162);
            GREEN = Color.rgb(74, 199, 143);
            RED = Color.rgb(232, 122, 100);
            TONAL = Color.rgb(26, 37, 32);
            TONAL_SOFT = Color.rgb(18, 27, 23);
            HAIRLINE = Color.rgb(38, 52, 46);
            RED_SOFT = Color.rgb(64, 36, 30);
            TRACK_OFF = Color.rgb(52, 66, 59);
        }
        ACCENT = Color.rgb(183, 240, 74);
    }

    boolean systemDark() {
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    void applyThemeMode() {
        boolean dark = themeMode == ThemeMode.DARK
                || (themeMode == ThemeMode.SYSTEM && systemDark());
        applyPalette(dark);
        Window w = getWindow();
        // Fundo da janela e da decorView na cor do tema desde o primeiro
        // frame: sem isso, o windowBackground claro do tema padrão aparece
        // como faixa branca quando o teclado sobe e o layout redimensiona
        // (adjustResize) no tema escuro, atrás do composer/navegação.
        w.setBackgroundDrawable(new ColorDrawable(BG));
        w.getDecorView().setBackgroundColor(BG);
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        w.getDecorView().setSystemUiVisibility(dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (shell != null) shell.setBackgroundColor(BG);
        if (pageHost != null) pageHost.setBackgroundColor(BG);
        if (overlayHost != null) overlayHost.setBackgroundColor(BG);
    }

    /** Troca de tema reconstruindo a casca com a nova paleta, sem perder dados/conversa. */
    void setThemeMode(ThemeMode mode) {
        themeMode = mode;
        themeModeRaw = "";
        prefs.edit().putString("theme_mode", mode.key).apply();
        applyThemeMode();
        TabKind tab = currentTab;
        cancelAnims();
        pages.clear();
        dirty.clear();
        shellReady = false;
        overlayOpen = false;
        sheetOpen = false;
        statsChartAnimated = false;
        buildShell();
        if (tab != TabKind.HOME) selectTab(tab);
        // v16: o Bibo reage à troca de tema
        reactMascots(darkTheme ? MascotView.SLEEPY : MascotView.SUNGLASSES, 2600);
    }

    static final String[] CATEGORIES = {
            "Salário/Freela", "Mercado", "Alimentação/Delivery", "Transporte",
            "Moradia", "Contas", "Streaming/Assinaturas", "Compras online",
            "Lazer", "Saúde", "Beleza", "Educação", "Taxas", "Jogos de azar",
            "Dívidas e financiamentos", "Rendimentos", "Outros"
    };
    static final TabKind[] TABS = {TabKind.HOME, TabKind.HISTORY,
            TabKind.STATS, TabKind.ASSISTANT, TabKind.PROFILE};

    SharedPreferences prefs;
    BolsoFeatures features; // v14: contas, cartões, orçamentos, busca, PIN etc.

    BolsoFeatures features() {
        if (features == null) features = new BolsoFeatures(this);
        return features;
    }
    List<Tx> txs = new ArrayList<Tx>();
    List<Profile> profiles = new ArrayList<Profile>();
    String activeProfileId = "p1";
    List<FixedCost> fixedCosts = new ArrayList<FixedCost>();
    List<Box> boxes = new ArrayList<Box>();
    List<MemoryItem> memories = new ArrayList<MemoryItem>();
    // estado do diálogo de planejamento (persistido: sobrevive a fechar o app)
    DialogueStage dialogueStage = DialogueStage.NONE;
    String dialogueStageRaw = ""; // chave original se UNKNOWN
    String dialogueMemoryId = "";
    boolean remindersOn = false;
    ReminderFreq reminderFreq = ReminderFreq.TWICE_WEEK;
    String reminderFreqRaw = "";
    String pendingCheckinText = null; // vindo de notificação
    // Integração com o Meu Caixa: fechamento aguardando ligação ou PIN.
    Map<String, Object> pendingCaixaExtras = null;
    boolean pinGatePassed = false;
    boolean caixaSession = false;
    String filterProfile = "all";
    List<String[]> chatLog = new ArrayList<String[]>(); // [texto, "1"=usuário, ts]
    TextView homeGreetName;
    FrameLayout homeAvatar;
    // Swipe na home para sincronizar o Open Finance.
    LinearLayout pullIndicator;
    TextView pullLabel;
    MascotView pullMascot;
    boolean pullSyncing = false;
    OpenFinance openFinanceSync;
    MascotView homeMascot;       // v16: Bibo no cabeçalho da home
    MascotView assistantMascot;  // v16: Bibo como avatar do assistente
    // Bibo flutuante (1.4.0): bolha no canto inferior direito quando ele
    // não está na tela; arrasta na vertical e abre a conversa única.
    FrameLayout biboBubble;
    MascotView bubbleMascot;
    float bubbleFracY = -1f;     // posição vertical lembrada (0..1)
    long lastDizzyAt = 0;        // reação ao scroll rápido, com respiro
    int chatRenderedFrom = 0;    // chunk: primeira mensagem renderizada
    boolean chatLoadingOlder = false;
    int pendingMascotExpr = -1;  // reação aguardando a home existir (ex.: troca de tema)
    long pendingMascotUntil = 0;
    String filter = "all";
    boolean hideBalance = false;
    // Movimentações de dinheiro nos indicadores (global, desligado por
    // padrão, igual à folha do Mercado Pago): incluir transferência
    // para conta própria e/ou saque nas entradas/gastos do mês.
    boolean includeOwnTransfers = false;
    boolean includeWithdrawals = false;
    boolean pendingIncome = false;
    String selectedCat = "Mercado";
    Handler handler = new Handler(Looper.getMainLooper());
    Typeface fontRegular, fontMedium, fontSemi, fontBold, fontExtra;
    List<ValueAnimator> running = new ArrayList<ValueAnimator>();

    // ---------- casca persistente ----------
    FrameLayout shell;
    FrameLayout pageHost;
    FrameLayout overlayHost;   // telas secundárias (lançar / ajustar)
    FrameLayout sheetHost;     // bottom sheets customizados
    FrameLayout snackHost;     // snackbar próprio
    TabKind currentTab = TabKind.HOME;
    Map<TabKind, View> pages = new HashMap<TabKind, View>();
    Set<TabKind> dirty = new HashSet<TabKind>(); // páginas desatualizadas
    LinearLayout[] navCells = new LinearLayout[5];
    FrameLayout[] navIconWraps = new FrameLayout[5];
    ImageView[] navIcons = new ImageView[5];
    TextView[] navLabels = new TextView[5];
    boolean shellReady = false;
    boolean overlayOpen = false;
    boolean sheetOpen = false;
    Runnable snackHide;

    // referências vivas para atualização local (sem reconstruir a página)
    TextView homeBalValue, homeEyeLabel, homeMonthIn, homeMonthOut;
    ImageView homeEyeIcon;
    LinearLayout homeDynamic;       // meta + últimas movimentações
    LinearLayout historyList;       // só a lista do extrato
    TextView[] filterLabels = new TextView[3];
    View[] filterMarks = new View[3];
    LinearLayout statsDynamic;
    LinearLayout profileDynamic;    // seções do perfil
    LinearLayout chatContainer;
    ScrollView assistantScroll;
    View typingView;
    boolean lastChatFromUser = false; // avatar só na 1ª bolha de cada sequência
    long lastBalanceShown = Long.MIN_VALUE; // contagem só quando o valor muda
    long lastStatsShown = Long.MIN_VALUE;
    boolean statsChartAnimated = false;
    StatsPeriod statsPeriod = StatsPeriod.MONTH;


    static final int[] PROFILE_COLORS = {
            Color.rgb(11, 61, 58), Color.rgb(183, 240, 74), Color.rgb(200, 80, 60),
            Color.rgb(46, 110, 160), Color.rgb(122, 82, 160), Color.rgb(214, 144, 32),
            Color.rgb(190, 80, 120), Color.rgb(32, 140, 110)
    };
    static final String[] PROFILE_COLOR_NAMES = {
            "Petróleo", "Lima", "Terracota", "Azul", "Roxo", "Âmbar", "Rosa", "Verde"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        fontRegular = Typeface.createFromAsset(getAssets(), "fonts/sora_regular.ttf");
        fontMedium = Typeface.createFromAsset(getAssets(), "fonts/sora_medium.ttf");
        fontSemi = Typeface.createFromAsset(getAssets(), "fonts/sora_semibold.ttf");
        fontBold = Typeface.createFromAsset(getAssets(), "fonts/sora_bold.ttf");
        fontExtra = Typeface.createFromAsset(getAssets(), "fonts/sora_extrabold.ttf");
        prefs = getSharedPreferences("meu_bolso", MODE_PRIVATE);
        hideBalance = prefs.getBoolean("hide_on_open", false);
        includeOwnTransfers = prefs.getBoolean("flow_include_own", false);
        includeWithdrawals = prefs.getBoolean("flow_include_withdrawals", false);
        {
            String rawTheme = prefs.getString("theme_mode", "system");
            themeMode = ThemeMode.fromKey(rawTheme);
            themeModeRaw = themeMode == ThemeMode.UNKNOWN ? rawTheme : "";
            if (themeMode == ThemeMode.UNKNOWN) themeMode = ThemeMode.SYSTEM;
        }
        applyThemeMode();
        load();
        if (getIntent() != null && getIntent().getBooleanExtra("open_assistant", false)) {
            pendingCheckinText = getIntent().getStringExtra("checkin_text");
            currentTab = TabKind.ASSISTANT;
        }
        captureCaixaIntent(getIntent());
        if (pendingCaixaExtras == null) restorePendingCaixa();
        showSplash();
        scheduleReminders();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("open_assistant", false)) {
            pendingCheckinText = intent.getStringExtra("checkin_text");
            if (shellReady) {
                selectTab(TabKind.ASSISTANT);
                maybeDeliverCheckin();
            } else {
                currentTab = TabKind.ASSISTANT;
            }
        }
        if (captureCaixaIntent(intent) && shellReady && pinGatePassed) {
            processPendingCaixa();
        }
    }


    // ---------- integração com o Meu Caixa ----------
    // Um clique no Caixa abre o Bolso e lança o fechamento sozinho.
    // Os dois apps têm assinaturas diferentes, então a proteção é a
    // ligação inicial única: depois de permitido, nunca mais pergunta.
    // Com PIN, a importação espera o desbloqueio normal, sem contornar.

    boolean captureCaixaIntent(Intent intent) {
        if (intent == null || !CaixaImport.ACTION.equals(intent.getAction())) {
            return false;
        }
        Map<String, Object> extras = new LinkedHashMap<String, Object>();
        android.os.Bundle bundle = intent.getExtras();
        if (bundle != null) {
            for (String key : bundle.keySet()) {
                Object value = bundle.get(key);
                if (value instanceof String || value instanceof Number) {
                    extras.put(key, value);
                }
            }
        }
        pendingCaixaExtras = extras;
        caixaSession = true;
        persistPendingCaixa();
        return true;
    }

    void persistPendingCaixa() {
        try {
            if (pendingCaixaExtras == null) {
                prefs.edit().remove("caixa_pending_import").apply();
                return;
            }
            JSONObject o = new JSONObject();
            for (Map.Entry<String, Object> e : pendingCaixaExtras.entrySet()) {
                o.put(e.getKey(), e.getValue());
            }
            prefs.edit().putString("caixa_pending_import", o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    void restorePendingCaixa() {
        try {
            String raw = prefs.getString("caixa_pending_import", "");
            if (raw == null || raw.isEmpty()) return;
            JSONObject o = new JSONObject(raw);
            Map<String, Object> extras = new LinkedHashMap<String, Object>();
            java.util.Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = o.get(key);
                if (value instanceof String || value instanceof Number) {
                    extras.put(key, value);
                }
            }
            if (!extras.isEmpty()) pendingCaixaExtras = extras;
        } catch (Exception ignored) {
        }
    }

    void clearPendingCaixa() {
        pendingCaixaExtras = null;
        prefs.edit().remove("caixa_pending_import").apply();
    }

    void processPendingCaixa() {
        if (pendingCaixaExtras == null || !shellReady) return;
        Map<String, Object> extras = pendingCaixaExtras;
        CaixaImport.Summary summary = CaixaImport.parse(
                extras, System.currentTimeMillis());
        CaixaImport.Config cfg = features().caixaConfig();
        CaixaImport.Decision decision = CaixaImport.decide(
                summary != null, cfg.linked, cfg.auto, !pinGatePassed);
        if (decision == CaixaImport.Decision.NEED_UNLOCK) {
            return; // fica pendente; o desbloqueio chama de novo
        }
        if (decision == CaixaImport.Decision.INVALID) {
            clearPendingCaixa();
            caixaResult(CaixaResultStatus.INVALIDO, 0, 0, 0, 0, "");
            showCaixaMessage("Fechamento não reconhecido",
                    "O que chegou do Meu Caixa não passou na conferência "
                            + "e nada foi lançado. Confira se os dois apps "
                            + "estão atualizados e envie de novo.");
            return;
        }
        if (decision == CaixaImport.Decision.NEED_LINK) {
            showCaixaLink(summary);
            return;
        }
        if (decision == CaixaImport.Decision.DISABLED) {
            clearPendingCaixa();
            caixaResult(CaixaResultStatus.DESATIVADO, 0, 0, 0, 0, summary.summaryId);
            showCaixaMessage("Lançamento automático desligado",
                    "O fechamento de " + summary.storeName + " chegou, mas o "
                            + "lançamento automático está desligado. Ligue em "
                            + "Perfil, Ferramentas, Integração com o Meu Caixa, "
                            + "e envie de novo do Caixa.");
            return;
        }
        applyCaixaImport(summary, cfg);
    }

    void applyCaixaImport(CaixaImport.Summary summary, CaixaImport.Config cfg) {
        List<CaixaImport.Line> lines = CaixaImport.lines(summary, cfg);
        List<CaixaImport.Existing> existing = new ArrayList<CaixaImport.Existing>();
        for (Tx t : txs) {
            CaixaImport.Existing e = new CaixaImport.Existing();
            e.txId = t.id;
            e.kind = t.kind;
            e.refId = t.refId;
            e.income = t.income;
            e.cents = t.cents;
            e.desc = t.desc;
            e.setCat(t.cat);
            e.ts = t.ts;
            e.profileId = t.profileId;
            e.accountId = t.accountId;
            e.setTags(t.tags);
            existing.add(e);
        }
        Profile author = profileById(cfg.profileId);
        if (author == null) author = activeProfile();
        CaixaImport.Plan plan = CaixaImport.plan(
                summary, lines, existing, author.id, cfg.accountId);

        // Categorias da loja entram uma única vez e passam a aparecer
        // nas opções e nos gráficos, sobrevivendo ao backup.
        for (String cat : CaixaImport.categoriesOf(lines)) {
            if (!features().customCategories.contains(cat)) {
                features().customCategories.add(cat);
            }
        }

        long nextId = System.currentTimeMillis() * 1000;
        for (Tx t : txs) if (t.id >= nextId) nextId = t.id + 1;
        for (CaixaImport.Line line : plan.create) {
            Tx t = new Tx();
            t.id = nextId++;
            fillCaixaTx(t, line, author, cfg.accountId);
            txs.add(t);
        }
        for (int i = 0; i < plan.update.size(); i++) {
            long txId = plan.updateTxIds.get(i);
            for (Tx t : txs) {
                if (t.id == txId) {
                    fillCaixaTx(t, plan.update.get(i), author, cfg.accountId);
                    break;
                }
            }
        }
        for (Long txId : plan.removeTxIds) {
            for (int i = txs.size() - 1; i >= 0; i--) {
                if (txs.get(i).id == txId.longValue()) txs.remove(i);
            }
        }
        runReconciliation();
        sortTxs();
        save();
        features().save();
        clearPendingCaixa();
        onDataChanged();
        caixaResult(CaixaResultStatus.fromSync(plan.status()), plan.create.size(), plan.update.size(),
                plan.removeTxIds.size(), plan.totalLines, summary.summaryId);
        showCaixaSuccess(summary, plan);
    }

    void fillCaixaTx(Tx t, CaixaImport.Line line, Profile author, String accountId) {
        t.income = line.income;
        t.cents = line.cents;
        t.desc = line.desc;
        t.setCat(line.cat);
        t.ts = line.ts;
        t.profileId = author.id;
        t.profileName = author.name;
        t.kind = CaixaImport.KIND;
        t.refId = line.refId;
        t.accountId = accountId;
        t.setTags(line.tags);
        t.reconPeriodStart = line.periodStart;
        // linkId preservado: runReconciliation revalida o vínculo
        // com o valor novo e quebra se não fechar mais
    }

    /**
     * Conciliação Meu Caixa x Open Finance: banco é a fonte do
     * dinheiro, Caixa é a fonte comercial, Bolso vincula sem
     * duplicar. Roda ao importar fechamento e ao sincronizar o
     * banco. Vínculo automático só com soma exata + conta mapeada
     * + sinal de pagamento + unicidade; ambíguo vira candidato
     * com tag confirmar-conciliacao e os dois lados contando até
     * a pessoa decidir no extrato.
     */
    void runReconciliation() {
        // 1) revalida vínculos existentes: lado sumiu ou soma não
        // fecha mais (reenvio com valor novo) quebra o vínculo e a
        // sombra volta a contar até novo match
        java.util.Map<String, List<Tx>> byLink =
                new java.util.HashMap<String, List<Tx>>();
        for (Tx t : txs) {
            if (t.linkId != null && !t.linkId.isEmpty()) {
                List<Tx> group = byLink.get(t.linkId);
                if (group == null) {
                    group = new ArrayList<Tx>();
                    byLink.put(t.linkId, group);
                }
                group.add(t);
            }
        }
        for (List<Tx> group : byLink.values()) {
            Tx caixa = null;
            long bankSum = 0;
            int bankCount = 0;
            for (Tx t : group) {
                if (t.kind == TxKind.CAIXA) caixa = t;
                else if (t.kind == TxKind.OPENFINANCE) {
                    bankSum += t.cents;
                    bankCount++;
                }
            }
            boolean candidate = caixa != null && TagKind.has(
                    caixa.tagMask, TagKind.CONFIRMAR_CONCILIACAO);
            long fees = caixa == null ? 0 : caixaFeesOf(caixa);
            long target = caixa == null ? -1
                    : caixa.refId.endsWith(":cartao")
                            ? caixa.cents - fees : caixa.cents;
            boolean valid = caixa != null && bankCount > 0
                    && (candidate || Math.abs(bankSum - target) <= 1);
            if (!valid || candidate) {
                // candidato é replanejado do zero; vínculo quebrado
                // desfaz sombra e metadados
                for (Tx t : group) {
                    t.linkId = "";
                    t.setTags(removeTag(removeTag(t.tags,
                            TagKind.CONCILIADO_BANCO.key),
                            TagKind.CONFIRMAR_CONCILIACAO.key));
                }
            }
        }
        // 2) snapshots e plano puro
        List<Reconcile.CaixaEntry> caixaEntries =
                new ArrayList<Reconcile.CaixaEntry>();
        List<Reconcile.BankEntry> bankEntries =
                new ArrayList<Reconcile.BankEntry>();
        for (Tx t : txs) {
            if (t.kind == TxKind.CAIXA && t.income
                    && (t.refId.endsWith(":pix")
                        || t.refId.endsWith(":cartao"))) {
                Reconcile.CaixaEntry e = new Reconcile.CaixaEntry();
                e.refId = t.refId;
                e.payment = t.refId.endsWith(":pix")
                        ? CaixaLineKind.PIX : CaixaLineKind.CARTAO;
                e.cents = t.cents;
                e.feesCents = caixaFeesOf(t);
                e.periodStart = t.reconPeriodStart;
                e.periodEnd = t.ts;
                e.storeName = storeNameOf(t);
                e.profileId = t.profileId;
                e.linked = t.linkId != null && !t.linkId.isEmpty();
                caixaEntries.add(e);
            } else if (t.kind == TxKind.OPENFINANCE) {
                Reconcile.BankEntry e = new Reconcile.BankEntry();
                e.refId = t.refId;
                e.cents = t.cents;
                e.ts = t.ts;
                e.desc = t.desc;
                e.accountId = t.accountId;
                e.profileId = t.profileId;
                e.tagMask = t.tagMask;
                e.income = t.income;
                e.linked = t.linkId != null && !t.linkId.isEmpty();
                bankEntries.add(e);
            }
        }
        if (caixaEntries.isEmpty() || bankEntries.isEmpty()) return;
        Reconcile.Config cfg = new Reconcile.Config();
        String mapped = features().caixaAccountId;
        cfg.mappedAccountId = mapped != null
                && mapped.startsWith("pluggy:") ? mapped : "";
        for (String line : features().reconRejected.split("\n")) {
            if (!line.trim().isEmpty()) cfg.rejectedPairs.add(line.trim());
        }
        for (String line : features().reconConfirmed.split("\n")) {
            if (!line.trim().isEmpty()) cfg.confirmedPairs.add(line.trim());
        }
        List<Reconcile.Link> links = Reconcile.plan(
                caixaEntries, bankEntries, cfg);
        // 3) aplica: sombra fora do total, banco com metadado da loja
        for (Reconcile.Link link : links) {
            Tx caixa = null;
            for (Tx t : txs) {
                if (t.kind == TxKind.CAIXA
                        && link.caixaRefId.equals(t.refId)) caixa = t;
            }
            if (caixa == null) continue;
            caixa.linkId = link.id;
            if (link.state == Reconcile.State.AUTO) {
                caixa.setTags(addTag(caixa.tags,
                        TagKind.CONCILIADO_BANCO.key));
            } else {
                caixa.setTags(addTag(caixa.tags,
                        TagKind.CONFIRMAR_CONCILIACAO.key));
            }
            for (String bankRef : link.bankRefIds) {
                for (Tx t : txs) {
                    if (t.kind != TxKind.OPENFINANCE
                            || !bankRef.equals(t.refId)) continue;
                    t.linkId = link.id;
                    if (link.state == Reconcile.State.AUTO) {
                        t.setTags(addTag(t.tags, "meu-caixa"));
                        if (t.catSource != CatSource.MANUAL
                                && t.catSource != CatSource.LEARNED) {
                            t.setCat(caixa.cat);
                        }
                    }
                }
            }
        }
    }

    long caixaFeesOf(Tx caixaLine) {
        String prefix = caixaLine.refId.substring(
                0, caixaLine.refId.lastIndexOf(':') + 1);
        for (Tx t : txs) {
            if (t.kind == TxKind.CAIXA
                    && (prefix + "fees").equals(t.refId)) return t.cents;
        }
        return 0;
    }

    String storeNameOf(Tx caixaLine) {
        // categoria "Loja/Vendas no Pix": a loja é o prefixo
        String cat = caixaLine.cat == null ? "" : caixaLine.cat;
        int slash = cat.indexOf('/');
        return slash > 0 ? cat.substring(0, slash) : "";
    }

    static String addTag(String tags, String tag) {
        if (tags == null || tags.isEmpty()) return tag;
        for (String part : tags.split(",")) {
            if (part.trim().equals(tag)) return tags;
        }
        return tags + "," + tag;
    }

    static String removeTag(String tags, String tag) {
        if (tags == null || tags.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        for (String part : tags.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty() || trimmed.equals(tag)) continue;
            if (out.length() > 0) out.append(",");
            out.append(trimmed);
        }
        return out.toString();
    }

    /** Par (caixa|banco...) do vínculo deste lançamento, ou "". */
    String reconPairKeyOf(Tx caixa) {
        if (caixa.linkId == null || caixa.linkId.isEmpty()) return "";
        List<String> bankRefs = new ArrayList<String>();
        for (Tx t : txs) {
            if (caixa.linkId.equals(t.linkId)
                    && t.kind == TxKind.OPENFINANCE) {
                bankRefs.add(t.refId);
            }
        }
        return bankRefs.isEmpty() ? ""
                : Reconcile.pairKey(caixa.refId, bankRefs);
    }

    void confirmReconciliation(Tx caixa) {
        String key = reconPairKeyOf(caixa);
        if (key.isEmpty()) return;
        features().reconConfirmed = features().reconConfirmed.isEmpty()
                ? key : features().reconConfirmed + "\n" + key;
        // limpa o candidato para o plano recriar como vínculo
        for (Tx t : txs) {
            if (caixa.linkId.equals(t.linkId)) {
                t.linkId = "";
                t.setTags(removeTag(t.tags,
                        TagKind.CONFIRMAR_CONCILIACAO.key));
            }
        }
        runReconciliation();
        save();
        features().save();
        onDataChanged();
        snack("Vinculado: a venda conta uma vez só, pelo banco");
    }

    void rejectReconciliation(Tx caixa) {
        String key = reconPairKeyOf(caixa);
        if (key.isEmpty()) return;
        features().reconRejected = features().reconRejected.isEmpty()
                ? key : features().reconRejected + "\n" + key;
        for (Tx t : txs) {
            if (caixa.linkId.equals(t.linkId)) {
                t.linkId = "";
                t.setTags(removeTag(t.tags,
                        TagKind.CONFIRMAR_CONCILIACAO.key));
            }
        }
        runReconciliation();
        save();
        features().save();
        onDataChanged();
        snack("Beleza, não sugiro esse par de novo");
    }

    void caixaResult(CaixaResultStatus status, int created, int updated,
                     int removed, int lines, String summaryId) {
        Intent result = new Intent();
        result.putExtra("caixa_status", status.key); // string só no Intent
        result.putExtra("caixa_created", created);
        result.putExtra("caixa_updated", updated);
        result.putExtra("caixa_removed", removed);
        result.putExtra("caixa_lines", lines);
        result.putExtra("summary_id", summaryId);
        setResult(status == CaixaResultStatus.INVALIDO
                || status == CaixaResultStatus.NAO_LIGADO
                || status == CaixaResultStatus.DESATIVADO
                ? RESULT_CANCELED : RESULT_OK, result);
    }

    LinearLayout caixaPanel(String title, String sub) {
        LinearLayout content = col();
        content.addView(overlayHeader(title, sub));
        LinearLayout panel = col();
        panel.addView(overlayScroll(content), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        openOverlay(panel);
        return content;
    }

    void showCaixaLink(final CaixaImport.Summary summary) {
        LinearLayout body = caixaPanel("Ligar o Meu Caixa?",
                "Fechamento de " + summary.storeName + " · " + summary.periodLabel);
        LinearLayout card = sectionCard();
        card.addView(listRow(R.drawable.ic_receipt, "Lançamento automático",
                "Ao enviar do Caixa, o fechamento entra aqui sozinho, "
                        + "separado por loja e por forma de pagamento. "
                        + "Reenviar atualiza, não duplica.", PRIMARY));
        card.addView(features().insetDivider());
        card.addView(listRow(R.drawable.ic_lock, "Você continua no controle",
                "Dá para desligar ou mudar perfil, conta e modo em Perfil, "
                        + "Ferramentas, Integração com o Meu Caixa.", PRIMARY));
        body.addView(card);
        addSpace(body, 22);
        Button allow = bigButton("Permitir e lançar", 0);
        allow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                features().caixaLinked = true;
                features().caixaAuto = true;
                features().save();
                dirty.add(TabKind.PROFILE);
                closeOverlay();
                processPendingCaixa();
            }
        });
        body.addView(allow, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        addSpace(body, 6);
        Button later = bigButton("Agora não", 2);
        later.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                clearPendingCaixa();
                caixaResult(CaixaResultStatus.NAO_LIGADO, 0, 0, 0, 0, summary.summaryId);
                finish();
            }
        });
        body.addView(later, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void showCaixaSuccess(CaixaImport.Summary summary, CaixaImport.Plan plan) {
        String statusText;
        if (plan.status() == SyncStatus.CRIADO) {
            statusText = plan.totalLines == 1
                    ? "1 lançamento entrou no seu extrato."
                    : plan.totalLines + " lançamentos entraram no seu extrato.";
        } else if (plan.status() == SyncStatus.ATUALIZADO) {
            statusText = "Fechamento atualizado, sem duplicar nada.";
        } else {
            statusText = "Esse fechamento já estava lançado, nada duplicou.";
        }
        LinearLayout body = caixaPanel("Lançado no Meu Bolso",
                summary.storeName + " · " + summary.periodLabel);
        LinearLayout hero = col();
        hero.setGravity(Gravity.CENTER);
        FrameLayout badge = iconBadge(R.drawable.ic_check, MINT_SOFT, PRIMARY, 72, 34);
        LinearLayout.LayoutParams badgeLp = lp(dp(72), dp(72));
        badgeLp.gravity = Gravity.CENTER_HORIZONTAL;
        badge.setLayoutParams(badgeLp);
        hero.addView(badge);
        addSpace(hero, 14);
        TextView status = tvW(statusText, 16, INK, 700);
        status.setGravity(Gravity.CENTER);
        hero.addView(status);
        body.addView(hero);
        addSpace(body, 22);

        LinearLayout card = sectionCard();
        card.addView(features().compactRow(R.drawable.ic_arrow_up, MINT_SOFT, PRIMARY,
                "Vendas", summary.salesCount + (summary.salesCount == 1
                        ? " venda" : " vendas"),
                money(summary.netSalesCents), INK));
        card.addView(features().insetDivider());
        long costs = summary.cogsCents + summary.expensesCents
                + summary.paymentFeesCents + summary.estimatedTaxCents;
        card.addView(features().compactRow(R.drawable.ic_arrow_down, RED_SOFT, RED,
                "Custos e despesas", "Mercadoria, despesas, taxas e imposto",
                money(costs), INK));
        card.addView(features().insetDivider());
        card.addView(features().compactRow(R.drawable.ic_chart, MINT_SOFT, PRIMARY,
                "Lucro realizado", "O que sobrou do período",
                money(summary.realizedNetCents),
                summary.realizedNetCents < 0 ? RED : GREEN));
        if (summary.kind == CaixaSummaryKind.MONTH) {
            card.addView(features().insetDivider());
            card.addView(features().compactRow(R.drawable.ic_target, TONAL, MUTED,
                    "Lucro projetado do mês", "Só informação, não vira lançamento",
                    money(summary.projectedNetCents), MUTED));
        }
        body.addView(card);
        addSpace(body, 22);

        Button history = bigButton("Ver extrato", 0);
        history.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeOverlay();
                selectTab(TabKind.HISTORY);
            }
        });
        body.addView(history, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        addSpace(body, 6);
        Button back = bigButton("Voltar ao Meu Caixa", 2);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        body.addView(back, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void showCaixaMessage(String title, String message) {
        LinearLayout body = caixaPanel(title, null);
        TextView text = tvW(message, 15, MUTED, 500);
        text.setLineSpacing(dp(4), 1f);
        body.addView(text);
        addSpace(body, 22);
        Button back = bigButton("Voltar ao Meu Caixa", 0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        body.addView(back, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 42) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                remindersOn = true;
                prefs.edit().putBoolean("reminders_on", true).apply();
                scheduleReminders();
                snack("Lembretes do Bibo ligados");
            } else {
                remindersOn = false;
                prefs.edit().putBoolean("reminders_on", false).apply();
                snack("Sem problema: os check-ins aparecem aqui no chat");
            }
            dirty.add(TabKind.PROFILE);
            refreshVisible();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        cancelAnims();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (sheetOpen) { closeSheet(null); return; }
        if (overlayOpen) { closeOverlay(); return; }
        if (shellReady && currentTab != TabKind.HOME) { selectTab(TabKind.HOME); return; }
        super.onBackPressed();
    }

    void cancelAnims() {
        for (ValueAnimator a : running) a.cancel();
        running.clear();
    }

    // ---------- dados (chaves preservadas desde a v3; migração v10) ----------
    Profile profileById(String id) {
        for (Profile p : profiles) if (p.id.equals(id)) return p;
        return null;
    }

    Profile activeProfile() {
        Profile p = profileById(activeProfileId);
        return p != null ? p : profiles.get(0);
    }

    String authorName(Tx t) {
        Profile p = profileById(t.profileId);
        return p != null ? p.name : t.profileName;
    }

    int authorColor(Tx t) {
        Profile p = profileById(t.profileId);
        return PROFILE_COLORS[(p != null ? p.colorIdx : 0) % PROFILE_COLORS.length];
    }

    void load() {
        // perfis (migração: sem perfis salvos, cria o Fernando com os dados atuais)
        profiles.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("profiles", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Profile pr = new Profile();
                pr.id = o.optString("id", "p" + (i + 1));
                pr.name = o.optString("name", "Perfil");
                pr.colorIdx = o.optInt("color", i);
                pr.photo = o.optString("photo", "");
                profiles.add(pr);
            }
        } catch (Exception ignored) {
        }
        if (profiles.isEmpty()) {
            Profile f = new Profile();
            f.id = "p1";
            f.name = "Fernando";
            f.colorIdx = 0;
            profiles.add(f);
        }
        activeProfileId = prefs.getString("active_profile", profiles.get(0).id);
        if (profileById(activeProfileId) == null) activeProfileId = profiles.get(0).id;

        // lançamentos (formato antigo sem perfil -> atribuídos ao Fernando)
        txs.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("txs", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Tx t = new Tx();
                t.id = o.optLong("id");
                t.income = o.optBoolean("in");
                t.cents = o.optLong("cents");
                t.desc = o.optString("desc");
                t.setCat(o.optString("cat", "Outros"));
                t.ts = o.optLong("ts");
                t.profileId = o.optString("prof", profiles.get(0).id);
                t.profileName = o.optString("profName", profiles.get(0).name);
                {
                    String rawKind = o.optString("kind", "");
                    t.kind = TxKind.fromKey(rawKind);
                    t.kindRaw = t.kind == TxKind.UNKNOWN ? rawKind : "";
                }
                t.refId = o.optString("ref", "");
                t.accountId = o.optString("acc", "principal");
                t.setTags(o.optString("tags", ""));
                {
                    String rawSrc = o.optString("catSrc", "");
                    t.catSource = CatSource.fromKey(rawSrc);
                    t.catSourceRaw = t.catSource == CatSource.UNKNOWN ? rawSrc : "";
                }
                t.catKey = o.optString("catKey", "");
                t.setSuggestedCat(o.optString("sugCat", ""));
                t.suggestionDismissed = o.optBoolean("sugOff", false);
                t.linkId = o.optString("link", "");
                t.reconPeriodStart = o.optLong("reconStart", 0);
                txs.add(t);
            }
        } catch (Exception ignored) {
        }
        sortTxs();

        fixedCosts.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("fixed_costs", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                FixedCost fc = new FixedCost();
                fc.id = o.optString("id");
                fc.name = o.optString("name");
                fc.cents = o.optLong("cents");
                fc.setCat(o.optString("cat", "Contas"));
                fc.day = o.optInt("day", 10);
                fc.profileId = o.optString("prof", "casa");
                JSONObject paid = o.optJSONObject("paid");
                if (paid != null) {
                    java.util.Iterator<String> keys = paid.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        int mk = MonthKeys.parseKey(k);
                        if (mk >= 0) fc.paidTxByMonth.put(mk, paid.optLong(k));
                        else fc.paidUnknownByMonth.put(k, paid.optLong(k));
                    }
                }
                fixedCosts.add(fc);
            }
        } catch (Exception ignored) {
        }

        boxes.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("boxes", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Box b = new Box();
                b.id = o.optString("id");
                b.name = o.optString("name");
                b.target = o.optLong("target");
                b.colorIdx = o.optInt("color", 1);
                {
                    String rawIcon = o.optString("icon", "target");
                    b.icon = BoxIcon.fromKey(rawIcon);
                    b.iconRaw = b.icon == BoxIcon.UNKNOWN ? rawIcon : "";
                }
                b.deadlineTs = o.optLong("deadline", 0);
                boxes.add(b);
            }
        } catch (Exception ignored) {
        }

        memories.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("assistant_memories", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                MemoryItem mi = new MemoryItem();
                mi.id = o.optString("id");
                {
                    String rawType = o.optString("type", "fato");
                    mi.type = MemoryType.fromKey(rawType);
                    mi.typeRaw = mi.type == MemoryType.UNKNOWN ? rawType : "";
                }
                mi.title = o.optString("title");
                mi.detail = o.optString("detail", "");
                mi.dateTs = o.optLong("date", 0);
                mi.budgetCents = o.optLong("budget", 0);
                {
                    String rawState = o.optString("state", "planejando");
                    mi.state = MemoryState.fromKey(rawState);
                    mi.stateRaw = mi.state == MemoryState.UNKNOWN ? rawState : "";
                }
                mi.profileId = o.optString("prof", profiles.get(0).id);
                mi.profileName = o.optString("profName", profiles.get(0).name);
                mi.createdTs = o.optLong("created", 0);
                mi.lastTs = o.optLong("last", 0);
                mi.boxId = o.optString("box", "");
                mi.lastCheckinDay = DayKeys.parseKey(o.optString("checkin", ""));
                if (!mi.title.isEmpty()) memories.add(mi);
            }
        } catch (Exception ignored) {
        }
        try {
            JSONObject d = new JSONObject(prefs.getString("dialogue_state", "{}"));
            {
                String rawStage = d.optString("stage", "");
                dialogueStage = DialogueStage.fromKey(rawStage);
                dialogueStageRaw = dialogueStage == DialogueStage.UNKNOWN
                        ? rawStage : "";
            }
            dialogueMemoryId = d.optString("memory", "");
        } catch (Exception ignored) {
        }
        remindersOn = prefs.getBoolean("reminders_on", false);
        {
            String rawFreq = prefs.getString("reminder_freq", "2x");
            reminderFreq = ReminderFreq.fromKey(rawFreq);
            reminderFreqRaw = reminderFreq == ReminderFreq.UNKNOWN ? rawFreq : "";
            if (reminderFreq == ReminderFreq.UNKNOWN) {
                reminderFreq = ReminderFreq.TWICE_WEEK;
            }
        }
        // Conversa única com o Bibo: um chat só, contínuo entre dias,
        // guardado no aparelho. Histórico antigo nunca se perde.
        chatLog.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("bibo_chat", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONArray e = arr.getJSONArray(i);
                chatLog.add(new String[]{e.optString(0), e.optString(1, "0"),
                        e.optString(2, "0")});
            }
        } catch (Exception ignored) {
        }
        features().load();
        migrateExistingCategories();
    }

    /**
     * Lançamento importado antigo em Outros ganha a categorização nova
     * sem precisar sincronizar: confiança alta aplica, média vira
     * sugestão. Categoria manual ou já classificada nunca é tocada, e
     * movimentação interna continua fora do fluxo, sem categoria de gasto.
     */
    /**
     * Prova de compras já contabilizadas por cartão: conta vinculada
     * de cartão com compras importadas e cartão local com parcelas
     * lançadas. É o que separa fatura vinculada (fora do fluxo, sem
     * duplicar) de fatura externa (saída em Dívidas e financiamentos).
     */
    PluggyImport.DebtContext buildDebtContext() {
        PluggyImport.DebtContext ctx = new PluggyImport.DebtContext();
        for (BolsoFeatures.Account ac : features().accounts) {
            if (ac.type != AccountType.CARD) continue;
            PluggyImport.CardEvidence ev = new PluggyImport.CardEvidence();
            ev.name = ac.name == null ? "" : ac.name;
            ev.accountExternalId = ac.id;
            if (ac.id != null && ac.id.startsWith("pluggy:")) {
                String[] parts = ac.id.split(":", 3);
                if (parts.length == 3) ev.profileId = parts[1];
            }
            long purchases = 0;
            for (Tx t : txs) {
                if (!ac.id.equals(t.accountId) || t.income) continue;
                if (t.catKind == CategoryKind.AJUSTE) continue;
                if (t.tags != null && (TagKind.has(t.tagMask, TagKind.PAGAMENTO_FATURA)
                        || TagKind.has(t.tagMask, TagKind.ESTORNO)
                        || TagKind.has(t.tagMask, TagKind.DUPLICADO_PENDENTE))) continue;
                purchases += t.cents;
            }
            ev.purchaseCents = purchases;
            ev.hasPurchases = purchases > 0;
            ctx.cards.add(ev);
        }
        for (BolsoFeatures.CreditCard card : features().cards) {
            PluggyImport.CardEvidence ev = new PluggyImport.CardEvidence();
            ev.name = card.name == null ? "" : card.name;
            long purchases = 0;
            boolean any = false;
            for (BolsoFeatures.Installment in : features().installments) {
                if (!card.id.equals(in.cardId)) continue;
                any = true;
                purchases += in.cents;
            }
            ev.purchaseCents = purchases;
            ev.invoiceCents = features().currentInvoiceTotal(card);
            ev.hasPurchases = any && purchases > 0;
            ctx.cards.add(ev);
        }
        return ctx;
    }

    void migrateExistingCategories() {
        boolean changed = false;
        // Migração de reparo versionada (1.3.4), antes de qualquer soma
        // ou tela: recalcula do zero as marcas automáticas de
        // movimentação interna e par de estorno dos lançamentos já
        // gravados, preservando só manual/aprendido de verdade. A
        // varredura da 1.3.3 desistia diante de perna oposta, chave
        // vazia ou origem ambígua e o Pix para terceiro continuou fora
        // dos gastos no aparelho real. Idempotente: roda a cada
        // abertura sem mudar nada na segunda vez, e carimba a versão.
        {
            java.util.List<PluggyImport.Tx> stored =
                    new java.util.ArrayList<PluggyImport.Tx>();
            java.util.Map<PluggyImport.Tx, Tx> back =
                    new java.util.HashMap<PluggyImport.Tx, Tx>();
            java.util.Map<String, String> owners =
                    new HashMap<String, String>();
            java.util.Set<String> learnedInternal =
                    new java.util.HashSet<String>();
            for (Profile pr : profiles) {
                owners.put(pr.id, pr.name);
                for (Categorizer.Association a
                        : features().catLearningOf(pr.id)) {
                    if ("Movimentação interna".equals(a.cat) && a.auto) {
                        learnedInternal.add(pr.id + "|"
                                + (a.income ? "in" : "out") + "|" + a.key);
                    }
                }
            }
            for (Tx t : txs) {
                if (t.kind != TxKind.OPENFINANCE) continue;
                PluggyImport.Tx pt = new PluggyImport.Tx();
                pt.income = t.income;
                pt.cents = t.cents;
                pt.desc = t.desc == null ? "" : t.desc;
                pt.setCat(t.cat == null ? "Outros" : t.cat);
                pt.ts = t.ts;
                pt.setTags(t.tags == null || t.tags.isEmpty()
                        ? "open-finance" : t.tags);
                pt.catSource = t.catSource;
                pt.catKey = t.catKey == null ? "" : t.catKey;
                pt.setSuggestedCat(t.suggestedCat == null ? "" : t.suggestedCat);
                pt.suggestionDismissed = t.suggestionDismissed;
                pt.profileId = t.profileId == null ? "" : t.profileId;
                pt.accountExternalId = t.accountId == null ? "" : t.accountId;
                pt.cardPayment = TagKind.has(pt.tagMask, TagKind.PAGAMENTO_FATURA);
                pt.countsFlow = countable(t);
                stored.add(pt);
                back.put(pt, t);
            }
            int repaired = PluggyImport.migrateStoredFlow(
                    stored, owners, learnedInternal, buildDebtContext(),
                    features().catLearning);
            if (repaired > 0) {
                for (PluggyImport.Tx pt : stored) {
                    Tx t = back.get(pt);
                    t.setCat(pt.cat);
                    t.setTags(pt.tags);
                    t.catSource = pt.catSource;
                    t.catKey = pt.catKey;
                    t.setSuggestedCat(pt.suggestedCat);
                }
                changed = true;
            }
            if (prefs.getInt("flow_repair_version", 0)
                    < PluggyImport.FLOW_REPAIR_VERSION) {
                if (changed) save();
                prefs.edit().putInt("flow_repair_version",
                        PluggyImport.FLOW_REPAIR_VERSION).apply();
                changed = false;
            }
        }
        for (Tx t : txs) {
            if (t.kind != TxKind.OPENFINANCE) continue;
            // Categoria manual/aprendida de dívida ou interna manda nas
            // tags: sem isso, tag automática antiga manteria fora do
            // fluxo um pagamento que a pessoa mandou contar.
            if (t.catSource == CatSource.MANUAL
                    || t.catSource == CatSource.LEARNED) {
                String tags = t.tags == null || t.tags.isEmpty()
                        ? "open-finance" : t.tags;
                if (t.catKind == CategoryKind.DIVIDAS) {
                    tags = PluggyImport.stripTag(tags, "pagamento-fatura");
                    tags = PluggyImport.stripTag(tags, "movimentacao-interna");
                    tags = PluggyImport.stripTag(tags, "confirmar-divida");
                    if (!tags.contains("divida-externa")) {
                        tags += ",divida-externa";
                    }
                } else if (t.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
                    tags = PluggyImport.stripTag(tags, "divida-externa");
                    tags = PluggyImport.stripTag(tags, "confirmar-divida");
                    if (!tags.contains("movimentacao-interna")) {
                        tags += ",movimentacao-interna";
                    }
                }
                if (!tags.equals(t.tags)) { t.setTags(tags); changed = true; }
            }
            if (t.catKey == null || t.catKey.isEmpty()) {
                t.catKey = Categorizer.extractKey(t.desc);
                changed = true;
            }
            if (t.catKind != CategoryKind.OUTROS) continue;
            if (t.catSource == CatSource.MANUAL) continue;
            if (t.tags != null && (TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA)
                    || TagKind.has(t.tagMask, TagKind.PAGAMENTO_FATURA)
                    || TagKind.has(t.tagMask, TagKind.DIVIDA_EXTERNA)
                    || TagKind.has(t.tagMask, TagKind.CONFIRMAR_DIVIDA)
                    || TagKind.has(t.tagMask, TagKind.DUPLICADO_PENDENTE))) continue;
            Categorizer.Result r = Categorizer.classify(t.desc, "", "", 0,
                    t.income, t.profileId, features().catLearningOf(t.profileId));
            if (r.confidence == CatConfidence.HIGH) {
                t.setCat(r.cat);
                t.catSource = r.source;
                t.setSuggestedCat("");
                if (r.catKind == CategoryKind.MOVIMENTACAO_INTERNA
                        && (!TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA))) {
                    t.setTags((t.tags == null || t.tags.isEmpty()
                            ? "open-finance" : t.tags) + ",movimentacao-interna");
                }
                changed = true;
            } else if (r.confidence == CatConfidence.MEDIUM
                    && !t.suggestionDismissed) {
                t.setSuggestedCat(r.cat);
                t.catSource = CatSource.SUGGESTED;
                changed = true;
            }
        }
        if (changed) save();
    }

    void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Tx t : txs) {
                JSONObject o = new JSONObject();
                o.put("id", t.id);
                o.put("in", t.income);
                o.put("cents", t.cents);
                o.put("desc", t.desc);
                o.put("cat", t.cat);
                o.put("ts", t.ts);
                o.put("prof", t.profileId);
                o.put("profName", t.profileName);
                o.put("kind", t.kind == TxKind.UNKNOWN ? t.kindRaw : t.kind.key);
                o.put("ref", t.refId);
                o.put("acc", t.accountId);
                o.put("tags", t.tags);
                o.put("catSrc", t.catSource == CatSource.UNKNOWN
                        ? t.catSourceRaw : t.catSource.key);
                o.put("catKey", t.catKey == null ? "" : t.catKey);
                o.put("sugCat", t.suggestedCat == null ? "" : t.suggestedCat);
                o.put("sugOff", t.suggestionDismissed);
                o.put("link", t.linkId == null ? "" : t.linkId);
                o.put("reconStart", t.reconPeriodStart);
                arr.put(o);
            }
            JSONArray parr = new JSONArray();
            for (Profile pr : profiles) {
                JSONObject o = new JSONObject();
                o.put("id", pr.id);
                o.put("name", pr.name);
                o.put("color", pr.colorIdx);
                o.put("photo", pr.photo == null ? "" : pr.photo);
                parr.put(o);
            }
            JSONArray farr = new JSONArray();
            for (FixedCost fc : fixedCosts) {
                JSONObject o = new JSONObject();
                o.put("id", fc.id);
                o.put("name", fc.name);
                o.put("cents", fc.cents);
                o.put("cat", fc.cat);
                o.put("day", fc.day);
                o.put("prof", fc.profileId);
                JSONObject paid = new JSONObject();
                for (Map.Entry<Integer, Long> e : fc.paidTxByMonth.entrySet()) {
                    paid.put(MonthKeys.keyString(e.getKey()),
                            e.getValue().longValue());
                }
                for (Map.Entry<String, Long> e
                        : fc.paidUnknownByMonth.entrySet()) {
                    paid.put(e.getKey(), e.getValue().longValue());
                }
                o.put("paid", paid);
                farr.put(o);
            }
            JSONArray barr = new JSONArray();
            for (Box b : boxes) {
                JSONObject o = new JSONObject();
                o.put("id", b.id);
                o.put("name", b.name);
                o.put("target", b.target);
                o.put("color", b.colorIdx);
                o.put("icon", b.icon == BoxIcon.UNKNOWN ? b.iconRaw : b.icon.key);
                o.put("deadline", b.deadlineTs);
                barr.put(o);
            }
            JSONArray marr = new JSONArray();
            for (MemoryItem mi : memories) {
                JSONObject o = new JSONObject();
                o.put("id", mi.id);
                o.put("type", mi.type == MemoryType.UNKNOWN ? mi.typeRaw : mi.type.key);
                o.put("title", mi.title);
                o.put("detail", mi.detail);
                o.put("date", mi.dateTs);
                o.put("budget", mi.budgetCents);
                o.put("state", mi.state == MemoryState.UNKNOWN
                        ? mi.stateRaw : mi.state.key);
                o.put("prof", mi.profileId);
                o.put("profName", mi.profileName);
                o.put("created", mi.createdTs);
                o.put("last", mi.lastTs);
                o.put("box", mi.boxId);
                o.put("checkin", DayKeys.keyString(mi.lastCheckinDay));
                marr.put(o);
            }
            JSONObject dialogue = new JSONObject();
            dialogue.put("stage", dialogueStage == DialogueStage.UNKNOWN
                    ? dialogueStageRaw : dialogueStage.key);
            dialogue.put("memory", dialogueMemoryId);
            prefs.edit()
                    .putString("assistant_memories", marr.toString())
                    .putString("dialogue_state", dialogue.toString())
                    .putString("txs", arr.toString())
                    .putString("profiles", parr.toString())
                    .putString("active_profile", activeProfileId)
                    .putString("fixed_costs", farr.toString())
                    .putString("boxes", barr.toString())
                    .apply();
        } catch (Exception ignored) {
        }
    }

    void sortTxs() {
        Collections.sort(txs, new Comparator<Tx>() {
            public int compare(Tx a, Tx b) {
                if (b.ts != a.ts) return b.ts > a.ts ? 1 : -1;
                return b.id > a.id ? 1 : -1;
            }
        });
    }

    long balance() {
        long s = 0;
        for (Tx t : txs) s += t.income ? t.cents : -t.cents;
        return s;
    }

    // instância única reutilizada: countable() roda por lançamento e
    // não pode alocar um FlowSettings novo a cada chamada
    final PluggyImport.FlowSettings flowSettingsCache =
            new PluggyImport.FlowSettings();

    PluggyImport.FlowSettings flowSettings() {
        flowSettingsCache.includeOwnTransfers = includeOwnTransfers;
        flowSettingsCache.includeWithdrawals = includeWithdrawals;
        return flowSettingsCache;
    }

    boolean countable(Tx t, long nowMs, PluggyImport.FlowSettings fs) {
        return PluggyImport.countsInFlow(t.income, t.catKind, t.kind,
                t.tagMask, t.ts, nowMs, fs);
    }

    boolean countable(Tx t) {
        // Regra única de fluxo do mês em PluggyImport.countsInFlow:
        // home, Estatísticas, assistente, orçamento e auditoria leem
        // da mesma decisão, sem caminho paralelo. Fora do fluxo, mas
        // dentro do extrato e do saldo: fatura vinculada, movimentação
        // interna, estorno, saque e duplicado PENDING. Dívida externa
        // conta como saída; conta própria e saque só entram se a
        // pessoa ligar em Perfil, Movimentações de dinheiro.
        return PluggyImport.countsInFlow(t.income, t.catKind, t.kind, t.tagMask,
                t.ts, System.currentTimeMillis(), flowSettings());
    }

    String auditReason(Tx t) {
        return PluggyImport.auditReason(t.income, t.catKind, t.kind, t.tagMask,
                t.ts, System.currentTimeMillis(), flowSettings(),
                t.catSource);
    }

    /** Mês do lançamento pela data dele, em America/Sao_Paulo: split
        ano/mês da data, nunca a data de sincronização ou atualização. */
    boolean sameMonth(long ts) {
        return PluggyImport.sameMonth(ts, System.currentTimeMillis());
    }

    long monthIn() {
        long s = 0;
        long now = System.currentTimeMillis();
        int target = PluggyImport.monthIndex(now);
        PluggyImport.FlowSettings fs = flowSettings();
        for (Tx t : txs) {
            if (t.income && PluggyImport.monthIndex(t.ts) == target
                    && countable(t, now, fs)) s += t.cents;
        }
        return s;
    }

    long monthOut() {
        long s = 0;
        long now = System.currentTimeMillis();
        int target = PluggyImport.monthIndex(now);
        PluggyImport.FlowSettings fs = flowSettings();
        for (Tx t : txs) {
            if (!t.income && PluggyImport.monthIndex(t.ts) == target
                    && countable(t, now, fs)) s += t.cents;
        }
        return s;
    }

    Map<String, Long> monthOutByCat() {
        Map<String, Long> m = new LinkedHashMap<String, Long>();
        long now = System.currentTimeMillis();
        int target = PluggyImport.monthIndex(now);
        PluggyImport.FlowSettings fs = flowSettings();
        for (Tx t : txs) {
            if (!t.income && PluggyImport.monthIndex(t.ts) == target
                    && countable(t, now, fs)) {
                Long v = m.get(t.cat);
                m.put(t.cat, (v == null ? 0 : v) + t.cents);
            }
        }
        List<Map.Entry<String, Long>> list = new ArrayList<Map.Entry<String, Long>>(m.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Long>>() {
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return b.getValue().compareTo(a.getValue());
            }
        });
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        for (Map.Entry<String, Long> e : list) out.put(e.getKey(), e.getValue());
        return out;
    }

    long monthInOf(String profileId) {
        long s = 0;
        for (Tx t : txs) if (t.income && sameMonth(t.ts) && countable(t) && profileId.equals(t.profileId)) s += t.cents;
        return s;
    }

    long monthOutOf(String profileId) {
        long s = 0;
        for (Tx t : txs) if (!t.income && sameMonth(t.ts) && countable(t) && profileId.equals(t.profileId)) s += t.cents;
        return s;
    }

    /** Chave mês/ano numérica (dezembro = mês 12); string só no JSON. */
    int monthKey(long ts) {
        return PluggyImport.monthIndex(ts);
    }

    Tx addTx(boolean income, long cents, String desc, String cat, long ts) {
        return addTx(income, cents, desc, cat, ts, activeProfile(),
                TxKind.NORMAL, "");
    }

    Tx addTx(boolean income, long cents, String desc, String cat, long ts,
             Profile author, TxKind kind, String refId) {
        Tx t = new Tx();
        t.id = System.currentTimeMillis() * 1000 + (txs.size() % 1000);
        t.income = income;
        t.cents = cents;
        t.desc = desc;
        t.setCat(cat);
        t.ts = ts;
        t.profileId = author.id;
        t.profileName = author.name;
        t.kind = kind;
        t.refId = refId;
        t.catSource = CatSource.MANUAL;
        t.catKey = Categorizer.extractKey(desc);
        t.accountId = features().activeAccountId();
        txs.add(t);
        sortTxs();
        save();
        if (!income && shellReady) features().checkBudgetAlert(t);
        return t;
    }

    /** Dados mudaram: atualiza o que está visível e marca o resto p/ atualizar ao abrir. */
    void onDataChanged() {
        dirty.add(TabKind.HOME);
        dirty.add(TabKind.HISTORY);
        dirty.add(TabKind.STATS);
        dirty.add(TabKind.PROFILE);
        refreshVisible();
    }

    void refreshVisible() {
        if (!shellReady) return;
        if (currentTab == TabKind.HOME && dirty.contains(TabKind.HOME)) refreshHome();
        if (currentTab == TabKind.HISTORY && dirty.contains(TabKind.HISTORY)) refreshHistoryList(true);
        if (currentTab == TabKind.STATS && dirty.contains(TabKind.STATS)) refreshStats();
        if (currentTab == TabKind.PROFILE && dirty.contains(TabKind.PROFILE)) refreshProfile();
    }

    // ---------- util ----------
    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    String money(long cents) {
        return Money.format(cents);
    }

    /** Valor curto p/ linhas apertadas: sem centavos quando é real inteiro. */
    String moneyCompact(long cents) {
        return Money.compact(cents);
    }

    /** v18: zero é neutro — sem sinal e sem cor de entrada/gasto. */
    String signedMoney(long cents, boolean income) {
        if (cents == 0) return money(0);
        return (income ? "+ " : "− ") + money(Math.abs(cents));
    }

    int signedColor(long cents, boolean income) {
        if (cents == 0) return INK;
        return income ? GREEN : RED;
    }

    /**
     * Dinheiro nunca trunca nem quebra: 1 linha, sem reticências, e a fonte
     * encolhe até caber na largura real da view. O autosize do Android não
     * encolheu no aparelho (projeção de milhões cortava o "R"), então a
     * medida é manual: mede o texto no tamanho máximo e escala a fonte.
     * Reage a mudança de texto (saldo animado, refresh) e de largura.
     */
    TextView fitMoney(final TextView t, final float maxSp) {
        t.setSingleLine(true);
        t.setEllipsize(null);
        if (t.getTag() == null) {
            t.setTag(Float.valueOf(maxSp));
            t.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence c, int a, int b, int n) { }
                public void onTextChanged(CharSequence c, int a, int b, int n) { }
                public void afterTextChanged(Editable e) { shrinkToFit(t); }
            });
            t.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                public void onLayoutChange(View v, int l, int tp, int r, int b,
                                           int ol, int ot, int orr, int ob) {
                    if (r - l != orr - ol) shrinkToFit(t);
                }
            });
        } else {
            t.setTag(Float.valueOf(maxSp));
        }
        t.post(new Runnable() { public void run() { shrinkToFit(t); } });
        return t;
    }

    void shrinkToFit(TextView t) {
        Object tag = t.getTag();
        if (!(tag instanceof Float)) return;
        float maxSp = (Float) tag;
        int avail = t.getWidth() - t.getPaddingLeft() - t.getPaddingRight();
        CharSequence text = t.getText();
        if (avail <= 0 || text == null || text.length() == 0) return;
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        Paint paint = new Paint(t.getPaint());
        paint.setTextSize(maxSp * scaled);
        float measured = paint.measureText(text.toString());
        float size = maxSp;
        if (measured > avail) {
            size = Math.max(9f, maxSp * avail / measured * 0.99f);
        }
        if (Math.abs(t.getTextSize() / scaled - size) > 0.1f) {
            t.setTextSize(size);
        }
    }

    /** v18: fração de barra — 0% é vazio de verdade, 100% cheio sem passar;
     *  largura mínima só para valor > 0 (senão zero ganhava um tracinho). */
    float barFrac(float frac) {
        if (frac <= 0f) return 0f;
        if (frac >= 1f) return 1f;
        return Math.max(0.01f, frac);
    }

    String dateStr(long ts) {
        return new SimpleDateFormat("dd/MM/yyyy", new Locale("pt", "BR")).format(new Date(ts));
    }

    String shortDate(long ts) {
        String s = new SimpleDateFormat("d MMM", new Locale("pt", "BR")).format(new Date(ts));
        return s.replace(".", "");
    }

    Long parseMoney(String s, boolean allowZero) {
        if (s == null) return null;
        s = s.trim().replace("R$", "").replace(" ", "");
        if (s.isEmpty()) return null;
        try {
            if (s.contains(",")) s = s.replace(".", "").replace(",", ".");
            double v = Double.parseDouble(s);
            if (v < 0 || (v == 0 && !allowZero)) return null;
            return Math.round(v * 100.0);
        } catch (Exception e) {
            return null;
        }
    }

    int iconFor(String cat) {
        return iconFor(CategoryKind.fromKey(cat));
    }

    int iconFor(CategoryKind cat) {
        switch (cat) {
            case SALARIO_FREELA: return R.drawable.ic_briefcase;
            case MERCADO: return R.drawable.ic_cart;
            case TRANSPORTE: return R.drawable.ic_bus;
            case MORADIA: return R.drawable.ic_house;
            case CONTAS: return R.drawable.ic_receipt;
            case LAZER: return R.drawable.ic_play;
            case SAUDE: return R.drawable.ic_health;
            case ALIMENTACAO_DELIVERY: return R.drawable.ic_cart;
            case STREAMING: return R.drawable.ic_play;
            case COMPRAS_ONLINE: return R.drawable.ic_cart;
            case BELEZA: return R.drawable.ic_spark;
            case EDUCACAO: return R.drawable.ic_list;
            case TAXAS: return R.drawable.ic_receipt;
            case JOGOS_DE_AZAR: return R.drawable.ic_target;
            case DIVIDAS: return R.drawable.ic_receipt;
            case RENDIMENTOS: return R.drawable.ic_arrow_up;
            case AJUSTE: return R.drawable.ic_sliders;
            default: return R.drawable.ic_grid;
        }
    }

    ImageView icon(int res, int sizeDp, int tint) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setLayoutParams(lp(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    FrameLayout iconBadge(int res, int bg, int tint, int boxDp, int iconDp) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(rounded(bg, 999));
        ImageView iv = icon(res, iconDp, tint);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(iconDp), dp(iconDp));
        p.gravity = Gravity.CENTER;
        f.addView(iv, p);
        f.setLayoutParams(lp(dp(boxDp), dp(boxDp)));
        return f;
    }

    GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    GradientDrawable roundedTop(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        float r = dp(radiusDp);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    GradientDrawable gradientPrimary(int radiusDp) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{PRIMARY2, PRIMARY});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }


    GlassDrawable glass(float radiusDp) {
        return new GlassDrawable(dp(radiusDp), getResources().getDisplayMetrics().density);
    }


    /** EditText da marca: cursor petróleo, seleção menta, sem underline padrão. */
    void styleEditText(EditText e) {
        e.setHighlightColor(Color.argb(120, 183, 240, 74));
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cursor = new GradientDrawable();
            cursor.setColor(PRIMARY);
            cursor.setSize(Math.max(2, dp(2)), dp(20));
            e.setTextCursorDrawable(cursor);
        }
    }

    /** Botão sem elevação/sombra do tema: plano, como a linguagem v8/v9. */
    void flatButton(Button b) {
        b.setElevation(0f);
        b.setStateListAnimator(null);
    }

    Typeface weight(int w) {
        if (w >= 800) return fontExtra;
        if (w >= 700) return fontBold;
        if (w >= 600) return fontSemi;
        if (w >= 500) return fontMedium;
        return fontRegular;
    }

    TextView tvW(String text, float size, int color, int w) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(weight(w));
        t.setIncludeFontPadding(false);
        return t;
    }

    TextView num(TextView t) {
        t.setFontFeatureSettings("tnum");
        return t;
    }

    TextView eyebrow(String text, int color) {
        TextView t = tvW(text.toUpperCase(new Locale("pt", "BR")), 10.5f, color, 600);
        t.setLetterSpacing(0.14f);
        return t;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    LinearLayout.LayoutParams weightLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** v14: linha compacta — altura sempre conforme o conteúdo, nunca estica. */
    LinearLayout.LayoutParams rowLp() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** v14: texto de linha em 1 linha com reticências (nome longo não infla o card). */
    TextView oneLine(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    /** Texto que cabe inteiro: quebra em até 2 linhas, nunca reticências. */
    TextView wrapLabel(TextView t) {
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setEllipsize(null);
        return t;
    }

    void addSpace(LinearLayout parent, int hDp) {
        // v15 (causa raiz do bug do custo fixo): largura 0, nunca MATCH_PARENT.
        // Espaçador MATCH_PARENT dentro de coluna wrap-content (ex.: coluna da
        // direita da linha de custo fixo) inflava a coluna até a largura toda,
        // esmagando o meio (nome/vencimento invisíveis) e empurrando o valor
        // para fora da borda ("R$ 90" cortado, ação Pagar fora da tela).
        parent.addView(new View(this), lp(0, dp(hDp)));
    }

    void hideKeyboard() {
        View v = getCurrentFocus();
        if (v != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        }
    }

    /** Formata o valor enquanto digita: 15000 -> 150,00 (aceita só dígitos). */
    void attachMoneyMask(final EditText e) {
        e.addTextChangedListener(new TextWatcher() {
            boolean editing = false;
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable ed) {
                if (editing) return;
                String digits = ed.toString().replaceAll("[^0-9]", "");
                if (digits.length() > 12) digits = digits.substring(0, 12);
                String formatted = "";
                if (!digits.isEmpty()) {
                    long cents = Long.parseLong(digits);
                    formatted = String.format(new Locale("pt", "BR"), "%,d", cents / 100)
                            + String.format(new Locale("pt", "BR"), ",%02d", cents % 100);
                }
                if (!formatted.equals(ed.toString())) {
                    editing = true;
                    e.setText(formatted);
                    e.setSelection(formatted.length());
                    editing = false;
                }
            }
        });
    }

    // ---------- animações ----------
    void pressEffect(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                } else if (e.getAction() == MotionEvent.ACTION_UP
                        || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(160)
                            .setInterpolator(new OvershootInterpolator(2f)).start();
                }
                return false;
            }
        });
    }

    void enterAnim(View v, long delay) {
        v.setAlpha(0f);
        v.setTranslationY(dp(18));
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay)
                .setDuration(380).setInterpolator(new DecelerateInterpolator()).start();
    }

    void staggerOnce(LinearLayout content) {
        int n = Math.min(content.getChildCount(), 14);
        for (int i = 0; i < n; i++) enterAnim(content.getChildAt(i), i * 45L);
    }

    /** Contagem de valor: só quando o número realmente muda. */
    void animateMoney(final TextView target, long fromCents, long toCents) {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(700);
        a.setInterpolator(new DecelerateInterpolator());
        final long from = fromCents, to = toCents;
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator anim) {
                float f = (Float) anim.getAnimatedValue();
                target.setText(money(Math.round(from + (to - from) * f)));
            }
        });
        running.add(a);
        a.start();
    }

    void shake(final View v) {
        v.animate().translationX(dp(8)).setDuration(60)
                .withEndAction(new Runnable() {
                    public void run() {
                        v.animate().translationX(dp(-6)).setDuration(70)
                                .withEndAction(new Runnable() {
                                    public void run() {
                                        v.animate().translationX(0).setDuration(90).start();
                                    }
                                }).start();
                    }
                }).start();
    }


    /** v16: Bibo, o urso mascote, no tamanho pedido. */
    MascotView mascot(int sizeDp, int expr) {
        MascotView m = new MascotView(this);
        m.setFont(fontExtra);
        m.setBaseExpression(expr);
        m.setLayoutParams(lp(dp(sizeDp), dp(sizeDp)));
        m.setTapListener(new Runnable() {
            public void run() { BiboSounds.play(MainActivity.this, prefs, BiboSounds.TAP); }
        });
        return m;
    }

    /** Salva a conversa única com o Bibo (histórico contínuo). */
    void saveChat() {
        try {
            JSONArray arr = new JSONArray();
            for (String[] e : chatLog) {
                JSONArray item = new JSONArray();
                item.put(e[0]); item.put(e[1]); item.put(e[2]);
                arr.put(item);
            }
            prefs.edit().putString("bibo_chat", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /**
     * Reação do Bibo a cada ação importante, com som próprio: entrada
     * vira olho cifrão com chuva de moedas, gasto é choro, caixinha e
     * meta comemoram, erro preocupa. Retorno imediato, sempre com a
     * transição suave do animador.
     */
    void reactAction(ReactionKind kind) {
        if (kind == ReactionKind.ENTRADA) {
            reactMascots(MascotView.MONEY, 2600);
            BiboSounds.play(this, prefs, BiboSounds.COIN);
        } else if (kind == ReactionKind.GASTO) {
            reactMascots(MascotView.CRY, 2200);
            BiboSounds.play(this, prefs, BiboSounds.SPEND);
        } else if (kind == ReactionKind.TRANSFERENCIA) {
            reactMascots(MascotView.HAPPY, 1800);
            BiboSounds.play(this, prefs, BiboSounds.TAP);
        } else if (kind == ReactionKind.CAIXINHA || kind == ReactionKind.META) {
            reactMascots(MascotView.CELEBRATE, 2600);
            BiboSounds.play(this, prefs, BiboSounds.CELEBRATE);
        } else if (kind == ReactionKind.RETIRADA) {
            reactMascots(MascotView.WORRIED, 1800);
            BiboSounds.play(this, prefs, BiboSounds.SPEND);
        } else if (kind == ReactionKind.ERRO) {
            reactMascots(MascotView.WORRIED, 2000);
            BiboSounds.play(this, prefs, BiboSounds.SAD);
        } else if (kind == ReactionKind.SYNC_OK) {
            reactMascots(MascotView.CELEBRATE, 2000);
            BiboSounds.play(this, prefs, BiboSounds.CELEBRATE);
        } else if (kind == ReactionKind.SYNC_ERRO) {
            reactMascots(MascotView.SURPRISED, 2000);
            BiboSounds.play(this, prefs, BiboSounds.SAD);
        }
    }

    /** Reação do Bibo onde ele estiver visível (home/assistente). */
    void reactMascots(int expr, long durationMs) {
        pendingMascotExpr = expr;
        pendingMascotUntil = System.currentTimeMillis() + durationMs;
        if (homeMascot != null) homeMascot.react(expr, durationMs);
        if (assistantMascot != null) assistantMascot.react(expr, durationMs);
        if (bubbleMascot != null) bubbleMascot.react(expr, durationMs);
    }

    LinearLayout wordmark(float size, int color) {
        LinearLayout r = row();
        r.addView(tvW("bolso", size, color, 800));
        r.addView(tvW(".", size, ACCENT, 800));
        return r;
    }

    // ---------- splash (uma vez, na abertura) ----------
    void showSplash() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(gradientPrimary(0));
        LinearLayout center = col();
        center.setGravity(Gravity.CENTER);
        FrameLayout logoWrap = new FrameLayout(this);
        MascotView bibo = mascot(168, MascotView.HAPPY);
        bibo.react(MascotView.CELEBRATE, 1000);
        FrameLayout.LayoutParams lip = new FrameLayout.LayoutParams(dp(168), dp(168));
        lip.gravity = Gravity.CENTER;
        logoWrap.addView(bibo, lip);
        LinearLayout.LayoutParams lwp = lp(dp(176), dp(176));
        lwp.gravity = Gravity.CENTER_HORIZONTAL;
        center.addView(logoWrap, lwp);
        addSpace(center, 22);
        LinearLayout wm = wordmark(40, Color.WHITE);
        wm.setGravity(Gravity.CENTER);
        center.addView(wm);
        addSpace(center, 6);
        TextView tag = tvW("seu dinheiro, no seu bolso — com o Bibo de olho", 14.5f, Color.rgb(190, 220, 210), 500);
        tag.setGravity(Gravity.CENTER);
        center.addView(tag);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.CENTER;
        root.addView(center, cp);
        setContentView(root);

        logoWrap.setScaleX(0.6f);
        logoWrap.setScaleY(0.6f);
        logoWrap.setAlpha(0f);
        logoWrap.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(520)
                .setInterpolator(new OvershootInterpolator(1.6f)).start();
        wm.setAlpha(0f);
        wm.setTranslationY(dp(16));
        wm.animate().alpha(1f).translationY(0f).setStartDelay(220).setDuration(420)
                .setInterpolator(new DecelerateInterpolator()).start();
        tag.setAlpha(0f);
        tag.animate().alpha(1f).setStartDelay(420).setDuration(420).start();

        handler.postDelayed(new Runnable() {
            public void run() {
                if (features().hasPin()) {
                    setContentView(features().lockScreen(new Runnable() {
                        public void run() {
                            pinGatePassed = true;
                            buildShell();
                            processPendingCaixa();
                        }
                    }));
                } else {
                    pinGatePassed = true;
                    buildShell();
                    processPendingCaixa();
                }
            }
        }, 1050);
    }

    // ---------- casca persistente ----------
    void buildShell() {
        shell = new FrameLayout(this);
        shell.setBackgroundColor(BG);

        LinearLayout main = col();
        main.setBackgroundColor(BG);
        pageHost = new FrameLayout(this);
        pageHost.setBackgroundColor(BG);
        main.addView(pageHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        main.addView(bottomNav());
        shell.addView(main, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        overlayHost = new FrameLayout(this);
        overlayHost.setBackgroundColor(BG);
        overlayHost.setVisibility(View.GONE);
        shell.addView(overlayHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        snackHost = new FrameLayout(this);
        shell.addView(snackHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        shell.addView(buildBiboBubble(), bubbleLayoutParams());

        sheetHost = new FrameLayout(this);
        sheetHost.setVisibility(View.GONE);
        shell.addView(sheetHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Insets do sistema: conteúdo nunca fica atrás da barra de status,
        // da barra de gestos nem do teclado (edge-to-edge do Android novo).
        shell.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = insets.getSystemWindowInsetTop();
                int bottom = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 30) {
                    int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                    bottom = Math.max(bottom, ime);
                }
                v.setPadding(0, top, 0, bottom);
                return insets;
            }
        });
        setContentView(shell);
        // carrega os modelos locais fora da thread principal (classificador + GRU)
        new Thread(new Runnable() {
            public void run() { brain(); generative(); biboIntents(); unified(); }
        }).start();
        shell.requestApplyInsets();
        shellReady = true;
        updateNav();
        showPage(currentTab, true);
        updateBubbleVisibility();
    }

    /**
     * Bibo flutuante: bolha no canto inferior direito, acima da
     * navegação para não cobrir ação principal. Arrasta na vertical
     * com encaixe suave e posição lembrada; toque abre a conversa
     * única com histórico e contexto. Some na tela do chat, em
     * overlay e em sheet, onde o Bibo já está presente ou atrapalharia.
     */
    FrameLayout buildBiboBubble() {
        biboBubble = new FrameLayout(this);
        biboBubble.setBackground(rounded(CARD, 999));
        biboBubble.setElevation(dp(6));
        bubbleMascot = mascot(54, MascotView.NEUTRAL);
        bubbleMascot.setClickable(false);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(dp(54), dp(54));
        mp.gravity = Gravity.CENTER;
        biboBubble.addView(bubbleMascot, mp);
        bubbleFracY = prefs.getFloat("bibo_bubble_y", -1f);
        biboBubble.setOnTouchListener(new View.OnTouchListener() {
            float downRawY, startTransY;
            boolean dragged;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawY = e.getRawY();
                        startTransY = v.getTranslationY();
                        dragged = false;
                        v.animate().scaleX(0.94f).scaleY(0.94f)
                                .setDuration(120).start();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = e.getRawY() - downRawY;
                        if (Math.abs(dy) > dp(8)) dragged = true;
                        if (dragged && shell != null) {
                            float maxUp = -(shell.getHeight() * 0.62f);
                            v.setTranslationY(Math.max(maxUp,
                                    Math.min(0f, startTransY + dy)));
                            if (bubbleMascot != null) {
                                bubbleMascot.lookAt(0f, dy > 0 ? 0.7f : -0.7f);
                            }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(180)
                                .setInterpolator(new OvershootInterpolator(2f))
                                .start();
                        if (dragged) {
                            // Encaixe suave: assenta onde soltou, lembra.
                            if (shell != null && shell.getHeight() > 0) {
                                bubbleFracY = -v.getTranslationY()
                                        / (shell.getHeight() * 0.62f);
                                prefs.edit().putFloat("bibo_bubble_y",
                                        bubbleFracY).apply();
                            }
                            if (bubbleMascot != null) {
                                bubbleMascot.react(MascotView.HAPPY, 900);
                            }
                        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                            BiboSounds.play(MainActivity.this, prefs,
                                    BiboSounds.TAP);
                            if (bubbleMascot != null) {
                                bubbleMascot.react(MascotView.CELEBRATE, 700);
                            }
                            selectTab(TabKind.ASSISTANT);
                        }
                        return true;
                    }
                }
                return false;
            }
        });
        return biboBubble;
    }

    FrameLayout.LayoutParams bubbleLayoutParams() {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(64), dp(64));
        p.gravity = Gravity.BOTTOM | Gravity.END;
        p.setMargins(0, 0, dp(16), dp(96)); // acima da navegação
        return p;
    }

    void updateBubbleVisibility() {
        if (biboBubble == null) return;
        boolean show = shellReady && pinGatePassed
                && currentTab != TabKind.ASSISTANT
                && !overlayOpen && !sheetOpen;
        if (show && bubbleFracY >= 0 && shell != null
                && shell.getHeight() > 0) {
            biboBubble.setTranslationY(
                    -bubbleFracY * shell.getHeight() * 0.62f);
        }
        if (show && biboBubble.getVisibility() != View.VISIBLE) {
            biboBubble.setVisibility(View.VISIBLE);
            biboBubble.setAlpha(0f);
            biboBubble.setScaleX(0.7f);
            biboBubble.setScaleY(0.7f);
            biboBubble.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(280)
                    .setInterpolator(new OvershootInterpolator(1.8f)).start();
        } else if (!show) {
            biboBubble.animate().cancel();
            biboBubble.setVisibility(View.GONE);
        }
    }

    /**
     * Scroll rápido deixa o Bibo tonto: para baixo ele é jogado para
     * baixo e pula de volta; para cima ele cai e quica. Vale para a
     * tela principal e para a bolha flutuante nas outras telas.
     */
    void onFastScroll(int dyPx, long dtMs) {
        if (dtMs <= 0) return;
        float velocityDp = Math.abs(dyPx) / Math.max(1f, dp(1))
                / (dtMs / 1000f);
        if (velocityDp < 2600f) return;
        long now = System.currentTimeMillis();
        if (now - lastDizzyAt < 2600) return;
        lastDizzyAt = now;
        reactMascots(dyPx > 0 ? MascotView.DIZZY_DOWN
                : MascotView.DIZZY_UP, 1500);
        BiboSounds.play(this, prefs, BiboSounds.DIZZY);
    }

    LinearLayout bottomNav() {
        LinearLayout navWrap = col();
        navWrap.setBackgroundColor(CARD);
        View line = new View(this);
        line.setBackgroundColor(HAIRLINE);
        navWrap.addView(line, lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2)));
        LinearLayout nav = row();
        nav.setPadding(dp(8), dp(8), dp(8), dp(8));
        int[] icons = {R.drawable.ic_home, R.drawable.ic_list, R.drawable.ic_chart,
                R.drawable.ic_chat, R.drawable.ic_user};
        String[] labels = {"Início", "Extrato", "Estatísticas", "Bibo", "Perfil"};
        for (int i = 0; i < TABS.length; i++) {
            final TabKind tab = TABS[i];
            LinearLayout cell = col();
            cell.setGravity(Gravity.CENTER);
            FrameLayout iconWrap = new FrameLayout(this);
            ImageView iv = icon(icons[i], 22, MUTED);
            FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(22), dp(22));
            ip.gravity = Gravity.CENTER;
            iconWrap.addView(iv, ip);
            LinearLayout.LayoutParams wp = lp(dp(46), dp(28));
            wp.gravity = Gravity.CENTER_HORIZONTAL;
            cell.addView(iconWrap, wp);
            addSpace(cell, 2);
            TextView label = tvW(labels[i], 10, MUTED, 500);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            cell.addView(label);
            navCells[i] = cell;
            navIconWraps[i] = iconWrap;
            navIcons[i] = iv;
            navLabels[i] = label;
            cell.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { selectTab(tab); }
            });
            nav.addView(cell, new LinearLayout.LayoutParams(0, dp(56), 1f));
        }
        navWrap.addView(nav);
        return navWrap;
    }

    /** Aba ativa: pílula mínima só atrás do ícone + cor petróleo. Nada de oval gigante. */
    void updateNav() {
        for (int i = 0; i < TABS.length; i++) {
            boolean sel = TABS[i] == currentTab;
            navCells[i].setBackground(null);
            navIconWraps[i].setBackground(sel ? rounded(MINT_SOFT, 999) : null);
            navIcons[i].setColorFilter(sel ? PRIMARY : MUTED);
            navLabels[i].setTextColor(sel ? PRIMARY : MUTED);
            navLabels[i].setTypeface(sel ? fontSemi : fontMedium);
        }
    }

    void selectTab(TabKind tab) {
        if (tab == currentTab && pages.containsKey(tab)) return;
        currentTab = tab;
        updateNav();
        int idx = 0;
        for (int i = 0; i < TABS.length; i++) if (TABS[i] == tab) idx = i;
        navCells[idx].setScaleX(0.92f);
        navCells[idx].setScaleY(0.92f);
        navCells[idx].animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(2f)).start();
        showPage(tab, false);
        updateBubbleVisibility();
        if (tab == TabKind.ASSISTANT) {
            scrollChatToBottom();
            handler.postDelayed(new Runnable() {
                public void run() { maybeAssistantCheckin(); }
            }, 350);
        }
    }

    /**
     * Mostra a página da aba. Página já construída continua viva (rolagem,
     * filtro, conversa e campos preservados); só alterna visibilidade com
     * crossfade curto. Se os dados mudaram, atualiza só a parte dinâmica.
     */
    void showPage(TabKind tab, boolean first) {
        View page = pages.get(tab);
        if (page == null) {
            page = buildPage(tab);
            pages.put(tab, page);
            pageHost.addView(page, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            dirty.remove(tab);
        } else if (dirty.contains(tab)) {
            if (tab == TabKind.HOME) refreshHome();
            else if (tab == TabKind.HISTORY) refreshHistoryList(false);
            else if (tab == TabKind.STATS) refreshStats();
            else if (tab == TabKind.PROFILE) refreshProfile();
        }
        for (Map.Entry<TabKind, View> e : pages.entrySet()) {
            View p = e.getValue();
            if (e.getKey() == tab) {
                if (p.getVisibility() != View.VISIBLE) {
                    p.setVisibility(View.VISIBLE);
                    if (!first) {
                        p.setAlpha(0f);
                        p.setTranslationY(dp(10));
                        p.animate().alpha(1f).translationY(0f).setDuration(220)
                                .setInterpolator(new DecelerateInterpolator()).start();
                    }
                }
            } else if (p.getVisibility() == View.VISIBLE) {
                p.animate().cancel();
                p.setVisibility(View.GONE);
            }
        }
    }

    View buildPage(TabKind tab) {
        if (tab == TabKind.ASSISTANT) return buildAssistantPage(); // chat
        ScrollView scroll = tab == TabKind.HOME
                ? new PullScrollView(this) : new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        // O olhar do Bibo acompanha a rolagem; scroll rápido demais
        // deixa ele tonto (jogado para baixo ou caindo, conforme a
        // direção), na home e na bolha flutuante das outras telas.
        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            long lastT = 0;
            public void onScrollChange(View v, int x, int y, int oldX, int oldY) {
                if (y == oldY) return;
                if (homeMascot != null) {
                    homeMascot.lookAt(0f, y > oldY ? 0.75f : -0.75f);
                }
                if (bubbleMascot != null) {
                    bubbleMascot.lookAt(0f, y > oldY ? 0.75f : -0.75f);
                }
                long now = System.currentTimeMillis();
                if (lastT > 0) onFastScroll(y - oldY, now - lastT);
                lastT = now;
            }
        });
        LinearLayout content = col();
        content.setPadding(dp(24), dp(20), dp(24), dp(40));
        scroll.addView(content);
        if (tab == TabKind.HOME) buildHome(content);
        else if (tab == TabKind.HISTORY) buildHistory(content);
        else if (tab == TabKind.STATS) buildStats(content);
        else if (tab == TabKind.PROFILE) buildProfile(content);
        staggerOnce(content); // entrada escalonada só na primeira construção
        if (tab != TabKind.HOME) return scroll;
        FrameLayout root = new FrameLayout(this);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(buildPullIndicator());
        return root;
    }

    /** Pílula do swipe: Bibo pequeno + estado curto, escondida no topo. */
    LinearLayout buildPullIndicator() {
        pullIndicator = row();
        pullIndicator.setBackground(rounded(TONAL, 999));
        pullIndicator.setPadding(dp(12), dp(6), dp(16), dp(6));
        pullIndicator.setGravity(Gravity.CENTER_VERTICAL);
        pullMascot = mascot(34, MascotView.NEUTRAL);
        pullIndicator.addView(pullMascot);
        pullLabel = tvW("Puxe para sincronizar", 13, INK, 700);
        pullLabel.setPadding(dp(8), 0, 0, 0);
        pullLabel.setSingleLine(true);
        pullIndicator.addView(pullLabel);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(10);
        pullIndicator.setLayoutParams(lp);
        pullIndicator.setAlpha(0f);
        pullIndicator.setTranslationY(-dp(56));
        pullIndicator.setVisibility(View.INVISIBLE);
        return pullIndicator;
    }

    OpenFinance openFinance() {
        if (openFinanceSync == null) {
            openFinanceSync = new OpenFinance(this, features());
        }
        return openFinanceSync;
    }

    void setPullState(float pullPx, float thresholdPx) {
        if (pullIndicator == null) return;
        boolean configured = openFinance().hasConfiguredProfile();
        pullLabel.setText(PluggyImport.pullLabel(pullPx, thresholdPx,
                pullSyncing, configured));
        float progress = Math.max(0f, Math.min(1f, pullPx / thresholdPx));
        pullIndicator.setVisibility(View.VISIBLE);
        pullIndicator.setAlpha(Math.max(0.25f, progress));
        pullIndicator.setTranslationY(-dp(56) + pullPx * 0.55f);
        pullMascot.setRotation(progress * 18f);
        if (homeMascot != null) homeMascot.lookAt(0f, -0.6f);
    }

    void hidePullIndicator() {
        if (pullIndicator == null) return;
        pullIndicator.animate().alpha(0f).translationY(-dp(56))
                .setDuration(240).setInterpolator(new DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    public void run() {
                        if (!pullSyncing) {
                            pullIndicator.setVisibility(View.INVISIBLE);
                        }
                    }
                }).start();
        pullMascot.setRotation(0f);
    }

    /** Soltou depois do limiar: sincroniza só quem está configurado. */
    void triggerPullSync() {
        if (pullSyncing || !pinGatePassed || overlayOpen || sheetOpen) {
            hidePullIndicator();
            return;
        }
        if (!openFinance().hasConfiguredProfile()) {
            pullLabel.setText(PluggyImport.pullLabel(1f, 1f, false, false));
            pullIndicator.setVisibility(View.VISIBLE);
            pullIndicator.setAlpha(1f);
            pullIndicator.animate().translationY(dp(6)).setDuration(180)
                    .start();
            handler.postDelayed(new Runnable() {
                public void run() { hidePullIndicator(); }
            }, 1600);
            return;
        }
        pullSyncing = true;
        pullIndicator.performHapticFeedback(
                HapticFeedbackConstants.VIRTUAL_KEY);
        pullLabel.setText(PluggyImport.pullLabel(1f, 1f, true, true));
        pullIndicator.setVisibility(View.VISIBLE);
        pullIndicator.setAlpha(1f);
        pullIndicator.animate().translationY(dp(6)).setDuration(180).start();
        pullMascot.react(MascotView.THINKING, 4000);
        reactMascots(MascotView.THINKING, 2500);
        openFinance().syncConfiguredProfiles(new OpenFinance.SyncDone() {
            public void onDone(boolean ok, int newCount, int updatedCount) {
                pullSyncing = false;
                pullLabel.setText(PluggyImport.syncDoneLabel(
                        newCount, updatedCount, ok, true));
                pullMascot.react(ok ? MascotView.CELEBRATE
                        : MascotView.SURPRISED, 1600);
                reactAction(ok ? ReactionKind.SYNC_OK : ReactionKind.SYNC_ERRO);
                pullIndicator.performHapticFeedback(
                        HapticFeedbackConstants.VIRTUAL_KEY);
                handler.postDelayed(new Runnable() {
                    public void run() { hidePullIndicator(); }
                }, 1400);
            }
        });
    }

    /**
     * Pull-to-refresh próprio da home, na identidade bolso.: puxar do
     * topo com resistência, soltar depois do limiar sincroniza. Rolagem
     * normal não é tocada; toque em botão continua clique.
     */
    class PullScrollView extends ScrollView {
        private float downY;
        private float downX;
        private boolean pulling;
        private final int touchSlop;

        PullScrollView(Context context) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        private boolean canPull() {
            return getScrollY() <= 0 && pinGatePassed
                    && !overlayOpen && !sheetOpen;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (pullSyncing) return super.onInterceptTouchEvent(ev);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = ev.getY();
                    downX = ev.getX();
                    pulling = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (canPull()) {
                        float dy = ev.getY() - downY;
                        float dx = Math.abs(ev.getX() - downX);
                        if (dy > touchSlop && dy > dx) {
                            pulling = true;
                            return true;
                        }
                    }
                    break;
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (pulling) {
                float threshold = dp(48);
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE: {
                        float dy = Math.max(0f, ev.getY() - downY);
                        float pull = Math.min(dp(110), dy * 0.7f);
                        setPullState(pull, threshold);
                        View child = getChildAt(0);
                        if (child != null) child.setTranslationY(pull);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float dy = Math.max(0f, ev.getY() - downY);
                        float pull = Math.min(dp(110), dy * 0.7f);
                        pulling = false;
                        View child = getChildAt(0);
                        if (child != null) {
                            child.animate().translationY(0f).setDuration(260)
                                    .setInterpolator(
                                            new DecelerateInterpolator())
                                    .start();
                        }
                        if (ev.getActionMasked() == MotionEvent.ACTION_UP
                                && pull >= threshold) {
                            triggerPullSync();
                        } else {
                            hidePullIndicator();
                        }
                        return true;
                    }
                }
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    // ---------- componentes (linguagem v8: plano, tonal, tipográfico) ----------
    void header(LinearLayout c, String title, String sub) {
        header(c, title, sub, 0, null);
    }

    void header(LinearLayout c, String title, String sub, int actionIcon, View.OnClickListener action) {
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = col();
        titles.addView(tvW(title, 27, INK, 800));
        if (sub != null) {
            addSpace(titles, 4);
            TextView st = tvW(sub, 13.5f, MUTED, 500);
            st.setLineSpacing(dp(2), 1f);
            titles.addView(st);
        }
        top.addView(titles, weightLp());
        if (actionIcon != 0 && action != null) {
            FrameLayout btn = iconBadge(actionIcon, MINT_SOFT, PRIMARY, 44, 22);
            pressEffect(btn);
            btn.setOnClickListener(action);
            top.addView(btn);
        }
        c.addView(top);
        addSpace(c, 24);
    }

    TextView sectionHeading(String text) {
        return tvW(text, 18, INK, 800);
    }

    /** Link de texto com chevron — ação secundária, sem virar botão. */
    LinearLayout textLink(String text, View.OnClickListener action) {
        LinearLayout r = row();
        r.setPadding(0, dp(10), 0, dp(10));
        TextView t = tvW(text, 14.5f, PRIMARY, 700);
        r.addView(t, weightLp());
        r.addView(icon(R.drawable.ic_chevron_right, 19, PRIMARY));
        pressEffect(r);
        r.setOnClickListener(action);
        return r;
    }

    /** style: 0 petróleo, 1 lima, 3 destrutivo preenchido, 2 = só texto. */
    Button bigButton(String text, int style) {
        Button b = new Button(this);
        flatButton(b);
        b.setText(text);
        b.setAllCaps(false);
        b.setTypeface(fontSemi);
        b.setMaxLines(1);
        if (style == 2) {
            b.setTextSize(15);
            b.setTextColor(MUTED);
            b.setBackground(null);
            b.setMinHeight(dp(48));
            b.setPadding(dp(16), dp(10), dp(16), dp(10));
        } else {
            b.setTextSize(15.5f);
            b.setMinHeight(dp(54));
            b.setPadding(dp(18), dp(12), dp(18), dp(12));
            if (style == 0) {
                b.setTextColor(Color.WHITE);
                b.setBackground(rounded(PRIMARY, 16));
            } else if (style == 1) {
                b.setTextColor(ON_ACCENT);
                b.setBackground(rounded(ACCENT, 16));
            } else {
                b.setTextColor(Color.WHITE);
                b.setBackground(rounded(RED, 16));
            }
        }
        pressEffect(b);
        return b;
    }

    /** Chip/tile tonal sem borda; selecionado = petróleo preenchido. */
    void styleChip(Button b, boolean selected, int iconRes) {
        b.setTypeface(selected ? fontSemi : fontMedium);
        b.setTextColor(selected ? Color.WHITE : INK);
        b.setBackground(selected ? rounded(PRIMARY, 14) : rounded(TONAL, 14));
        if (iconRes != 0) {
            b.setCompoundDrawableTintList(ColorStateList.valueOf(selected ? ACCENT : PRIMARY));
        }
    }

    Button chip(String text, boolean selected, int iconRes) {
        Button b = new Button(this);
        flatButton(b);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinHeight(dp(46));
        b.setSingleLine(true);
        if (iconRes != 0) {
            android.graphics.drawable.Drawable d = getResources().getDrawable(iconRes);
            d = d.mutate();
            d.setBounds(0, 0, dp(19), dp(19));
            b.setCompoundDrawables(d, null, null, null);
            b.setCompoundDrawablePadding(dp(8));
        }
        styleChip(b, selected, iconRes);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        pressEffect(b);
        return b;
    }

    /** Input como superfície tonal sem outline; foco muda o fundo. */
    EditText input(String hint, boolean numeric) {
        final EditText e = new EditText(this);
        styleEditText(e);
        e.setHint(hint);
        e.setTextSize(16);
        e.setTypeface(fontMedium);
        e.setMinHeight(dp(56));
        e.setTextColor(INK);
        e.setHintTextColor(MUTED);
        e.setBackground(rounded(TONAL, 14));
        e.setPadding(dp(16), dp(15), dp(16), dp(15));
        if (numeric) e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean hasFocus) {
                e.setBackground(rounded(hasFocus ? MINT_SOFT : TONAL, 14));
            }
        });
        return e;
    }

    /** Agrupamento plano: fundo branco único, sem borda e sem sombra. */
    LinearLayout flatGroup() {
        LinearLayout c = col();
        c.setBackground(rounded(CARD, 20));
        c.setPadding(dp(16), dp(4), dp(16), dp(4));
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        c.setLayoutParams(p);
        return c;
    }

    LinearLayout card() {
        return flatGroup();
    }

    View divider() {
        View div = new View(this);
        div.setBackgroundColor(HAIRLINE);
        div.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2)));
        return div;
    }

    // ---------- foto de perfil (v18) ----------
    static final int REQ_PROFILE_PHOTO = 4711;
    String pendingPhotoProfileId = null;
    Map<String, Bitmap> avatarCache = new HashMap<String, Bitmap>();

    File avatarFile(Profile pr) {
        if (pr == null || pr.photo == null || pr.photo.isEmpty()) return null;
        return new File(new File(getFilesDir(), "avatars"), pr.photo);
    }

    /** Bitmap circular da foto do perfil (cache), ou null sem foto. */
    Bitmap avatarBitmap(Profile pr) {
        File f = avatarFile(pr);
        if (f == null || !f.exists()) return null;
        String key = pr.id + "|" + pr.photo + "|" + f.lastModified();
        Bitmap cached = avatarCache.get(key);
        if (cached != null) return cached;
        try {
            Bitmap src = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (src == null) return null;
            Bitmap circle = circularBitmap(src, 256);
            avatarCache.clear();
            avatarCache.put(key, circle);
            return circle;
        } catch (Exception e) {
            return null;
        }
    }

    Bitmap circularBitmap(Bitmap src, int size) {
        int side = Math.min(src.getWidth(), src.getHeight());
        int x = (src.getWidth() - side) / 2;
        int y = (src.getHeight() - side) / 2;
        Bitmap square = Bitmap.createBitmap(src, x, y, side, side);
        Bitmap scaled = Bitmap.createScaledBitmap(square, size, size, true);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(scaled, 0, 0, paint);
        return out;
    }

    /** Preenche o contêiner do avatar: foto circular ou inicial colorida. */
    void fillAvatar(FrameLayout host, Profile pr, int sizeDp) {
        host.removeAllViews();
        Bitmap photo = avatarBitmap(pr);
        if (photo != null) {
            ImageView img = new ImageView(this);
            img.setImageBitmap(photo);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setContentDescription("Foto de " + pr.name);
            host.addView(img, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }
        String initial = pr.name.trim().isEmpty() ? "?"
                : pr.name.trim().substring(0, 1).toUpperCase(new Locale("pt", "BR"));
        int bg = PROFILE_COLORS[pr.colorIdx % PROFILE_COLORS.length];
        TextView a = tvW(initial, sizeDp * 0.42f,
                pr.colorIdx % PROFILE_COLORS.length == 1 ? ON_ACCENT : Color.WHITE, 800);
        a.setGravity(Gravity.CENTER);
        a.setBackground(rounded(bg, 999));
        host.addView(a, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    FrameLayout avatarView(Profile pr, int sizeDp) {
        FrameLayout host = new FrameLayout(this);
        host.setLayoutParams(lp(dp(sizeDp), dp(sizeDp)));
        fillAvatar(host, pr, sizeDp);
        return host;
    }

    /** Abre o seletor do sistema (sem permissão ampla de mídia). */
    void pickProfilePhoto(Profile pr) {
        pendingPhotoProfileId = pr.id;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_PROFILE_PHOTO);
        } catch (Exception e) {
            pendingPhotoProfileId = null;
            snack("Não achei um seletor de imagens no aparelho");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PROFILE_PHOTO) return;
        String profileId = pendingPhotoProfileId;
        pendingPhotoProfileId = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            snack("Nenhuma foto escolhida");
            return;
        }
        Profile pr = profileById(profileId);
        if (pr == null) return;
        if (saveProfilePhoto(pr, data.getData())) {
            save();
            onDataChanged();
            snack("Foto de " + pr.name + " atualizada");
        } else {
            snack("Não consegui usar essa imagem. Tenta outra foto");
        }
    }

    /** Copia a imagem escolhida para o armazenamento interno, redimensionada
     *  (quadrada 256px, JPEG) e com a orientação do EXIF aplicada. */
    boolean saveProfilePhoto(Profile pr, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in1 = getContentResolver().openInputStream(uri);
            if (in1 == null) return false;
            BitmapFactory.decodeStream(in1, null, bounds);
            in1.close();
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= 512
                    && bounds.outHeight / (sample * 2) >= 512) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            InputStream in2 = getContentResolver().openInputStream(uri);
            if (in2 == null) return false;
            Bitmap bmp = BitmapFactory.decodeStream(in2, null, opts);
            in2.close();
            if (bmp == null) return false;
            // orientação (foto deitada da câmera)
            try {
                InputStream in3 = getContentResolver().openInputStream(uri);
                if (in3 != null) {
                    ExifInterface exif = new ExifInterface(in3);
                    int ori = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL);
                    in3.close();
                    int degrees = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90
                            : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                            : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
                    if (degrees != 0) {
                        Matrix m = new Matrix();
                        m.postRotate(degrees);
                        bmp = Bitmap.createBitmap(bmp, 0, 0,
                                bmp.getWidth(), bmp.getHeight(), m, true);
                    }
                }
            } catch (Exception ignored) {
            }
            int side = Math.min(bmp.getWidth(), bmp.getHeight());
            Bitmap square = Bitmap.createBitmap(bmp,
                    (bmp.getWidth() - side) / 2, (bmp.getHeight() - side) / 2,
                    side, side);
            Bitmap scaled = Bitmap.createScaledBitmap(square, 256, 256, true);
            File dir = new File(getFilesDir(), "avatars");
            if (!dir.exists()) dir.mkdirs();
            String fileName = "avatar_" + pr.id + ".jpg";
            File out = new File(dir, fileName);
            FileOutputStream fos = new FileOutputStream(out);
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos);
            fos.close();
            pr.photo = fileName;
            avatarCache.clear();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    void removeProfilePhoto(Profile pr) {
        File f = avatarFile(pr);
        if (f != null && f.exists()) f.delete();
        pr.photo = "";
        avatarCache.clear();
        save();
        onDataChanged();
        snack("Foto removida. Voltou a inicial colorida");
    }

    /** Foto em base64 pequeno para o backup JSON ("" sem foto). */
    String profilePhotoBase64(Profile pr) {
        File f = avatarFile(pr);
        if (f == null || !f.exists()) return "";
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    /** Restaura a foto do backup (base64) para o armazenamento interno. */
    void restoreProfilePhoto(Profile pr, String base64) {
        pr.photo = "";
        if (base64 == null || base64.isEmpty()) return;
        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            if (BitmapFactory.decodeByteArray(bytes, 0, bytes.length) == null) return;
            File dir = new File(getFilesDir(), "avatars");
            if (!dir.exists()) dir.mkdirs();
            String fileName = "avatar_" + pr.id + ".jpg";
            FileOutputStream fos = new FileOutputStream(new File(dir, fileName));
            fos.write(bytes);
            fos.close();
            pr.photo = fileName;
            avatarCache.clear();
        } catch (Exception ignored) {
            pr.photo = "";
        }
    }

    FrameLayout avatarForTx(Tx t, int sizeDp) {
        Profile pr = profileById(t.profileId);
        if (pr == null) {
            pr = new Profile();
            pr.id = t.profileId;
            pr.name = t.profileName;
            pr.colorIdx = 0;
        }
        return avatarView(pr, sizeDp);
    }

    void setActiveProfile(Profile pr) {
        activeProfileId = pr.id;
        save();
        dirty.add(TabKind.HOME);
        dirty.add(TabKind.PROFILE);
        refreshVisible();
        snack("Agora você está como " + pr.name);
    }

    void openProfileSelector() {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(tvW("Quem está usando?", 20, INK, 800));
                addSpace(sheet, 6);
                TextView d = tvW("Os lançamentos novos ficam no nome do perfil ativo. O saldo é da casa, em conjunto.", 14, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 16);
                for (final Profile pr : profiles) {
                    LinearLayout r = row();
                    r.setPadding(dp(6), dp(10), dp(6), dp(10));
                    r.addView(avatarView(pr, 46));
                    LinearLayout mid = col();
                    mid.setPadding(dp(12), 0, dp(8), 0);
                    mid.addView(tvW(pr.name, 16, INK, 700));
                    addSpace(mid, 2);
                    mid.addView(tvW(pr.id.equals(activeProfileId) ? "Perfil ativo" : "Toque para usar", 12.5f, MUTED, 500));
                    r.addView(mid, weightLp());
                    if (pr.id.equals(activeProfileId)) r.addView(icon(R.drawable.ic_check, 22, PRIMARY));
                    pressEffect(r);
                    r.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            closeSheet(new Runnable() {
                                public void run() { setActiveProfile(pr); }
                            });
                        }
                    });
                    sheet.addView(r);
                }
                addSpace(sheet, 10);
                sheet.addView(textLink("Gerenciar perfis", new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() { selectTab(TabKind.PROFILE); }
                        });
                    }
                }));
            }
        });
    }

    View txRow(final Tx t, boolean clickable) {
        LinearLayout r = row();
        r.setLayoutParams(rowLp());
        r.setPadding(0, dp(13), 0, dp(13));
        r.addView(iconBadge(iconFor(t.catKind), MINT_SOFT, PRIMARY, 44, 21));
        LinearLayout mid = col();
        mid.setPadding(dp(13), 0, dp(10), 0);
        TextView d = wrapLabel(tvW(t.desc, 15.5f, INK, 600));
        mid.addView(d);
        addSpace(mid, 3);
        LinearLayout subRow = row();
        subRow.addView(avatarForTx(t, 17));
        TextView sub = wrapLabel(tvW(authorName(t) + " • " + t.cat + " • " + shortDate(t.ts), 12.5f, MUTED, 500));
        sub.setPadding(dp(6), 0, 0, 0);
        subRow.addView(sub, weightLp());
        mid.addView(subRow);
        // Sugestão discreta de categoria (confiança média): aplicar ou
        // dispensar sem sair do extrato; dispensar não martela de novo.
        if (clickable && hasSuggestion(t)) {
            addSpace(mid, 6);
            LinearLayout sug = row();
            sug.setBackground(rounded(MINT_SOFT, 12));
            sug.setPadding(dp(10), dp(7), dp(10), dp(7));
            TextView sugText = wrapLabel(tvW(suggestionLabel(t), 12.5f, PRIMARY, 700));
            sug.addView(sugText, weightLp());
            TextView apply = tvW("Aplicar", 12.5f, PRIMARY, 800);
            apply.setPadding(dp(8), dp(2), dp(4), dp(2));
            pressEffect(apply);
            apply.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { applySuggestion(t); }
            });
            sug.addView(apply);
            TextView dismiss = tvW("Agora não", 12.5f, MUTED, 600);
            dismiss.setPadding(dp(8), dp(2), dp(2), dp(2));
            pressEffect(dismiss);
            dismiss.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { dismissSuggestion(t); }
            });
            sug.addView(dismiss);
            mid.addView(sug);
        }
        if (TagKind.has(t.tagMask, TagKind.CONCILIADO_BANCO)) {
            addSpace(mid, 3);
            mid.addView(wrapLabel(tvW(
                    "Conciliado com o banco · fora do total",
                    12.5f, MUTED, 600)));
        }
        if (clickable && TagKind.has(t.tagMask,
                TagKind.CONFIRMAR_CONCILIACAO)) {
            addSpace(mid, 6);
            LinearLayout sug = row();
            sug.setBackground(rounded(MINT_SOFT, 12));
            sug.setPadding(dp(10), dp(7), dp(10), dp(7));
            TextView sugText = wrapLabel(tvW(
                    "Parece a mesma venda que caiu no banco. Vincular?",
                    12.5f, PRIMARY, 700));
            sug.addView(sugText, weightLp());
            TextView apply = tvW("Vincular", 12.5f, PRIMARY, 800);
            apply.setPadding(dp(8), dp(2), dp(4), dp(2));
            pressEffect(apply);
            apply.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { confirmReconciliation(t); }
            });
            sug.addView(apply);
            TextView dismiss = tvW("Não é isso", 12.5f, MUTED, 600);
            dismiss.setPadding(dp(8), dp(2), dp(2), dp(2));
            pressEffect(dismiss);
            dismiss.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { rejectReconciliation(t); }
            });
            sug.addView(dismiss);
            mid.addView(sug);
        }
        r.addView(mid, weightLp());
        TextView val = fitMoney(num(tvW(signedMoney(t.cents, t.income), 15.5f,
                signedColor(t.cents, t.income), 700)), 15.5f);
        val.setGravity(Gravity.END);
        r.addView(val, lp(dp(118), ViewGroup.LayoutParams.WRAP_CONTENT));
        if (clickable) {
            pressEffect(r);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openTxDetail(t, v); }
            });
        }
        return r;
    }

    View emptyState(int iconRes, String title, String sub) {
        LinearLayout c = col();
        c.setBackground(rounded(MINT_SOFT, 20));
        c.setPadding(dp(22), dp(24), dp(22), dp(24));
        // v16: quem recebe nos estados vazios é o Bibo, sonolento de leve
        MascotView bibo = mascot(76, MascotView.SLEEPY);
        LinearLayout.LayoutParams bp = lp(dp(76), dp(76));
        bp.gravity = Gravity.START;
        c.addView(bibo, bp);
        addSpace(c, 10);
        c.addView(tvW(title, 16.5f, INK, 700));
        addSpace(c, 5);
        TextView s = tvW(sub, 13.5f, MUTED, 500);
        s.setLineSpacing(dp(3), 1f);
        c.addView(s);
        return c;
    }

    // ---------- snackbar próprio ----------
    void snack(String msg) { snack(msg, null, null); }

    void snack(String msg, String actionLabel, final Runnable action) {
        snackHost.removeAllViews();
        if (snackHide != null) handler.removeCallbacks(snackHide);
        LinearLayout bar = row();
        bar.setBackground(rounded(PRIMARY, 16));
        bar.setElevation(0f); // plano, como o resto do app
        bar.setPadding(dp(14), dp(12), dp(14), dp(12));
        bar.addView(iconBadge(R.drawable.ic_check, ACCENT, ON_ACCENT, 28, 16));
        TextView t = tvW(msg, 14, Color.WHITE, 600);
        t.setPadding(dp(10), 0, dp(6), 0);
        bar.addView(t, weightLp());
        if (actionLabel != null) {
            TextView a = tvW(actionLabel, 14, ACCENT, 700);
            a.setPadding(dp(8), dp(4), dp(4), dp(4));
            a.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    hideSnack();
                    if (action != null) action.run();
                }
            });
            bar.addView(a);
        }
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.BOTTOM;
        p.setMargins(dp(16), 0, dp(16), dp(92));
        snackHost.addView(bar, p);
        bar.setTranslationY(dp(24));
        bar.setAlpha(0f);
        bar.animate().translationY(0f).alpha(1f).setDuration(280)
                .setInterpolator(new DecelerateInterpolator()).start();
        snackHide = new Runnable() { public void run() { hideSnack(); } };
        handler.postDelayed(snackHide, 3200);
    }

    void hideSnack() {
        if (snackHost.getChildCount() == 0) return;
        final View bar = snackHost.getChildAt(0);
        bar.animate().translationY(dp(24)).alpha(0f).setDuration(220)
                .withEndAction(new Runnable() {
                    public void run() { snackHost.removeView(bar); }
                }).start();
    }

    // ---------- bottom sheet customizado ----------
    interface SheetBuilder { void build(LinearLayout sheet); }

    void openSheet(SheetBuilder builder) {
        hideKeyboard();
        sheetHost.removeAllViews();
        sheetHost.setVisibility(View.VISIBLE);
        sheetOpen = true;
        updateBubbleVisibility();

        View scrim = new View(this);
        scrim.setBackgroundColor(Color.argb(110, 10, 26, 24));
        scrim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeSheet(null); }
        });
        sheetHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(220).start();

        LinearLayout sheet = col();
        sheet.setBackground(roundedTop(BG, 28));
        sheet.setPadding(dp(22), dp(12), dp(22), dp(26));
        // alça
        View handle = new View(this);
        handle.setBackground(rounded(LINE, 999));
        LinearLayout.LayoutParams hp = lp(dp(44), dp(5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.setMargins(0, 0, 0, dp(18));
        sheet.addView(handle, hp);
        builder.build(sheet);

        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.BOTTOM;
        sheetHost.addView(sheet, p);
        sheet.setTranslationY(dp(320));
        sheet.animate().translationY(0f).setDuration(340)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    void closeSheet(final Runnable after) {
        if (!sheetOpen) { if (after != null) after.run(); return; }
        sheetOpen = false;
        updateBubbleVisibility();
        hideKeyboard();
        if (sheetHost.getChildCount() >= 2) {
            View scrim = sheetHost.getChildAt(0);
            View sheet = sheetHost.getChildAt(1);
            scrim.animate().alpha(0f).setDuration(200).start();
            sheet.animate().translationY(dp(360)).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        public void run() {
                            sheetHost.removeAllViews();
                            sheetHost.setVisibility(View.GONE);
                            if (after != null) after.run();
                        }
                    }).start();
        } else {
            sheetHost.removeAllViews();
            sheetHost.setVisibility(View.GONE);
            if (after != null) after.run();
        }
    }

    /** Confirmação da marca: ícone em badge, título, descrição e botões em pílula. */
    void confirmSheet(final int iconRes, final String title, final String desc,
                      final String confirmLabel, final boolean destructive,
                      final Runnable onConfirm) {
        confirmSheet(iconRes, title, desc, confirmLabel, destructive,
                onConfirm, null);
    }

    void confirmSheet(final int iconRes, final String title, final String desc,
                      final String confirmLabel, final boolean destructive,
                      final Runnable onConfirm, final Runnable onCancel) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(iconBadge(iconRes,
                        destructive ? RED_SOFT : MINT_SOFT,
                        destructive ? RED : PRIMARY, 56, 27));
                addSpace(sheet, 14);
                sheet.addView(tvW(title, 20, INK, 800));
                addSpace(sheet, 6);
                TextView d = tvW(desc, 14.5f, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 22);
                Button confirm = bigButton(confirmLabel, destructive ? 3 : 0);
                confirm.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() { onConfirm.run(); }
                        });
                    }
                });
                sheet.addView(confirm, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 4);
                Button cancel = bigButton("Cancelar", 2);
                cancel.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { closeSheet(onCancel); }
                });
                sheet.addView(cancel, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        });
    }

    boolean hasSuggestion(Tx t) {
        if (t.suggestedCat == null || t.suggestedCat.isEmpty()
                || t.suggestionDismissed) return false;
        // Rendimento do cofrinho fica fora das entradas, igual ao
        // banco, sem sugestão empurrando para contar. Recategorizar
        // manualmente continua possível e a escolha vence.
        return countable(t)
                && (t.catKind == CategoryKind.OUTROS
                        || (t.tags != null
                                && TagKind.has(t.tagMask, TagKind.CONFIRMAR_DIVIDA)));
    }

    /** Texto curto da confirmação, sem modal e sem ruído na home. */
    String suggestionLabel(Tx t) {
        boolean confirmDebt = t.tags != null
                && TagKind.has(t.tagMask, TagKind.CONFIRMAR_DIVIDA);
        if (confirmDebt && t.suggestedCatKind == CategoryKind.DIVIDAS) {
            return "Parece pagamento de fatura externa. Contar como dívida?";
        }
        if (confirmDebt
                && t.suggestedCatKind == CategoryKind.MOVIMENTACAO_INTERNA) {
            return "É transferência para sua conta?";
        }
        return "Parece " + t.suggestedCat + ". Aplicar?";
    }

    /** Tags acompanham a categoria escolhida pela pessoa. */
    void syncCatTags(Tx t) {
        String tags = t.tags == null || t.tags.isEmpty()
                ? "open-finance" : t.tags;
        tags = PluggyImport.stripTag(tags, "confirmar-divida");
        tags = PluggyImport.stripTag(tags, "confirmar-rendimento");
        tags = PluggyImport.stripTag(tags, "rendimento-cofrinho");
        tags = PluggyImport.stripTag(tags, "cofrinho-fora-entradas");
        tags = PluggyImport.stripTag(tags, "instituicao-financeira");
        if (t.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
            tags = PluggyImport.stripTag(tags, "divida-externa");
            if (!tags.contains("movimentacao-interna")) {
                tags += ",movimentacao-interna";
            }
        } else if (t.catKind == CategoryKind.DIVIDAS) {
            tags = PluggyImport.stripTag(tags, "movimentacao-interna");
            tags = PluggyImport.stripTag(tags, "pagamento-fatura");
            if (!tags.contains("divida-externa")) {
                tags += ",divida-externa";
            }
        } else {
            tags = PluggyImport.stripTag(tags, "movimentacao-interna");
            tags = PluggyImport.stripTag(tags, "divida-externa");
            tags = PluggyImport.stripTag(tags, "resgate-cofrinho");
            tags = PluggyImport.stripTag(tags, "aplicacao-cofrinho");
            tags = PluggyImport.stripTag(tags, "conta-propria");
            if (t.catKind == CategoryKind.RENDIMENTOS
                    && !tags.contains("rendimento")) {
                tags += ",rendimento";
            }
        }
        t.setTags(tags);
    }

    void applySuggestion(Tx t) {
        boolean confirmDebt = t.tags != null
                && TagKind.has(t.tagMask, TagKind.CONFIRMAR_DIVIDA);
        boolean confirmYield = t.tags != null
                && TagKind.has(t.tagMask, TagKind.CONFIRMAR_RENDIMENTO);
        t.setCat(t.suggestedCat);
        t.setSuggestedCat("");
        t.catSource = CatSource.MANUAL;
        t.suggestionDismissed = false;
        if (t.catKey == null || t.catKey.isEmpty()) {
            t.catKey = Categorizer.extractKey(t.desc);
        }
        syncCatTags(t);
        // Confirmar dívida externa ou conta própria ensina a
        // contraparte: na próxima sincronização ela já vem decidida.
        if (confirmDebt && !t.catKey.isEmpty()) {
            Categorizer.learn(features().catLearning, t.profileId, t.catKey,
                    Categorizer.labelOf(t.catKey), t.cat, t.income, true,
                    System.currentTimeMillis());
        }
        // Confirmar rendimento só ensina chave específica de
        // rendimento. Chave genérica ("cofrinho") não vira
        // associação: ela também é a chave do resgate, e resgate
        // não pode virar receita por aprendizado.
        if (confirmYield && !t.catKey.isEmpty()
                && (t.catKey.contains("rendimento")
                        || t.catKey.contains("rendeu")
                        || t.catKey.contains("juros")
                        || t.catKey.contains("remuneracao"))) {
            Categorizer.learn(features().catLearning, t.profileId, t.catKey,
                    Categorizer.labelOf(t.catKey), t.cat, t.income, true,
                    System.currentTimeMillis());
        }
        features().ensureCategoryExists(t.cat);
        features().save();
        save();
        onDataChanged();
        snack("Categoria aplicada: " + t.cat);
    }

    void dismissSuggestion(Tx t) {
        t.suggestionDismissed = true;
        save();
        onDataChanged();
    }

    /** Fora do aprendizado: movimentação interna, fatura, ajuste e caixinha. */
    boolean learnable(Tx t) {
        if (t.kind == TxKind.BOX || t.kind == TxKind.TRANSFER
                || t.kind == TxKind.FATURA) return false;
        if (t.catKind == CategoryKind.AJUSTE || t.catKind == CategoryKind.CARTAO_CREDITO) return false;
        // Interna marcada na mão pode ser desfeita recategorizando;
        // interna detectada pelo import não vira categoria de gasto.
        if (t.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
            return t.catSource == CatSource.MANUAL
                    || t.catSource == CatSource.LEARNED;
        }
        if (t.tags != null && (TagKind.has(t.tagMask, TagKind.PAGAMENTO_FATURA)
                || TagKind.has(t.tagMask, TagKind.AJUSTE_SALDO))) return false;
        if (TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA)) {
            return t.catSource == CatSource.MANUAL
                    || t.catSource == CatSource.LEARNED;
        }
        return true;
    }

    String catSourceLabel(Tx t) {
        if (t.catSource == CatSource.MANUAL) return "categoria sua";
        if (t.catSource == CatSource.LEARNED) {
            return "categoria aprendida com você";
        }
        if (t.catSource == CatSource.AUTO) {
            return "categoria automática";
        }
        if (t.catSource == CatSource.SUGGESTED) {
            return "categoria a confirmar";
        }
        return null;
    }

    /**
     * Detalhe do lançamento: categoria atual, trocar categoria com
     * aprendizado opcional (só este, próximas, próximas e anteriores;
     * aplicar sozinho ou só sugerir) e excluir, que continua claro.
     */
    void openTxDetail(final Tx t, final View rowView) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(iconBadge(iconFor(t.catKind), MINT_SOFT, PRIMARY, 52, 25));
                addSpace(sheet, 12);
                TextView title = wrapLabel(tvW(t.desc, 19, INK, 800));
                sheet.addView(title);
                addSpace(sheet, 4);
                StringBuilder sub = new StringBuilder();
                sub.append(t.income ? "+ " : "− ").append(money(t.cents));
                sub.append(" • ").append(dateStr(t.ts));
                sub.append(" • ").append(authorName(t));
                String accName = features().accountName(
                        t.accountId == null || t.accountId.isEmpty()
                                ? "principal" : t.accountId);
                if (accName != null && !accName.isEmpty()) {
                    sub.append(" • ").append(accName);
                }
                TextView subView = wrapLabel(tvW(sub.toString(), 13.5f, MUTED, 500));
                sheet.addView(subView);
                addSpace(sheet, 4);
                String origin = catSourceLabel(t);
                sheet.addView(tvW("Categoria: " + t.cat
                        + (origin == null ? "" : " (" + origin + ")"),
                        13.5f, MUTED, 600));

                if (hasSuggestion(t)) {
                    addSpace(sheet, 14);
                    LinearLayout sug = row();
                    sug.setBackground(rounded(MINT_SOFT, 14));
                    sug.setPadding(dp(12), dp(10), dp(12), dp(10));
                    TextView sugText = wrapLabel(tvW(
                            suggestionLabel(t), 14, PRIMARY, 700));
                    sug.addView(sugText, weightLp());
                    TextView apply = tvW("Aplicar", 14, PRIMARY, 800);
                    apply.setPadding(dp(10), dp(4), dp(4), dp(4));
                    pressEffect(apply);
                    apply.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            closeSheet(new Runnable() {
                                public void run() { applySuggestion(t); }
                            });
                        }
                    });
                    sug.addView(apply);
                    TextView dismiss = tvW("Agora não", 14, MUTED, 600);
                    dismiss.setPadding(dp(10), dp(4), dp(4), dp(4));
                    pressEffect(dismiss);
                    dismiss.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            closeSheet(new Runnable() {
                                public void run() { dismissSuggestion(t); }
                            });
                        }
                    });
                    sug.addView(dismiss);
                    sheet.addView(sug);
                }

                if (learnable(t)) {
                    final String key = t.catKey == null || t.catKey.isEmpty()
                            ? Categorizer.extractKey(t.desc) : t.catKey;
                    final String label = Categorizer.labelOf(key);
                    addSpace(sheet, 18);
                    sheet.addView(eyebrow("Trocar categoria", MUTED));
                    addSpace(sheet, 8);
                    final String[] selCat = {t.cat};
                    List<String> detailCats = features().allCategories();
                    if (!detailCats.contains("Movimentação interna")) {
                        detailCats.add("Movimentação interna");
                    }
                    sheet.addView(features().categoryChipRow(
                            detailCats, selCat, null));
                    addSpace(sheet, 6);
                    TextView internalHint = tvW("Movimentação interna é "
                            + "dinheiro entre suas contas: sai do fluxo "
                            + "do mês, continua no extrato e no saldo.",
                            12.5f, MUTED, 500);
                    internalHint.setLineSpacing(dp(2), 1f);
                    sheet.addView(internalHint);
                    final String[] scope = {"next"};
                    final String[] mode = {"auto"};
                    if (!key.isEmpty()) {
                        addSpace(sheet, 16);
                        sheet.addView(eyebrow("Aplicar a", MUTED));
                        addSpace(sheet, 8);
                        List<String[]> scopeOpts = new ArrayList<String[]>();
                        scopeOpts.add(new String[]{"only", "Só este"});
                        scopeOpts.add(new String[]{"next",
                                "Próximas de " + label});
                        scopeOpts.add(new String[]{"both",
                                "Próximas e anteriores"});
                        sheet.addView(features().chipRow(scopeOpts, scope, null));
                        addSpace(sheet, 14);
                        sheet.addView(eyebrow("Nas próximas vezes", MUTED));
                        addSpace(sheet, 8);
                        List<String[]> modeOpts = new ArrayList<String[]>();
                        modeOpts.add(new String[]{"auto", "Aplicar sozinho"});
                        modeOpts.add(new String[]{"suggest", "Só sugerir"});
                        sheet.addView(features().chipRow(modeOpts, mode, null));
                    }
                    addSpace(sheet, 20);
                    Button saveBtn = bigButton("Salvar categoria", 0);
                    saveBtn.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            final String newCat = selCat[0];
                            final RecategorizeScope chosenScope = key.isEmpty()
                                    ? RecategorizeScope.ONLY
                                    : RecategorizeScope.fromKey(scope[0]);
                            final boolean auto = "auto".equals(mode[0]);
                            closeSheet(new Runnable() {
                                public void run() {
                                    recategorize(t, newCat, chosenScope, auto);
                                }
                            });
                        }
                    });
                    sheet.addView(saveBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                    addSpace(sheet, 4);
                } else {
                    addSpace(sheet, 14);
                    TextView note = tvW("Este lançamento fica fora do fluxo "
                            + "do mês, então não ganha categoria de gasto "
                            + "nem entra no aprendizado.", 13.5f, MUTED, 500);
                    note.setLineSpacing(dp(3), 1f);
                    sheet.addView(note);
                    addSpace(sheet, 16);
                }
                Button delete = bigButton("Excluir lançamento", 3);
                delete.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() { confirmDeleteTx(t, rowView); }
                        });
                    }
                });
                sheet.addView(delete, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 4);
                Button cancel = bigButton("Fechar", 2);
                cancel.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { closeSheet(null); }
                });
                sheet.addView(cancel, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        });
    }

    /**
     * Recategoriza na mão e, se a pessoa mandar, aprende a associação
     * destinatário -> categoria neste perfil. "both" também reclassifica
     * os anteriores com a mesma chave, sem tocar em correção manual de
     * outro lançamento, valor, data ou conta.
     */
    void recategorize(Tx t, String newCat, RecategorizeScope scope,
                      boolean auto) {
        String key = t.catKey == null || t.catKey.isEmpty()
                ? Categorizer.extractKey(t.desc) : t.catKey;
        t.setCat(newCat);
        t.catSource = CatSource.MANUAL;
        t.setSuggestedCat("");
        t.suggestionDismissed = false;
        t.catKey = key;
        if (CategoryKind.fromKey(newCat) == CategoryKind.MOVIMENTACAO_INTERNA) auto = true;
        syncCatTags(t);
        features().ensureCategoryExists(newCat);
        int changed = 0;
        String label = Categorizer.labelOf(key);
        if (scope != RecategorizeScope.ONLY && !key.isEmpty() && learnable(t)) {
            Categorizer.Association assoc = Categorizer.learn(
                    features().catLearning, t.profileId, key, label, newCat,
                    t.income, auto, System.currentTimeMillis());
            if (scope == RecategorizeScope.BOTH) {
                changed = applyAssociationToExisting(assoc, false);
            }
        }
        features().save();
        save();
        onDataChanged();
        if (scope == RecategorizeScope.ONLY || key.isEmpty()) {
            snack("Categoria salva: " + newCat);
        } else if (scope == RecategorizeScope.BOTH) {
            snack("Aprendi: " + label + " é " + newCat
                    + (changed > 0
                            ? " • " + changed + " anteriores atualizados" : ""));
        } else {
            snack("Aprendi: " + label + " é " + newCat
                    + (auto ? " • aplico sozinho" : " • só sugiro"));
        }
    }

    /**
     * Aplica uma associação aos lançamentos existentes do mesmo perfil,
     * direção e chave. Correção manual de outro lançamento é respeitada.
     * Retorna quantos mudaram.
     */
    int applyAssociationToExisting(Categorizer.Association assoc,
                                   boolean includeAll) {
        int changed = 0;
        for (Tx t : txs) {
            if (!assoc.profileId.equals(t.profileId)) continue;
            if (t.income != assoc.income) continue;
            if (!learnable(t)) continue;
            if (t.catSource == CatSource.MANUAL) continue;
            String key = t.catKey == null || t.catKey.isEmpty()
                    ? Categorizer.extractKey(t.desc) : t.catKey;
            if (!assoc.key.equals(key)) continue;
            if (assoc.auto || assoc.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
                if (!assoc.cat.equals(t.cat)
                        || t.catSource != CatSource.LEARNED) {
                    t.setCat(assoc.cat);
                    t.catSource = CatSource.LEARNED;
                    t.setSuggestedCat("");
                    t.catKey = key;
                    syncCatTags(t);
                    changed++;
                }
            } else if (t.catKind == CategoryKind.OUTROS
                    && !assoc.cat.equals(t.suggestedCat)) {
                t.setSuggestedCat(assoc.cat);
                t.catSource = CatSource.SUGGESTED;
                t.suggestionDismissed = false;
                t.catKey = key;
                changed++;
            }
        }
        return changed;
    }

    void confirmDeleteTx(final Tx t, final View rowView) {
        confirmSheet(R.drawable.ic_trash, "Excluir lançamento?",
                t.desc + "\n" + (t.income ? "+ " : "− ") + money(t.cents)
                        + " • " + t.cat + " • " + dateStr(t.ts),
                "Excluir", true, new Runnable() {
                    public void run() {
                        // anima a linha saindo; depois atualiza só as listas/valores
                        rowView.animate().alpha(0f).translationX(dp(-40)).setDuration(240)
                                .withEndAction(new Runnable() {
                                    public void run() {
                                        txs.remove(t);
                                        if (t.kind == TxKind.OPENFINANCE) {
                                            OpenFinance.addTombstone(prefs, t.refId);
                                        }
                                        if (t.kind == TxKind.FIXED) {
                                            for (FixedCost fc : fixedCosts) {
                                                java.util.Iterator<Map.Entry<Integer, Long>> it =
                                                        fc.paidTxByMonth.entrySet().iterator();
                                                while (it.hasNext()) {
                                                    if (it.next().getValue().longValue() == t.id) it.remove();
                                                }
                                            }
                                        }
                                        save();
                                        onDataChanged();
                                        snack("Lançamento excluído", "Desfazer", new Runnable() {
                                            public void run() {
                                                txs.add(t);
                                                if (t.kind == TxKind.OPENFINANCE) {
                                                    OpenFinance.removeTombstone(prefs, t.refId);
                                                }
                                                if (t.kind == TxKind.FIXED && t.refId.contains(":")) {
                                                    String fid = t.refId.substring(0, t.refId.indexOf(':'));
                                                    String mkey = t.refId.substring(t.refId.indexOf(':') + 1);
                                                    int mk = MonthKeys.parseKey(mkey);
                                                    for (FixedCost fc : fixedCosts) {
                                                        if (fc.id.equals(fid)) {
                                                            if (mk >= 0) fc.paidTxByMonth.put(mk, t.id);
                                                            else fc.paidUnknownByMonth.put(mkey, t.id);
                                                        }
                                                    }
                                                }
                                                sortTxs();
                                                save();
                                                onDataChanged();
                                            }
                                        });
                                    }
                                }).start();
                    }
                });
    }

    // ---------- Início ----------
    /** Atalho circular com ícone + label embaixo (estilo fintech, sem retângulo). */
    LinearLayout shortcut(int iconRes, String label, int bg, int tint,
                          View.OnClickListener action) {
        LinearLayout cell = col();
        cell.setGravity(Gravity.CENTER);
        FrameLayout circle = iconBadge(iconRes, bg, tint, 58, 26);
        LinearLayout.LayoutParams cp = lp(dp(58), dp(58));
        cp.gravity = Gravity.CENTER_HORIZONTAL;
        circle.setLayoutParams(cp);
        cell.addView(circle);
        addSpace(cell, 8);
        TextView t = tvW(label, 12.5f, INK, 600);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        cell.addView(t);
        pressEffect(cell);
        cell.setOnClickListener(action);
        return cell;
    }

    void buildHome(LinearLayout c) {
        // cabeçalho simples: logo + saudação, avatar discreto
        LinearLayout top = row();
        homeMascot = mascot(56, MascotView.NEUTRAL);
        if (pendingMascotExpr >= 0 && System.currentTimeMillis() < pendingMascotUntil) {
            homeMascot.react(pendingMascotExpr,
                    Math.max(600, pendingMascotUntil - System.currentTimeMillis()));
        }
        homeMascot.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { snack("Oi! Sou o Bibo, de olho no seu bolso."); }
        });
        top.addView(homeMascot);
        LinearLayout greet = col();
        greet.setPadding(dp(10), 0, 0, 0);
        greet.addView(wordmark(19, INK));
        addSpace(greet, 2);
        homeGreetName = tvW("Olá, " + activeProfile().name, 13, MUTED, 500);
        greet.addView(homeGreetName);
        top.addView(greet, weightLp());
        homeAvatar = avatarView(activeProfile(), 44);
        pressEffect(homeAvatar);
        homeAvatar.setContentDescription("Trocar de perfil");
        homeAvatar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openProfileSelector(); }
        });
        top.addView(homeAvatar);
        c.addView(top);
        addSpace(c, 30);

        // saldo: painel petróleo plano, sem borda e sem sombra pesada
        LinearLayout bal = col();
        bal.setBackground(gradientPrimary(26));
        bal.setPadding(dp(24), dp(24), dp(24), dp(24));
        LinearLayout balTop = row();
        balTop.addView(eyebrow("Saldo atual", Color.rgb(170, 205, 195)), weightLp());
        // ocultar/mostrar: pílula de vidro fosco sobre o petróleo
        LinearLayout eye = row();
        eye.setBackground(glass(999));
        eye.setPadding(dp(14), dp(9), dp(14), dp(9));
        eye.setMinimumHeight(dp(40));
        eye.setContentDescription(hideBalance ? "Mostrar saldo" : "Ocultar saldo");
        homeEyeIcon = icon(hideBalance ? R.drawable.ic_eye : R.drawable.ic_eye_off, 19,
                Color.WHITE);
        eye.addView(homeEyeIcon);
        homeEyeLabel = tvW(hideBalance ? "Mostrar" : "Ocultar", 12.5f,
                Color.WHITE, 600);
        homeEyeLabel.setPadding(dp(7), 0, 0, 0);
        eye.addView(homeEyeLabel);
        pressEffect(eye);
        eye.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hideBalance = !hideBalance;
                homeEyeIcon.setImageResource(hideBalance ? R.drawable.ic_eye : R.drawable.ic_eye_off);
                homeEyeLabel.setText(hideBalance ? "Mostrar" : "Ocultar");
                v.setContentDescription(hideBalance ? "Mostrar saldo" : "Ocultar saldo");
                homeBalValue.setText(hideBalance ? "R$ ••••••" : money(balance()));
                lastBalanceShown = balance();
                if (homeMascot != null) homeMascot.react(
                        hideBalance ? MascotView.SLEEPY : MascotView.SURPRISED, 1800);
            }
        });
        balTop.addView(eye);
        bal.addView(balTop);
        addSpace(bal, 10);
        homeBalValue = fitMoney(num(tvW(hideBalance ? "R$ ••••••" : money(0), 40, Color.WHITE, 800)), 40);
        bal.addView(homeBalValue, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!hideBalance) {
            animateMoney(homeBalValue, 0, balance());
            lastBalanceShown = balance();
        }
        addSpace(bal, 22);
        View hair = new View(this);
        hair.setBackgroundColor(Color.rgb(35, 96, 88));
        bal.addView(hair, lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2)));
        addSpace(bal, 16);
        LinearLayout month = row();
        LinearLayout inCol = col();
        inCol.addView(eyebrow("Entradas no mês", Color.rgb(170, 205, 195)));
        addSpace(inCol, 6);
        homeMonthIn = fitMoney(num(tvW(signedMoney(monthIn(), true), 15.5f,
                monthIn() == 0 ? Color.WHITE : ACCENT, 700)), 15.5f);
        inCol.addView(homeMonthIn);
        View dividerV = new View(this);
        dividerV.setBackgroundColor(Color.rgb(35, 96, 88));
        LinearLayout outCol = col();
        outCol.setPadding(dp(14), 0, 0, 0);
        outCol.addView(eyebrow("Gastos no mês", Color.rgb(170, 205, 195)));
        addSpace(outCol, 6);
        homeMonthOut = fitMoney(num(tvW(signedMoney(monthOut(), false), 15.5f,
                Color.WHITE, 700)), 15.5f);
        outCol.addView(homeMonthOut);
        month.addView(inCol, weightLp());
        month.addView(dividerV, lp(Math.max(1, dp(1) / 2), dp(40)));
        month.addView(outCol, weightLp());
        bal.addView(month);
        c.addView(bal);
        addSpace(c, 28);

        // atalhos circulares: Entrada, Gasto, Ajustar, Extrato
        LinearLayout actions = row();
        actions.addView(shortcut(R.drawable.ic_arrow_down, "Entrada", ACCENT, ON_ACCENT,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        pendingIncome = true;
                        selectedCat = "Salário/Freela";
                        openForm();
                    }
                }), weightLp());
        actions.addView(shortcut(R.drawable.ic_arrow_up, "Gasto", PRIMARY, ACCENT,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        pendingIncome = false;
                        selectedCat = "Mercado";
                        openForm();
                    }
                }), weightLp());
        actions.addView(shortcut(R.drawable.ic_sliders, "Ajustar", MINT_SOFT, PRIMARY,
                new View.OnClickListener() {
                    public void onClick(View v) { openAdjust(); }
                }), weightLp());
        actions.addView(shortcut(R.drawable.ic_receipt, "Fixos", TONAL, PRIMARY,
                new View.OnClickListener() {
                    public void onClick(View v) { openFixedCosts(); }
                }), weightLp());
        c.addView(actions);
        addSpace(c, 34);

        homeDynamic = col();
        c.addView(homeDynamic);
        fillHomeDynamic(false);
    }

    /** Atualiza valores + bloco dinâmico da home, sem tocar no resto da página. */
    void refreshHome() {
        dirty.remove(TabKind.HOME);
        if (homeBalValue == null) return;
        if (homeGreetName != null) homeGreetName.setText("Olá, " + activeProfile().name);
        if (homeAvatar != null) fillAvatar(homeAvatar, activeProfile(), 44);
        long bal = balance();
        if (hideBalance) {
            homeBalValue.setText("R$ ••••••");
        } else if (lastBalanceShown != bal) {
            long from = lastBalanceShown == Long.MIN_VALUE ? 0 : lastBalanceShown;
            animateMoney(homeBalValue, from, bal);
        } else {
            homeBalValue.setText(money(bal));
        }
        lastBalanceShown = bal;
        homeMonthIn.setText(signedMoney(monthIn(), true));
        homeMonthIn.setTextColor(monthIn() == 0 ? Color.WHITE : ACCENT);
        homeMonthOut.setText(signedMoney(monthOut(), false));
        fillHomeDynamic(true);
    }

    void fillHomeDynamic(boolean animateBar) {
        homeDynamic.removeAllViews();
        View featHome = features().homeSection();
        if (featHome != null) homeDynamic.addView(featHome);

        long goal = prefs.getLong("goal_cents", 0);
        if (goal > 0) {
            // meta como bloco tipográfico plano, barra fina
            long saved = monthIn() - monthOut();
            final int pct = (int) Math.max(0, Math.min(100, saved * 100 / goal));
            LinearLayout gHead = row();
            gHead.addView(sectionHeading("Meta do mês"), weightLp());
            gHead.addView(num(tvW(pct + "%", 15, PRIMARY, 800)));
            homeDynamic.addView(gHead);
            addSpace(homeDynamic, 6);
            homeDynamic.addView(num(tvW(money(Math.max(0, saved)) + " de " + money(goal),
                    13.5f, MUTED, 500)));
            addSpace(homeDynamic, 12);
            final LinearLayout barBg = row();
            barBg.setBackground(rounded(MINT_SOFT, 999));
            final View fill = new View(this);
            fill.setBackground(rounded(ACCENT, 999));
            final View rest = new View(this);
            float startF = animateBar ? barFrac(pct / 100f) : 0f;
            barBg.addView(fill, new LinearLayout.LayoutParams(0, dp(7), startF));
            barBg.addView(rest, new LinearLayout.LayoutParams(0, dp(7), 1f - startF));
            homeDynamic.addView(barBg);
            addSpace(homeDynamic, 34);
            if (!animateBar && pct > 0) {
                ValueAnimator a = ValueAnimator.ofFloat(0f, pct / 100f);
                a.setDuration(850);
                a.setStartDelay(250);
                a.setInterpolator(new DecelerateInterpolator());
                a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator anim) {
                        float f = barFrac((Float) anim.getAnimatedValue());
                        fill.setLayoutParams(new LinearLayout.LayoutParams(0, dp(7), f));
                        rest.setLayoutParams(new LinearLayout.LayoutParams(0, dp(7), 1f - f));
                    }
                });
                running.add(a);
                a.start();
            }
        }

        // quem gastou quanto no mês (casa em conjunto)
        if (profiles.size() > 1) {
            homeDynamic.addView(sectionHeading("Gastos do mês por pessoa"));
            addSpace(homeDynamic, 14);
            LinearLayout people = flatGroup();
            boolean firstP = true;
            for (Profile pr : profiles) {
                if (!firstP) people.addView(divider());
                firstP = false;
                LinearLayout r = row();
                r.setPadding(0, dp(12), 0, dp(12));
                r.addView(avatarView(pr, 40));
                LinearLayout mid = col();
                mid.setPadding(dp(12), 0, dp(8), 0);
                mid.addView(oneLine(tvW(pr.name, 15.5f, INK, 600)));
                addSpace(mid, 2);
                mid.addView(fitMoney(tvW("gastou no mês", 12.5f, MUTED, 500), 12.5f));
                r.addView(mid, weightLp());
                r.setLayoutParams(rowLp());
                // v16: saiu/entrou empilhados à direita com largura explícita —
                // "entrou R$ 3.900,00" não trunca mais ("R$ 3.90..." na v15)
                LinearLayout vals = col();
                vals.setLayoutParams(lp(dp(148), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView outV = fitMoney(num(tvW(signedMoney(monthOutOf(pr.id), false), 15.5f,
                        signedColor(monthOutOf(pr.id), false), 700)), 15.5f);
                outV.setGravity(Gravity.END);
                vals.addView(outV, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(vals, 2);
                TextView inV = fitMoney(num(tvW("entrou " + money(monthInOf(pr.id)), 12.5f,
                        monthInOf(pr.id) == 0 ? INK : GREEN, 600)), 12.5f);
                inV.setGravity(Gravity.END);
                vals.addView(inV, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                r.addView(vals);
                people.addView(r);
            }
            homeDynamic.addView(people);
            addSpace(homeDynamic, 34);
        }

        // custos fixos pendentes do mês
        List<FixedCost> pending = pendingFixedThisMonth();
        if (!fixedCosts.isEmpty()) {
            LinearLayout fh = row();
            fh.addView(sectionHeading("Custos fixos"), weightLp());
            TextView seeAll = tvW("Ver todos", 13.5f, PRIMARY, 700);
            seeAll.setPadding(dp(8), dp(6), 0, dp(6));
            pressEffect(seeAll);
            seeAll.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openFixedCosts(); }
            });
            fh.addView(seeAll);
            homeDynamic.addView(fh);
            addSpace(homeDynamic, 8);
            if (pending.isEmpty()) {
                homeDynamic.addView(tvW("Tudo pago neste mês. Total fixo: " + money(fixedMonthlyTotal()) + ".", 13.5f, MUTED, 500));
                addSpace(homeDynamic, 34);
            } else {
                homeDynamic.addView(tvW(pending.size() + (pending.size() == 1 ? " pendente" : " pendentes")
                        + " • " + money(pendingFixedTotal()) + " a pagar", 13.5f, MUTED, 500));
                addSpace(homeDynamic, 12);
                LinearLayout fl = flatGroup();
                int shownF = Math.min(3, pending.size());
                for (int i = 0; i < shownF; i++) {
                    if (i > 0) fl.addView(divider());
                    fl.addView(fixedRow(pending.get(i), true));
                }
                homeDynamic.addView(fl);
                addSpace(homeDynamic, 34);
            }
        }

        // caixinhas de objetivo
        {
            LinearLayout bh = row();
            bh.addView(sectionHeading("Caixinhas"), weightLp());
            TextView seeAll = tvW(boxes.isEmpty() ? "Criar" : "Ver todas", 13.5f, PRIMARY, 700);
            seeAll.setPadding(dp(8), dp(6), 0, dp(6));
            pressEffect(seeAll);
            seeAll.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openBoxes(); }
            });
            bh.addView(seeAll);
            homeDynamic.addView(bh);
            addSpace(homeDynamic, 12);
            if (boxes.isEmpty()) {
                homeDynamic.addView(emptyState(R.drawable.ic_target, "Guarde para um objetivo",
                        "Crie uma caixinha, por exemplo Viagem, e guarde de pouquinho até bater o valor."));
            } else {
                LinearLayout bl = flatGroup();
                int shownB = Math.min(3, boxes.size());
                for (int i = 0; i < shownB; i++) {
                    if (i > 0) bl.addView(divider());
                    bl.addView(boxRow(boxes.get(i)));
                }
                homeDynamic.addView(bl);
            }
            addSpace(homeDynamic, 34);
        }

        homeDynamic.addView(sectionHeading("Últimas movimentações"));
        addSpace(homeDynamic, 14);
        if (txs.isEmpty()) {
            homeDynamic.addView(emptyState(R.drawable.ic_wallet, "Nada por aqui ainda",
                    "Toque em Ajustar para começar com o saldo de hoje, ou lance uma entrada ou gasto nos atalhos acima."));
        } else {
            LinearLayout list = flatGroup();
            int n = Math.min(5, txs.size());
            for (int i = 0; i < n; i++) {
                list.addView(txRow(txs.get(i), true));
                if (i < n - 1) {
                    View d = divider();
                    LinearLayout.LayoutParams dpLp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            Math.max(1, dp(1) / 2));
                    dpLp.setMargins(dp(57), 0, 0, 0);
                    d.setLayoutParams(dpLp);
                    list.addView(d);
                }
            }
            homeDynamic.addView(list);
            addSpace(homeDynamic, 6);
            homeDynamic.addView(textLink("Ver extrato completo", new View.OnClickListener() {
                public void onClick(View v) { selectTab(TabKind.HISTORY); }
            }));
        }
    }

    // ---------- Extrato ----------
    void styleFilterTab(int idx, boolean selected) {
        filterLabels[idx].setTextColor(selected ? PRIMARY : MUTED);
        filterLabels[idx].setTypeface(selected ? fontSemi : fontMedium);
        filterMarks[idx].setBackground(selected ? rounded(ACCENT, 999) : null);
    }

    void buildHistory(LinearLayout c) {
        header(c, "Extrato", "Toque num lançamento para ver, recategorizar ou excluir.",
                R.drawable.ic_plus, new View.OnClickListener() {
                    public void onClick(View v) {
                        pendingIncome = false;
                        selectedCat = "Mercado";
                        openForm();
                    }
                });
        // filtros como abas de texto com indicador inferior, sem pílulas
        LinearLayout filters = row();
        final String[][] f = {{"Todos", "all"}, {"Entradas", "in"}, {"Gastos", "out"}};
        for (int i = 0; i < f.length; i++) {
            final int idx = i;
            LinearLayout tab = col();
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(4), dp(6), dp(4), 0);
            TextView label = tvW(f[i][0], 15, MUTED, 500);
            label.setGravity(Gravity.CENTER);
            tab.addView(label);
            addSpace(tab, 8);
            View mark = new View(this);
            LinearLayout.LayoutParams mp = lp(dp(28), dp(4));
            mp.gravity = Gravity.CENTER_HORIZONTAL;
            tab.addView(mark, mp);
            filterLabels[i] = label;
            filterMarks[i] = mark;
            styleFilterTab(i, f[i][1].equals(filter));
            pressEffect(tab);
            tab.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (f[idx][1].equals(filter)) return;
                    filter = f[idx][1];
                    for (int j = 0; j < 3; j++) styleFilterTab(j, f[j][1].equals(filter));
                    refreshHistoryList(true);
                }
            });
            filters.addView(tab, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        c.addView(filters);
        addSpace(c, 6);
        TextView searchLink = tvW("Busca avançada (texto, valor, período, pessoa, conta)", 13.5f, PRIMARY, 700);
        searchLink.setPadding(0, dp(8), 0, dp(8));
        pressEffect(searchLink);
        searchLink.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { features().openSearch(); }
        });
        c.addView(searchLink);
        addSpace(c, 4);
        View hair = divider();
        c.addView(hair);
        if (profiles.size() > 1) {
            addSpace(c, 14);
            HorizontalScrollView personScroll = new HorizontalScrollView(this);
            personScroll.setHorizontalScrollBarEnabled(false);
            personScroll.setClipToPadding(false);
            final LinearLayout personRow = row();
            final List<Button> personChips = new ArrayList<Button>();
            final List<String> personIds = new ArrayList<String>();
            personIds.add("all");
            for (Profile pr : profiles) personIds.add(pr.id);
            for (int i = 0; i < personIds.size(); i++) {
                final String pid = personIds.get(i);
                String label = "all".equals(pid) ? "Casa toda" : profileById(pid).name;
                final Button b = chip(label, pid.equals(filterProfile), 0);
                b.setTextSize(13);
                b.setMinHeight(dp(38));
                LinearLayout.LayoutParams bp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
                bp.setMargins(0, 0, dp(8), 0);
                b.setLayoutParams(bp);
                if (!pid.equals(filterProfile)) b.setBackground(rounded(MINT_SOFT, 999));
                personChips.add(b);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (pid.equals(filterProfile)) return;
                        filterProfile = pid;
                        for (int j = 0; j < personChips.size(); j++) {
                            boolean sel = personIds.get(j).equals(filterProfile);
                            styleChip(personChips.get(j), sel, 0);
                            if (!sel) personChips.get(j).setBackground(rounded(MINT_SOFT, 999));
                        }
                        refreshHistoryList(true);
                    }
                });
                personRow.addView(b);
            }
            personScroll.addView(personRow);
            c.addView(personScroll);
        }
        addSpace(c, 22);
        historyList = col();
        c.addView(historyList);
        fillHistoryList();
        dirty.remove(TabKind.HISTORY);
    }

    void refreshHistoryList(boolean fade) {
        dirty.remove(TabKind.HISTORY);
        if (historyList == null) return;
        fillHistoryList();
        if (fade) {
            historyList.setAlpha(0f);
            historyList.animate().alpha(1f).setDuration(200).start();
        }
    }

    void fillHistoryList() {
        historyList.removeAllViews();
        List<Tx> shown = new ArrayList<Tx>();
        for (Tx t : txs) {
            if ("in".equals(filter) && !t.income) continue;
            if ("out".equals(filter) && t.income) continue;
            if (!"all".equals(filterProfile) && !filterProfile.equals(t.profileId)) continue;
            shown.add(t);
        }
        if (shown.isEmpty()) {
            historyList.addView(emptyState(R.drawable.ic_receipt, "Nenhum lançamento aqui",
                    "Quando você lançar entradas e gastos, eles aparecem neste extrato."));
            return;
        }
        String lastDay = "";
        LinearLayout list = null;
        for (Tx t : shown) {
            String day = dateStr(t.ts);
            if (!day.equals(lastDay)) {
                if (list != null) {
                    historyList.addView(list);
                    addSpace(historyList, 26);
                }
                historyList.addView(eyebrow(day, MUTED));
                addSpace(historyList, 10);
                list = flatGroup();
                lastDay = day;
            } else {
                View d = divider();
                LinearLayout.LayoutParams dpLp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, dp(1) / 2));
                dpLp.setMargins(dp(57), 0, 0, 0);
                d.setLayoutParams(dpLp);
                list.addView(d);
            }
            list.addView(txRow(t, true));
        }
        if (list != null) historyList.addView(list);
    }

    // ---------- telas secundárias (camada sobre a casca) ----------
    /**
     * Camada secundária sobre a casca: painel inteiro (cabeçalho + conteúdo
     * rolável + barra de ação fixa embaixo). 
     */
    void openOverlay(View panel) {
        overlayHost.removeAllViews();
        panel.setBackgroundColor(BG);
        overlayHost.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        overlayOpen = true;
        updateBubbleVisibility();
        panel.setTranslationY(dp(60));
        panel.setAlpha(0f);
        panel.animate().translationY(0f).alpha(1f).setDuration(300)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    void closeOverlay() {
        if (!overlayOpen) return;
        overlayOpen = false;
        updateBubbleVisibility();
        hideKeyboard();
        if (overlayHost.getChildCount() > 0) {
            View panel = overlayHost.getChildAt(0);
            panel.animate().translationY(dp(60)).alpha(0f).setDuration(240)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        public void run() {
                            overlayHost.removeAllViews();
                            overlayHost.setVisibility(View.GONE);
                                                refreshVisible(); // volta ao ponto exato, valores atualizados
                        }
                    }).start();
        } else {
            overlayHost.setVisibility(View.GONE);
            }
    }

    LinearLayout overlayHeader(String title, String sub) {
        LinearLayout wrap = col();
        LinearLayout top = row();
        FrameLayout close = iconBadge(R.drawable.ic_close, TONAL, INK, 42, 20);
        pressEffect(close);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeOverlay(); }
        });
        top.addView(close);
        LinearLayout titles = col();
        titles.setPadding(dp(12), 0, 0, 0);
        titles.addView(tvW(title, 22, INK, 800));
        if (sub != null) {
            addSpace(titles, 3);
            TextView st = tvW(sub, 13, MUTED, 500);
            st.setLineSpacing(dp(2), 1f);
            titles.addView(st);
        }
        top.addView(titles, weightLp());
        wrap.addView(top);
        addSpace(wrap, 20);
        return wrap;
    }

    /** Barra de ação fixa no rodapé da camada: salvar + cancelar discreto. */
    LinearLayout overlayBottomBar(Button saveBtn) {
        LinearLayout bar = col();
        bar.setBackgroundColor(CARD);
        bar.addView(divider());
        LinearLayout inner = col();
        inner.setPadding(dp(20), dp(12), dp(20), dp(14));
        inner.addView(saveBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView cancel = tvW("Cancelar", 15, MUTED, 600);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, dp(14), 0, dp(6));
        pressEffect(cancel);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeOverlay(); }
        });
        inner.addView(cancel);
        bar.addView(inner);
        return bar;
    }

    ScrollView overlayScroll(LinearLayout content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        content.setPadding(dp(24), dp(20), dp(24), dp(24));
        scroll.addView(content);
        return scroll;
    }

    void styleSegment(Button b, boolean selected) {
        b.setTypeface(selected ? fontSemi : fontMedium);
        b.setTextColor(selected ? PRIMARY : MUTED);
        b.setBackground(selected ? rounded(CARD, 999) : null);
    }

    void openForm() {
        final LinearLayout c = col();
        final LinearLayout head = overlayHeader(
                pendingIncome ? "Nova entrada" : "Novo gasto",
                "Data de hoje: " + dateStr(System.currentTimeMillis()));
        c.addView(head);
        final TextView titleView = (TextView) ((LinearLayout) ((LinearLayout) head.getChildAt(0))
                .getChildAt(1)).getChildAt(0);

        // segmented control: duas metades de largura IGUAL num trilho
        LinearLayout toggle = row();
        toggle.setBackground(rounded(TONAL, 999));
        toggle.setPadding(dp(4), dp(4), dp(4), dp(4));
        final Button bIn = new Button(this);
        flatButton(bIn);
        bIn.setText("+  Entrada");
        bIn.setAllCaps(false);
        bIn.setTextSize(15);
        final Button bOut = new Button(this);
        flatButton(bOut);
        bOut.setText("−  Gasto");
        bOut.setAllCaps(false);
        bOut.setTextSize(15);
        styleSegment(bIn, pendingIncome);
        styleSegment(bOut, !pendingIncome);
        pressEffect(bIn);
        pressEffect(bOut);
        toggle.addView(bIn, new LinearLayout.LayoutParams(0, dp(48), 1f));
        toggle.addView(bOut, new LinearLayout.LayoutParams(0, dp(48), 1f));
        c.addView(toggle);
        addSpace(c, 16);
        final LinearLayout authorRow = row();
        authorRow.setPadding(dp(2), dp(4), dp(2), dp(4));
        final FrameLayout authorAvatarHost = avatarView(activeProfile(), 34);
        authorRow.addView(authorAvatarHost);
        final TextView authorLabel = tvW("Lançando como " + activeProfile().name, 14, INK, 600);
        authorLabel.setPadding(dp(10), 0, dp(6), 0);
        authorRow.addView(authorLabel, weightLp());
        authorRow.addView(tvW("Trocar", 13.5f, PRIMARY, 700));
        pressEffect(authorRow);
        authorRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openSheet(new SheetBuilder() {
                    public void build(LinearLayout sheet) {
                        sheet.addView(tvW("Quem está lançando?", 20, INK, 800));
                        addSpace(sheet, 14);
                        for (final Profile pr : profiles) {
                            LinearLayout r = row();
                            r.setPadding(dp(6), dp(10), dp(6), dp(10));
                            r.addView(avatarView(pr, 46));
                            TextView nm = tvW(pr.name, 16, INK, 700);
                            nm.setPadding(dp(12), 0, dp(8), 0);
                            r.addView(nm, weightLp());
                            if (pr.id.equals(activeProfileId)) r.addView(icon(R.drawable.ic_check, 22, PRIMARY));
                            pressEffect(r);
                            r.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v2) {
                                    closeSheet(new Runnable() {
                                        public void run() {
                                            setActiveProfile(pr);
                                            authorLabel.setText("Lançando como " + pr.name);
                                            fillAvatar(authorAvatarHost, pr, 34);
                                        }
                                    });
                                }
                            });
                            sheet.addView(r);
                        }
                    }
                });
            }
        });
        c.addView(authorRow);
        addSpace(c, 20);

        c.addView(eyebrow("Valor (R$)", MUTED));
        addSpace(c, 8);
        final EditText value = input("0,00", true);
        value.setTextSize(34);
        value.setTypeface(fontExtra);
        value.setFontFeatureSettings("tnum");
        value.setMinHeight(dp(72));
        attachMoneyMask(value); // formata enquanto digita: 15000 -> 150,00
        c.addView(value, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addSpace(c, 18);

        c.addView(eyebrow("Descrição", MUTED));
        addSpace(c, 8);
        final EditText desc = input(pendingIncome ? "Ex.: Freela do site" : "Ex.: Mercado da semana", false);
        c.addView(desc, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addSpace(c, 18);

        c.addView(eyebrow("Categoria", MUTED));
        addSpace(c, 10);
        final java.util.List<String> cats = features().allCategories();
        if (!cats.contains(selectedCat)) selectedCat = pendingIncome ? "Salário/Freela" : "Mercado";
        final Button[] catChips = new Button[cats.size()];
        LinearLayout catWrap = col();
        LinearLayout catRow = null;
        for (int i = 0; i < cats.size(); i++) {
            if (i % 2 == 0) {
                catRow = row();
                catWrap.addView(catRow);
            }
            final String cat = cats.get(i);
            final Button b = chip(cat, cat.equals(selectedCat), features().categoryIcon(cat));
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setTextSize(13.5f); // "Salário/Freela" inteiro, sem ellipsis
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(56), 1f);
            bp.setMargins(0, 0, i % 2 == 0 ? dp(10) : 0, dp(10));
            b.setLayoutParams(bp);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    // só muda a seleção dos chips; campos digitados ficam intactos
                    selectedCat = cat;
                    for (int j = 0; j < cats.size(); j++) {
                        styleChip(catChips[j], cats.get(j).equals(selectedCat),
                                features().categoryIcon(cats.get(j)));
                    }
                }
            });
            catChips[i] = b;
            catRow.addView(b);
        }
        c.addView(catWrap);

        final String[] formAccount = {features().activeAccountId()};
        if (features().accounts.size() > 1) {
            addSpace(c, 8);
            c.addView(eyebrow("Conta", MUTED));
            addSpace(c, 10);
            c.addView(features().accountChipRow(formAccount));
        }
        addSpace(c, 18);
        c.addView(eyebrow("Tags (opcional)", MUTED));
        addSpace(c, 8);
        final EditText tagsInput = input("Ex.: casa, trabalho", false);
        c.addView(tagsInput, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Button saveBtn = bigButton(pendingIncome ? "Salvar entrada" : "Salvar gasto", 1);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Long cents = parseMoney(value.getText().toString(), false);
                if (cents == null) {
                    shake(value);
                    snack("Informe um valor maior que zero");
                    return;
                }
                String d = desc.getText().toString().trim();
                if (d.isEmpty()) d = pendingIncome ? "Entrada" : "Gasto";
                Tx savedTx = addTx(pendingIncome, cents, d, selectedCat, System.currentTimeMillis());
                savedTx.accountId = formAccount[0];
                savedTx.setTags(tagsInput.getText().toString().trim());
                save();
                boolean wasIncome = pendingIncome;
                onDataChanged();
                closeOverlay();
                reactAction(wasIncome ? ReactionKind.ENTRADA : ReactionKind.GASTO);
                snack(wasIncome ? "Entrada salva" : "Gasto salvo");
            }
        });

        // alternar entrada/gasto atualiza só estilos e textos, sem reconstruir
        View.OnClickListener toggleListener = new View.OnClickListener() {
            public void onClick(View v) {
                boolean income = v == bIn;
                if (income == pendingIncome) return;
                pendingIncome = income;
                selectedCat = income ? "Salário/Freela" : "Mercado";
                styleSegment(bIn, pendingIncome);
                styleSegment(bOut, !pendingIncome);
                titleView.setText(pendingIncome ? "Nova entrada" : "Novo gasto");
                desc.setHint(pendingIncome ? "Ex.: Freela do site" : "Ex.: Mercado da semana");
                saveBtn.setText(pendingIncome ? "Salvar entrada" : "Salvar gasto");
                for (int j = 0; j < cats.size(); j++) {
                    styleChip(catChips[j], cats.get(j).equals(selectedCat),
                            features().categoryIcon(cats.get(j)));
                }
            }
        };
        bIn.setOnClickListener(toggleListener);
        bOut.setOnClickListener(toggleListener);

        LinearLayout panel = col();
        panel.addView(overlayScroll(c), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panel.addView(overlayBottomBar(saveBtn)); // salvar fixo no rodapé
        openOverlay(panel);
    }

    void openAdjust() {
        LinearLayout c = col();
        c.addView(overlayHeader("Quanto você tem hoje?",
                "Informe o total que você tem agora. O app cria um lançamento de ajuste para o saldo bater exatamente com esse valor."));
        LinearLayout cur = col();
        cur.setBackground(gradientPrimary(24));
        cur.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout.LayoutParams cp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMargins(0, 0, 0, dp(18));
        cur.setLayoutParams(cp);
        cur.addView(eyebrow("Saldo atual no app", Color.rgb(170, 205, 195)));
        addSpace(cur, 6);
        cur.addView(fitMoney(num(tvW(money(balance()), 31, Color.WHITE, 800)), 31));
        c.addView(cur);

        c.addView(eyebrow("Quanto você tem hoje (R$)", MUTED));
        addSpace(c, 8);
        final EditText value = input("0,00", true);
        value.setTextSize(34);
        value.setMinHeight(dp(72));
        value.setTypeface(fontExtra);
        value.setFontFeatureSettings("tnum");
        attachMoneyMask(value);
        c.addView(value, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button saveBtn = bigButton("Ajustar meu saldo", 1);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Long target = parseMoney(value.getText().toString(), true);
                if (target == null) {
                    shake(value);
                    snack("Informe um valor válido (pode ser 0)");
                    return;
                }
                long diff = target - balance();
                if (diff == 0) {
                    closeOverlay();
                    snack("Saldo já está nesse valor");
                    return;
                }
                addTx(diff > 0, Math.abs(diff), "Ajuste de saldo", "Ajuste",
                        System.currentTimeMillis());
                onDataChanged();
                closeOverlay();
                snack("Saldo ajustado para " + money(target));
            }
        });

        LinearLayout panel = col();
        panel.addView(overlayScroll(c), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panel.addView(overlayBottomBar(saveBtn));
        openOverlay(panel);
    }

    // ---------- Estatísticas ----------
    class ChartView extends View {
        Map<String, Long> data;
        float progress = 0f;
        String selected = null;
        CatTap tap;
        ChartView(Context ctx, Map<String, Long> d) {
            super(ctx);
            data = d;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP && tap != null && !data.isEmpty()) {
                int idx = (int) (e.getY() / dp(46));
                int i = 0;
                for (String cat : data.keySet()) {
                    if (i == idx) {
                        selected = cat;
                        invalidate();
                        tap.onTap(cat);
                        break;
                    }
                    i++;
                }
                return true;
            }
            return true;
        }
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int h = dp(46) * Math.max(1, data.size());
            setMeasuredDimension(MeasureSpec.getSize(wSpec), h);
        }
        void animateIn() {
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(900);
            a.setStartDelay(150);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator anim) {
                    progress = (Float) anim.getAnimatedValue();
                    invalidate();
                }
            });
            running.add(a);
            a.start();
        }
        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (data.isEmpty()) return;
            long max = 1;
            for (Long v : data.values()) max = Math.max(max, v);
            int[] palette = CAT_PALETTE;
            Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
            Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
            track.setColor(MINT_SOFT);
            Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
            label.setColor(INK);
            label.setTextSize(dp(13));
            label.setTypeface(fontSemi);
            Paint val = new Paint(Paint.ANTI_ALIAS_FLAG);
            val.setColor(MUTED);
            val.setTextSize(dp(12));
            val.setTypeface(fontMedium);
            val.setTextAlign(Paint.Align.RIGHT);
            int y = 0;
            int i = 0;
            for (Map.Entry<String, Long> e : data.entrySet()) {
                if (e.getKey().equals(selected)) {
                    Paint hl = new Paint(Paint.ANTI_ALIAS_FLAG);
                    hl.setColor(MINT_SOFT);
                    canvas.drawRoundRect(new RectF(-dp(8), y + dp(2), getWidth() + dp(8), y + dp(42)), dp(12), dp(12), hl);
                }
                canvas.drawText(e.getKey(), 0, y + dp(15), label);
                canvas.drawText(money(e.getValue()), getWidth(), y + dp(15), val);
                RectF trackR = new RectF(0, y + dp(24), getWidth(), y + dp(32));
                canvas.drawRoundRect(trackR, dp(4), dp(4), track);
                float w = Math.max(dp(8), getWidth() * e.getValue() / (float) max) * progress;
                bar.setColor(catColor(e.getKey()));
                RectF r = new RectF(0, y + dp(24), w, y + dp(32));
                canvas.drawRoundRect(r, dp(4), dp(4), bar);
                y += dp(46);
                i++;
            }
        }
    }


    static final int[] CAT_PALETTE = {
            Color.rgb(11, 61, 58), Color.rgb(140, 200, 90), Color.rgb(200, 80, 60),
            Color.rgb(46, 110, 160), Color.rgb(214, 144, 32), Color.rgb(122, 82, 160),
            Color.rgb(32, 140, 110), Color.rgb(150, 140, 125)
    };

    int catColor(String cat) {
        return catColor(CategoryKind.fromKey(cat));
    }

    int catColor(CategoryKind cat) {
        // mesma ordem de CATEGORIES, sem comparar string por leitura
        switch (cat) {
            case SALARIO_FREELA: return CAT_PALETTE[0];
            case MERCADO: return CAT_PALETTE[1];
            case ALIMENTACAO_DELIVERY: return CAT_PALETTE[2];
            case TRANSPORTE: return CAT_PALETTE[3];
            case MORADIA: return CAT_PALETTE[4];
            case CONTAS: return CAT_PALETTE[5];
            case STREAMING: return CAT_PALETTE[6];
            case COMPRAS_ONLINE: return CAT_PALETTE[7];
            case LAZER: return CAT_PALETTE[0];
            case SAUDE: return CAT_PALETTE[1];
            case BELEZA: return CAT_PALETTE[2];
            case EDUCACAO: return CAT_PALETTE[3];
            case TAXAS: return CAT_PALETTE[4];
            case JOGOS_DE_AZAR: return CAT_PALETTE[5];
            case DIVIDAS: return CAT_PALETTE[6];
            case RENDIMENTOS: return CAT_PALETTE[7];
            case OUTROS: return CAT_PALETTE[0];
            default: return CAT_PALETTE[7];
        }
    }

    /** v18: seleção da rosca — 1 toque destaca, 2 toques abrem o detalhe. */
    interface DonutListener {
        void onSelect(String cat); // null = voltou ao total
        void onDetail(String cat);
    }

    /** Rosca de gastos por categoria, desenhada em Canvas e animada. */
    class DonutView extends View {
        Map<String, Long> data;
        long total;
        float progress = 0f;
        String selected = null;
        float selAnim = 0f; // 0 = total, 1 = segmento destacado
        String centerLabel = "GASTOS DO MÊS";
        DonutListener listener;
        long lastTapAt = 0;
        String lastTapCat = null;
        ValueAnimator selAnimator;

        DonutView(Context ctx, Map<String, Long> d, long total) {
            super(ctx);
            data = d;
            this.total = total;
            setContentDescription("Gráfico de gastos por categoria. Toque num "
                    + "segmento para destacar; toque duas vezes para detalhar.");
        }

        /** Raio do anel: desconta metade do traço mais grosso + respiro,
         *  para o círculo caber inteiro (v17 cortava topo/base). */
        float ringRadius() {
            float size = Math.min(getWidth(), getHeight());
            return size / 2f - dp(27);
        }

        String catAt(float x, float y) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float dx = x - cx, dy = y - cy;
            double dist = Math.sqrt(dx * dx + dy * dy);
            float r = ringRadius();
            // fora do anel (centro ou exterior) = tocar fora, volta ao total
            if (dist < r - dp(34) || dist > r + dp(30)) return null;
            double ang = Math.toDegrees(Math.atan2(dy, dx)) + 90;
            if (ang < 0) ang += 360;
            float acc = 0f;
            for (Map.Entry<String, Long> en : data.entrySet()) {
                float sweep = 360f * en.getValue() / (float) total;
                if (ang >= acc && ang < acc + sweep) return en.getKey();
                acc += sweep;
            }
            return null;
        }

        /** Toque vindo do segmento ou da legenda (mesma regra nos dois). */
        void handleTap(String cat) {
            long now = System.currentTimeMillis();
            boolean doubleTap = cat != null && cat.equals(lastTapCat)
                    && now - lastTapAt < 380;
            lastTapAt = now;
            lastTapCat = cat;
            if (doubleTap) {
                if (!cat.equals(selected)) select(cat);
                if (listener != null) listener.onDetail(cat);
                return;
            }
            if (cat == null || cat.equals(selected)) select(null);
            else select(cat);
        }

        void select(String cat) {
            selected = cat;
            if (selAnimator != null) selAnimator.cancel();
            float from = selAnim;
            float to = cat == null ? 0f : 1f;
            selAnimator = ValueAnimator.ofFloat(from, to);
            selAnimator.setDuration(260);
            selAnimator.setInterpolator(new DecelerateInterpolator());
            selAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator anim) {
                    selAnim = (Float) anim.getAnimatedValue();
                    invalidate();
                }
            });
            running.add(selAnimator);
            selAnimator.start();
            invalidate();
            if (listener != null) listener.onSelect(cat);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP && total > 0) {
                handleTap(catAt(e.getX(), e.getY()));
                performClick();
                return true;
            }
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(MeasureSpec.getSize(wSpec), dp(224));
        }

        void animateIn() {
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(950);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator anim) {
                    progress = (Float) anim.getAnimatedValue();
                    invalidate();
                }
            });
            running.add(a);
            a.start();
        }

        void drawCenterText(Canvas canvas, String text, float cx, float cy,
                            float maxWidth, float sizeDp, int color, Typeface face) {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(color);
            paint.setTypeface(face);
            paint.setTextAlign(Paint.Align.CENTER);
            float size = dp(sizeDp);
            paint.setTextSize(size);
            while (paint.measureText(text) > maxWidth && size > dp(9)) {
                size -= dp(0.5f);
                paint.setTextSize(size);
            }
            canvas.drawText(text, cx, cy, paint);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (data.isEmpty() || total <= 0) return;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = ringRadius();
            Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.BUTT);
            RectF oval = new RectF(cx - r, cy - r, cx + r, cy + r);
            float start = -90f;
            float gap = data.size() > 1 ? 2.2f : 0f;
            for (Map.Entry<String, Long> e : data.entrySet()) {
                float sweep = 360f * e.getValue() / (float) total * progress;
                int col = catColor(e.getKey());
                boolean isSel = e.getKey().equals(selected);
                if (selected != null && !isSel) {
                    int alpha = (int) (255 - 185 * selAnim);
                    col = Color.argb(alpha, Color.red(col), Color.green(col), Color.blue(col));
                }
                arc.setColor(col);
                arc.setStrokeWidth(dp(30) + (isSel ? dp(9) * selAnim : 0));
                canvas.drawArc(oval, start + gap / 2f, Math.max(0f, sweep - gap), false, arc);
                start += 360f * e.getValue() / (float) total;
            }
            float inner = (r - dp(24)) * 2f;
            Long selVal = selected == null ? null : data.get(selected);
            if (selected != null && selVal != null) {
                int pct = (int) Math.round(selVal * 100.0 / total);
                drawCenterText(canvas,
                        selected.toUpperCase(new Locale("pt", "BR")),
                        cx, cy - dp(16), inner, 11, MUTED, fontSemi);
                drawCenterText(canvas, money(selVal), cx, cy + dp(10),
                        inner, 21, INK, fontExtra);
                drawCenterText(canvas, pct + "% do total", cx, cy + dp(30),
                        inner, 12, MUTED, fontSemi);
            } else {
                drawCenterText(canvas, centerLabel, cx, cy - dp(8),
                        inner, 11, MUTED, fontSemi);
                drawCenterText(canvas, money(total), cx, cy + dp(18),
                        inner, 21, INK, fontExtra);
            }
        }
    }

    /** Últimos 6 meses: entradas (lima) e gastos (petróleo) lado a lado. */
    class MonthsView extends View {
        long[] ins, outs;
        String[] labels;
        int[] years, months;
        int selected = -1;
        MonthTap tap;
        float progress = 0f;
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP && tap != null && years != null) {
                float slot = getWidth() / (float) ins.length;
                int idx = Math.max(0, Math.min(ins.length - 1, (int) (e.getX() / slot)));
                selected = idx;
                invalidate();
                tap.onTap(years[idx], months[idx]);
                return true;
            }
            return true;
        }
        MonthsView(Context ctx, long[] ins, long[] outs, String[] labels) {
            super(ctx);
            this.ins = ins;
            this.outs = outs;
            this.labels = labels;
        }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(MeasureSpec.getSize(wSpec), dp(178));
        }
        void animateIn() {
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(900);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator anim) {
                    progress = (Float) anim.getAnimatedValue();
                    invalidate();
                }
            });
            running.add(a);
            a.start();
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            long max = 1;
            for (int i = 0; i < ins.length; i++) max = Math.max(max, Math.max(ins[i], outs[i]));
            float baseY = getHeight() - dp(26);
            float topY = dp(10);
            float slot = getWidth() / (float) ins.length;
            float barW = Math.min(dp(15), slot * 0.30f);
            Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
            Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG);
            lab.setColor(MUTED);
            lab.setTextSize(dp(11.5f));
            lab.setTypeface(fontSemi);
            lab.setTextAlign(Paint.Align.CENTER);
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(HAIRLINE);
            line.setStrokeWidth(Math.max(1f, dp(1) / 2f));
            canvas.drawLine(0, baseY, getWidth(), baseY, line);
            for (int i = 0; i < ins.length; i++) {
                float cx = slot * i + slot / 2f;
                if (i == selected) {
                    Paint hl = new Paint(Paint.ANTI_ALIAS_FLAG);
                    hl.setColor(MINT_SOFT);
                    canvas.drawRoundRect(new RectF(slot * i + dp(2), dp(2), slot * (i + 1) - dp(2), baseY), dp(10), dp(10), hl);
                }
                float hIn = (baseY - topY) * ins[i] / (float) max * progress;
                float hOut = (baseY - topY) * outs[i] / (float) max * progress;
                bar.setColor(ACCENT);
                if (hIn > 0) canvas.drawRoundRect(new RectF(cx - barW - dp(2), baseY - hIn, cx - dp(2), baseY), dp(4), dp(4), bar);
                bar.setColor(darkTheme ? Color.rgb(96, 180, 158) : PRIMARY);
                if (hOut > 0) canvas.drawRoundRect(new RectF(cx + dp(2), baseY - hOut, cx + barW + dp(2), baseY), dp(4), dp(4), bar);
                canvas.drawText(labels[i], cx, getHeight() - dp(6), lab);
            }
        }
    }

    void buildStats(LinearLayout c) {
        header(c, "Estatísticas", "Toque num gráfico para ver o detalhe de perto.");
        statsDynamic = col();
        c.addView(statsDynamic);
        fillStats(true);
        dirty.remove(TabKind.STATS);
    }

    void refreshStats() {
        dirty.remove(TabKind.STATS);
        if (statsDynamic == null) return;
        fillStats(false);
    }

    Map<String, Long> outByCatForMonth(int year, int month) {
        Map<String, Long> m = new HashMap<String, Long>();
        Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
        for (Tx t : txs) {
            if (t.income || !countable(t)) continue;
            c.setTimeInMillis(t.ts);
            if (c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month) {
                Long v = m.get(t.cat);
                m.put(t.cat, (v == null ? 0 : v) + t.cents);
            }
        }
        return m;
    }

    long totalForMonth(int year, int month, boolean income) {
        long s = 0;
        Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
        for (Tx t : txs) {
            if (t.income != income || !countable(t)) continue;
            c.setTimeInMillis(t.ts);
            if (c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month) s += t.cents;
        }
        return s;
    }


    /** [from, to, rótulo] do período selecionado nas Estatísticas. */
    Object[] statsRange() {
        Calendar start = Calendar.getInstance(PluggyImport.TZ_BR);
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        Calendar end = Calendar.getInstance(PluggyImport.TZ_BR);
        end.setTimeInMillis(start.getTimeInMillis());
        String label;
        if (statsPeriod == StatsPeriod.LAST_MONTH) {
            start.set(Calendar.DAY_OF_MONTH, 1);
            start.add(Calendar.MONTH, -1);
            end.setTimeInMillis(start.getTimeInMillis());
            end.add(Calendar.MONTH, 1);
            label = "mês passado";
        } else if (statsPeriod == StatsPeriod.MONTHS_3) {
            start.set(Calendar.DAY_OF_MONTH, 1);
            start.add(Calendar.MONTH, -2);
            end.setTimeInMillis(start.getTimeInMillis());
            end.add(Calendar.MONTH, 3);
            label = "últimos 3 meses";
        } else if (statsPeriod == StatsPeriod.YEAR) {
            start.set(Calendar.MONTH, 0);
            start.set(Calendar.DAY_OF_MONTH, 1);
            end.setTimeInMillis(start.getTimeInMillis());
            end.add(Calendar.YEAR, 1);
            label = "este ano";
        } else {
            start.set(Calendar.DAY_OF_MONTH, 1);
            end.setTimeInMillis(start.getTimeInMillis());
            end.add(Calendar.MONTH, 1);
            label = "este mês";
        }
        return new Object[]{start.getTimeInMillis(), end.getTimeInMillis(), label};
    }

    long sumRange(boolean income, long from, long to) {
        return sumFiltered(income, from, to, null, null);
    }

    Map<String, Long> byCatRange(long from, long to) {
        Map<String, Long> m = new HashMap<String, Long>();
        for (Tx t : txs) {
            if (t.income || !countable(t) || t.ts < from || t.ts >= to) continue;
            Long v = m.get(t.cat);
            m.put(t.cat, (v == null ? 0 : v) + t.cents);
        }
        List<Map.Entry<String, Long>> list = new ArrayList<Map.Entry<String, Long>>(m.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Long>>() {
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return b.getValue().compareTo(a.getValue());
            }
        });
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        for (Map.Entry<String, Long> e : list) out.put(e.getKey(), e.getValue());
        return out;
    }

    void fillStats(final boolean first) {
        statsDynamic.removeAllViews();
        final Object[] range = statsRange();
        final long rangeFrom = (Long) range[0];
        final long rangeTo = (Long) range[1];
        final String rangeLabel = (String) range[2];
        final long in = sumRange(true, rangeFrom, rangeTo);
        final long out = sumRange(false, rangeFrom, rangeTo);
        long daysElapsed = Math.max(1,
                (Math.min(rangeTo, System.currentTimeMillis() + 24L * 3600 * 1000) - rangeFrom)
                        / (24L * 3600 * 1000));
        long avg = out / daysElapsed;
        long leftVal = in - out;
        final Map<String, Long> byCat = byCatRange(rangeFrom, rangeTo);

        // seletor de período (abas de texto com indicador, sem pílulas)
        {
            StatsPeriod[] periodKinds = {StatsPeriod.MONTH,
                    StatsPeriod.LAST_MONTH, StatsPeriod.MONTHS_3,
                    StatsPeriod.YEAR};
            String[] periodLabels = {"Este mês", "Mês passado",
                    "3 meses", "Este ano"};
            LinearLayout tabs = row();
            for (int pi = 0; pi < periodKinds.length; pi++) {
                final StatsPeriod prKind = periodKinds[pi];
                final String prLabel = periodLabels[pi];
                boolean sel = prKind == statsPeriod;
                LinearLayout tab = col();
                tab.setGravity(Gravity.CENTER);
                tab.setMinimumHeight(dp(44));
                tab.setPadding(0, dp(6), 0, dp(2));
                TextView lab = fitMoney(tvW(prLabel, 14, sel ? PRIMARY : MUTED, sel ? 700 : 500), 14);
                lab.setGravity(Gravity.CENTER);
                tab.addView(lab);
                addSpace(tab, 7);
                View mark = new View(this);
                mark.setBackground(sel ? rounded(ACCENT, 999) : null);
                LinearLayout.LayoutParams mp = lp(dp(26), dp(3));
                mp.gravity = Gravity.CENTER_HORIZONTAL;
                tab.addView(mark, mp);
                pressEffect(tab);
                tab.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (prKind == statsPeriod) return;
                        statsPeriod = prKind;
                        statsChartAnimated = false;
                        lastStatsShown = Long.MIN_VALUE;
                        fillStats(false);
                    }
                });
                // Peso proporcional ao rótulo: "Mês passado" ganha mais
                // largura que "3 meses" e nenhum corta no meio.
                tabs.addView(tab, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, prLabel.length()));
            }
            statsDynamic.addView(tabs);
            addSpace(statsDynamic, 26);
        }

        statsDynamic.addView(eyebrow("Sobrou em " + rangeLabel, MUTED));
        addSpace(statsDynamic, 8);
        TextView left = fitMoney(num(tvW(money(leftVal), 42,
                leftVal < 0 ? RED : (leftVal == 0 ? INK : PRIMARY), 800)), 42);
        statsDynamic.addView(left);
        if (lastStatsShown != leftVal) {
            long from = lastStatsShown == Long.MIN_VALUE ? 0 : lastStatsShown;
            animateMoney(left, from, leftVal);
            lastStatsShown = leftVal;
        }
        addSpace(statsDynamic, 26);
        statsDynamic.addView(divider());
        statsDynamic.addView(statLineSigned("Total recebido", in, true));
        statsDynamic.addView(divider());
        statsDynamic.addView(statLineSigned("Total gasto", out, false));
        statsDynamic.addView(divider());
        statsDynamic.addView(statLine("Média por dia", money(avg), INK));
        statsDynamic.addView(divider());
        addSpace(statsDynamic, 34);

        if (txs.isEmpty() || (in == 0 && out == 0)) {
            statsDynamic.addView(emptyState(R.drawable.ic_chart, "Sem números em " + rangeLabel + " ainda",
                    "Lance entradas e gastos e os gráficos aparecem aqui: categorias, evolução, pessoas e custos fixos."));
            return;
        }

        // insights gerados dos dados reais
        List<String> insights = buildInsights(byCat, in, out);
        if (!insights.isEmpty()) {
            statsDynamic.addView(sectionHeading("Leitura do período"));
            addSpace(statsDynamic, 12);
            LinearLayout box = flatGroup();
            boolean firstI = true;
            for (String ins : insights) {
                if (!firstI) box.addView(divider());
                firstI = false;
                LinearLayout r = row();
                r.setPadding(0, dp(12), 0, dp(12));
                r.addView(iconBadge(R.drawable.ic_spark, MINT_SOFT, PRIMARY, 38, 19));
                TextView t = tvW(ins, 14, INK, 500);
                t.setPadding(dp(12), 0, 0, 0);
                t.setLineSpacing(dp(3), 1f);
                r.addView(t, weightLp());
                box.addView(r);
            }
            statsDynamic.addView(box);
            addSpace(statsDynamic, 34);
        }

        if (!byCat.isEmpty()) {
            statsDynamic.addView(sectionHeading("Onde o dinheiro foi"));
            addSpace(statsDynamic, 6);
            statsDynamic.addView(tvW("Gastos por categoria em " + rangeLabel
                    + " • toque para destacar, duas vezes para detalhar", 13.5f, MUTED, 500));
            addSpace(statsDynamic, 10);
            final DonutView donut = new DonutView(this, byCat, out);
            donut.centerLabel = ("GASTOS • " + rangeLabel).toUpperCase(new Locale("pt", "BR"));
            final Map<String, LinearLayout> legendRows =
                    new LinkedHashMap<String, LinearLayout>();
            donut.listener = new DonutListener() {
                public void onSelect(String cat) {
                    for (Map.Entry<String, LinearLayout> en : legendRows.entrySet()) {
                        boolean sel = en.getKey().equals(cat);
                        en.getValue().setBackground(sel ? rounded(MINT_SOFT, 14) : null);
                    }
                }
                public void onDetail(String cat) {
                    openCategoryDetail(cat, rangeFrom, rangeTo, rangeLabel);
                }
            };
            statsDynamic.addView(donut, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            if (first || !statsChartAnimated) donut.animateIn(); else donut.progress = 1f;
            addSpace(statsDynamic, 14);
            // legenda da rosca: 1 toque destaca aqui e na rosca, 2 abre o detalhe
            for (Map.Entry<String, Long> e : byCat.entrySet()) {
                int pct = out == 0 ? 0 : (int) Math.round(e.getValue() * 100.0 / out);
                LinearLayout r = row();
                r.setPadding(dp(10), dp(9), dp(10), dp(9));
                r.setMinimumHeight(dp(44));
                View dot = new View(this);
                dot.setBackground(rounded(catColor(e.getKey()), 999));
                r.addView(dot, lp(dp(12), dp(12)));
                TextView nm = oneLine(tvW(e.getKey(), 14.5f, INK, 600));
                nm.setPadding(dp(10), 0, dp(8), 0);
                r.addView(nm, weightLp());
                TextView val = fitMoney(num(tvW(money(e.getValue()), 14,
                        e.getValue() == 0 ? INK : INK, 600)), 14);
                val.setGravity(Gravity.END);
                r.addView(val, lp(dp(118), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView pctV = fitMoney(num(tvW(pct + "%", 13.5f, MUTED, 600)), 13.5f);
                pctV.setGravity(Gravity.END);
                r.addView(pctV, lp(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));
                final String legendCat = e.getKey();
                legendRows.put(legendCat, r);
                r.setContentDescription(legendCat + ", " + money(e.getValue())
                        + ", " + pct + "% do total. Toque para destacar; "
                        + "toque duas vezes para detalhar.");
                pressEffect(r);
                r.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { donut.handleTap(legendCat); }
                });
                statsDynamic.addView(r);
            }
            addSpace(statsDynamic, 34);

            statsDynamic.addView(sectionHeading("Categorias, da maior pra menor"));
            addSpace(statsDynamic, 6);
            statsDynamic.addView(tvW("Toque numa barra para ver os lançamentos da categoria", 13.5f, MUTED, 500));
            addSpace(statsDynamic, 14);
            ChartView chart = new ChartView(this, byCat);
            chart.tap = new CatTap() {
                public void onTap(String cat) { openCategoryDetail(cat, rangeFrom, rangeTo, rangeLabel); }
            };
            statsDynamic.addView(chart, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            if (first || !statsChartAnimated) {
                chart.animateIn();
                statsChartAnimated = true;
            } else {
                chart.progress = 1f;
            }
            addSpace(statsDynamic, 34);
        }

        // evolução 6 meses
        {
            statsDynamic.addView(sectionHeading("Últimos 6 meses"));
            addSpace(statsDynamic, 6);
            statsDynamic.addView(tvW("Toque num mês para abrir o detalhe dele", 13.5f, MUTED, 500));
            addSpace(statsDynamic, 10);
            LinearLayout legend = row();
            View d1 = new View(this);
            d1.setBackground(rounded(ACCENT, 999));
            legend.addView(d1, lp(dp(11), dp(11)));
            TextView l1 = tvW("Entradas", 12.5f, MUTED, 600);
            l1.setPadding(dp(6), 0, dp(16), 0);
            legend.addView(l1);
            View d2 = new View(this);
            d2.setBackground(rounded(darkTheme ? Color.rgb(96, 180, 158) : PRIMARY, 999));
            legend.addView(d2, lp(dp(11), dp(11)));
            TextView l2 = tvW("Gastos", 12.5f, MUTED, 600);
            l2.setPadding(dp(6), 0, 0, 0);
            legend.addView(l2);
            statsDynamic.addView(legend);
            addSpace(statsDynamic, 12);
            long[] ins = new long[6];
            long[] outs = new long[6];
            String[] labels = new String[6];
            int[] mYears = new int[6];
            int[] mMonths = new int[6];
            String[] monthNames = {"jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez"};
            Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
            cal.set(Calendar.DAY_OF_MONTH, 1);
            cal.add(Calendar.MONTH, -5);
            for (int i = 0; i < 6; i++) {
                int y = cal.get(Calendar.YEAR), m = cal.get(Calendar.MONTH);
                ins[i] = totalForMonth(y, m, true);
                outs[i] = totalForMonth(y, m, false);
                labels[i] = monthNames[m];
                mYears[i] = y;
                mMonths[i] = m;
                cal.add(Calendar.MONTH, 1);
            }
            MonthsView mv = new MonthsView(this, ins, outs, labels);
            mv.years = mYears;
            mv.months = mMonths;
            mv.tap = new MonthTap() {
                public void onTap(int year, int month) { openMonthDetail(year, month); }
            };
            statsDynamic.addView(mv, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            mv.animateIn();
            addSpace(statsDynamic, 34);
        }

        // por pessoa
        if (profiles.size() > 1) {
            statsDynamic.addView(sectionHeading("Quem fez o quê"));
            addSpace(statsDynamic, 14);
            long maxOut = 1;
            for (Profile pr : profiles) maxOut = Math.max(maxOut, sumFiltered(false, rangeFrom, rangeTo, null, pr.id));
            LinearLayout people = flatGroup();
            boolean firstP = true;
            for (Profile pr : profiles) {
                if (!firstP) people.addView(divider());
                firstP = false;
                LinearLayout block = col();
                block.setPadding(0, dp(13), 0, dp(13));
                LinearLayout r = row();
                r.addView(avatarView(pr, 42));
                LinearLayout mid = col();
                mid.setPadding(dp(12), 0, dp(8), 0);
                mid.addView(tvW(pr.name, 15.5f, INK, 700));
                addSpace(mid, 2);
                int count = 0;
                for (Tx t : txs) if (t.ts >= rangeFrom && t.ts < rangeTo && pr.id.equals(t.profileId) && countable(t)) count++;
                mid.addView(fitMoney(tvW(count + (count == 1 ? " lançamento" : " lançamentos"),
                        12.5f, MUTED, 500), 12.5f));
                r.addView(mid, weightLp());
                LinearLayout vals = col();
                vals.setLayoutParams(lp(dp(148), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView outV = fitMoney(num(tvW(signedMoney(sumFiltered(false, rangeFrom, rangeTo, null, pr.id), false), 15.5f,
                        signedColor(sumFiltered(false, rangeFrom, rangeTo, null, pr.id), false), 700)), 15.5f);
                outV.setGravity(Gravity.END);
                vals.addView(outV, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(vals, 2);
                TextView inV = fitMoney(num(tvW("entrou " + money(sumFiltered(true, rangeFrom, rangeTo, null, pr.id)), 12.5f,
                        sumFiltered(true, rangeFrom, rangeTo, null, pr.id) == 0 ? INK : GREEN, 600)), 12.5f);
                inV.setGravity(Gravity.END);
                vals.addView(inV, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                r.addView(vals);
                block.addView(r);
                addSpace(block, 10);
                LinearLayout barBg = row();
                barBg.setBackground(rounded(MINT_SOFT, 999));
                View fill = new View(this);
                fill.setBackground(rounded(PROFILE_COLORS[pr.colorIdx % PROFILE_COLORS.length], 999));
                float f = barFrac(sumFiltered(false, rangeFrom, rangeTo, null, pr.id) / (float) maxOut);
                barBg.addView(fill, new LinearLayout.LayoutParams(0, dp(7), f));
                barBg.addView(new View(this), new LinearLayout.LayoutParams(0, dp(7), 1f - f));
                block.addView(barBg);
                final Profile personTap = pr;
                pressEffect(block);
                block.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openPersonDetail(personTap, rangeFrom, rangeTo, rangeLabel); }
                });
                people.addView(block);
            }
            statsDynamic.addView(people);
            addSpace(statsDynamic, 34);
        }

        // fixos vs variáveis
        {
            long fixedPaid = 0;
            for (Tx t : txs) {
                if (!t.income && t.ts >= rangeFrom && t.ts < rangeTo && t.kind == TxKind.FIXED) fixedPaid += t.cents;
            }
            long variable = Math.max(0, out - fixedPaid);
            statsDynamic.addView(sectionHeading("Fixos x variáveis"));
            addSpace(statsDynamic, 12);
            if (out == 0) {
                statsDynamic.addView(tvW("Sem gastos em " + rangeLabel + " para comparar.", 13.5f, MUTED, 500));
            } else {
                int pctFixed = (int) Math.round(fixedPaid * 100.0 / out);
                LinearLayout bar = row();
                bar.setBackground(rounded(MINT_SOFT, 999));
                View fFill = new View(this);
                fFill.setBackground(rounded(PRIMARY, 999));
                float ff = barFrac(fixedPaid / (float) out);
                bar.addView(fFill, new LinearLayout.LayoutParams(0, dp(14), ff));
                View vFill = new View(this);
                vFill.setBackground(rounded(ACCENT, 999));
                bar.addView(vFill, new LinearLayout.LayoutParams(0, dp(14), 1f - ff));
                pressEffect(bar);
                bar.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openFixedVarDetail(rangeFrom, rangeTo, rangeLabel); }
                });
                statsDynamic.addView(bar);
                addSpace(statsDynamic, 12);
                statsDynamic.addView(divider());
                statsDynamic.addView(statLine("Fixos pagos (" + pctFixed + "%)", money(fixedPaid), INK));
                statsDynamic.addView(divider());
                statsDynamic.addView(statLine("Variáveis (" + (100 - pctFixed) + "%)", money(variable), INK));
                statsDynamic.addView(divider());
                if (!fixedCosts.isEmpty()) {
                    addSpace(statsDynamic, 8);
                    statsDynamic.addView(statLine("Total fixo do mês", money(fixedMonthlyTotal()), MUTED));
                }
            }
        }

        addTimeAnalyses();
        features().statsSection(statsDynamic);
    }


    // ---------- gráficos tocáveis: detalhe de perto ----------
    /** Barras por dia da semana (média por dia), tocáveis. */
    class WeekdayView extends View {
        long[] avgs;
        int selected = -1;
        WeekdayTap tap;
        float progress = 0f;
        WeekdayView(Context ctx, long[] avgs) {
            super(ctx);
            this.avgs = avgs;
        }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(MeasureSpec.getSize(wSpec), dp(168));
        }
        void animateIn() {
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(850);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator anim) {
                    progress = (Float) anim.getAnimatedValue();
                    invalidate();
                }
            });
            running.add(a);
            a.start();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP && tap != null) {
                float slot = getWidth() / 7f;
                int idx = Math.max(0, Math.min(6, (int) (e.getX() / slot)));
                selected = idx;
                invalidate();
                tap.onTap(idx);
                return true;
            }
            return true;
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            long max = 1;
            int maxI = 0;
            for (int i = 0; i < 7; i++) {
                if (avgs[i] > max) { max = avgs[i]; }
                if (avgs[i] > avgs[maxI]) maxI = i;
            }
            float baseY = getHeight() - dp(26);
            float topY = dp(24);
            float slot = getWidth() / 7f;
            float barW = Math.min(dp(26), slot * 0.52f);
            Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
            Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG);
            lab.setColor(MUTED);
            lab.setTextSize(dp(11.5f));
            lab.setTypeface(fontSemi);
            lab.setTextAlign(Paint.Align.CENTER);
            Paint val = new Paint(Paint.ANTI_ALIAS_FLAG);
            val.setColor(INK);
            val.setTextSize(dp(10.5f));
            val.setTypeface(fontSemi);
            val.setTextAlign(Paint.Align.CENTER);
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(HAIRLINE);
            line.setStrokeWidth(Math.max(1f, dp(1) / 2f));
            canvas.drawLine(0, baseY, getWidth(), baseY, line);
            for (int i = 0; i < 7; i++) {
                float cx = slot * i + slot / 2f;
                if (i == selected) {
                    Paint hl = new Paint(Paint.ANTI_ALIAS_FLAG);
                    hl.setColor(MINT_SOFT);
                    canvas.drawRoundRect(new RectF(slot * i + dp(2), dp(2), slot * (i + 1) - dp(2), baseY), dp(10), dp(10), hl);
                }
                float h = (baseY - topY) * avgs[i] / (float) max * progress;
                bar.setColor(i == maxI ? RED : (darkTheme ? Color.rgb(96, 180, 158) : PRIMARY));
                if (h > 0) {
                    canvas.drawRoundRect(new RectF(cx - barW / 2f, baseY - h, cx + barW / 2f, baseY),
                            dp(6), dp(6), bar);
                }
                if (avgs[i] > 0) {
                    canvas.drawText(shortMoney(avgs[i]), cx, baseY - h - dp(6), val);
                }
                lab.setColor(i == maxI ? RED : MUTED);
                canvas.drawText(WEEKDAY_SHORT[i], cx, getHeight() - dp(6), lab);
            }
        }
    }

    String shortMoney(long cents) {
        if (cents >= 100000) return "R$ " + String.format(new Locale("pt", "BR"), "%.1fk", cents / 100000.0);
        return "R$ " + (cents / 100);
    }

    /** Tela de detalhe sobre a casca (categoria, mês, pessoa, dia...). */
    void openDetail(String title, String sub, LinearLayout content) {
        LinearLayout c = col();
        c.addView(overlayHeader(title, sub));
        c.addView(content);
        LinearLayout panel = col();
        panel.addView(overlayScroll(c), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        openOverlay(panel);
    }

    LinearLayout detailTxList(List<Tx> list, int limit) {
        LinearLayout group = flatGroup();
        if (list.isEmpty()) {
            group.addView(tvW("Nenhum lançamento aqui.", 14, MUTED, 500));
            return group;
        }
        int n = Math.min(limit, list.size());
        for (int i = 0; i < n; i++) {
            if (i > 0) group.addView(divider());
            group.addView(txRow(list.get(i), true));
        }
        if (list.size() > n) {
            group.addView(divider());
            TextView more = tvW("e mais " + (list.size() - n) + " lançamentos no Extrato",
                    13, MUTED, 500);
            more.setPadding(0, dp(12), 0, dp(12));
            group.addView(more);
        }
        return group;
    }

    List<Tx> txsInRange(long from, long to, String cat, String profileId, Boolean income) {
        List<Tx> out = new ArrayList<Tx>();
        for (Tx t : txs) {
            if (t.ts < from || t.ts >= to) continue;
            if (cat != null && !cat.equals(t.cat)) continue;
            if (profileId != null && !profileId.equals(t.profileId)) continue;
            if (income != null && t.income != income.booleanValue()) continue;
            if (!countable(t) && t.kind != TxKind.BOX) continue;
            out.add(t);
        }
        return out;
    }

    void openCategoryDetail(final String cat, long from, long to, String rangeLabel) {
        List<Tx> list = txsInRange(from, to, cat, null, false);
        long total = 0;
        Tx biggest = null;
        for (Tx t : list) {
            total += t.cents;
            if (biggest == null || t.cents > biggest.cents) biggest = t;
        }
        long allOut = sumRange(false, from, to);
        int pct = allOut > 0 ? (int) Math.round(total * 100.0 / allOut) : 0;
        LinearLayout c = col();
        c.addView(eyebrow("Total em " + rangeLabel, MUTED));
        addSpace(c, 8);
        c.addView(fitMoney(num(tvW(money(total), 40, PRIMARY, 800)), 40));
        addSpace(c, 6);
        c.addView(tvW(pct + "% de todos os gastos do período", 14, MUTED, 500));
        addSpace(c, 26);
        c.addView(divider());
        c.addView(statLine("Lançamentos", String.valueOf(list.size()), INK));
        c.addView(divider());
        c.addView(statLine("Média por lançamento",
                list.isEmpty() ? money(0) : money(total / list.size()), INK));
        c.addView(divider());
        if (biggest != null) {
            c.addView(statLine("Maior lançamento", money(biggest.cents),
                    biggest.cents == 0 ? INK : RED));
            c.addView(divider());
            c.addView(tvW("“" + biggest.desc + "” em " + dateStr(biggest.ts)
                    + ", por " + authorName(biggest) + ".", 13, MUTED, 500));
            addSpace(c, 8);
        }
        // evolução mensal da categoria (6 meses)
        addSpace(c, 18);
        c.addView(sectionHeading("Evolução da categoria"));
        addSpace(c, 14);
        long[] ins = new long[6];
        long[] outs = new long[6];
        String[] labels = new String[6];
        int[] ys = new int[6];
        int[] ms = new int[6];
        String[] monthNames = {"jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez"};
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.add(Calendar.MONTH, -5);
        for (int i = 0; i < 6; i++) {
            int y = cal.get(Calendar.YEAR), m = cal.get(Calendar.MONTH);
            Calendar end = (Calendar) cal.clone();
            end.add(Calendar.MONTH, 1);
            outs[i] = sumFiltered(false, cal.getTimeInMillis(), end.getTimeInMillis(), cat, null);
            labels[i] = monthNames[m];
            ys[i] = y;
            ms[i] = m;
            cal.add(Calendar.MONTH, 1);
        }
        MonthsView mv = new MonthsView(this, ins, outs, labels);
        mv.years = ys;
        mv.months = ms;
        mv.tap = new MonthTap() {
            public void onTap(int year, int month) { openMonthDetail(year, month); }
        };
        c.addView(mv, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mv.animateIn();
        // por pessoa
        if (profiles.size() > 1) {
            addSpace(c, 26);
            c.addView(sectionHeading("Por pessoa"));
            addSpace(c, 10);
            LinearLayout people = flatGroup();
            boolean firstP = true;
            for (Profile pr : profiles) {
                long v = sumFiltered(false, from, to, cat, pr.id);
                if (!firstP) people.addView(divider());
                firstP = false;
                LinearLayout r = row();
                r.setPadding(0, dp(12), 0, dp(12));
                r.addView(avatarView(pr, 40));
                TextView nm = tvW(pr.name, 15, INK, 600);
                nm.setPadding(dp(12), 0, dp(8), 0);
                r.addView(nm, weightLp());
                r.addView(num(tvW(money(v), 15, INK, 700)));
                people.addView(r);
            }
            c.addView(people);
        }
        addSpace(c, 26);
        c.addView(sectionHeading("Lançamentos"));
        addSpace(c, 12);
        c.addView(detailTxList(list, 30));
        openDetail(cat, "Detalhe da categoria • " + rangeLabel, c);
    }

    void openMonthDetail(int year, int month) {
        Calendar start = Calendar.getInstance(PluggyImport.TZ_BR);
        start.set(Calendar.YEAR, year);
        start.set(Calendar.MONTH, month);
        start.set(Calendar.DAY_OF_MONTH, 1);
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        Calendar end = (Calendar) start.clone();
        end.add(Calendar.MONTH, 1);
        long from = start.getTimeInMillis(), to = end.getTimeInMillis();
        long in = sumRange(true, from, to);
        long out = sumRange(false, from, to);
        String label = monthLabelOfKey(year * 12 + month);
        LinearLayout c = col();
        c.addView(eyebrow("Sobrou no mês", MUTED));
        addSpace(c, 8);
        c.addView(fitMoney(num(tvW(money(in - out), 40,
                in - out < 0 ? RED : (in - out == 0 ? INK : PRIMARY), 800)), 40));
        addSpace(c, 26);
        c.addView(divider());
        c.addView(statLineSigned("Entradas", in, true));
        c.addView(divider());
        c.addView(statLineSigned("Gastos", out, false));
        c.addView(divider());
        int days = start.getActualMaximum(Calendar.DAY_OF_MONTH);
        c.addView(statLine("Média por dia", money(out / days), INK));
        c.addView(divider());
        Map<String, Long> byCat = byCatRange(from, to);
        if (!byCat.isEmpty()) {
            addSpace(c, 26);
            c.addView(sectionHeading("Categorias do mês"));
            addSpace(c, 16);
            final ChartView chart = new ChartView(this, byCat);
            chart.tap = new CatTap() {
                public void onTap(String cat) { openCategoryDetail(cat, from, to, label); }
            };
            c.addView(chart, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            chart.animateIn();
        }
        if (profiles.size() > 1) {
            addSpace(c, 26);
            c.addView(sectionHeading("Por pessoa"));
            addSpace(c, 10);
            LinearLayout people = flatGroup();
            boolean firstP = true;
            for (final Profile pr : profiles) {
                if (!firstP) people.addView(divider());
                firstP = false;
                LinearLayout r = row();
                r.setPadding(0, dp(12), 0, dp(12));
                r.addView(avatarView(pr, 40));
                LinearLayout mid = col();
                mid.setPadding(dp(12), 0, dp(8), 0);
                mid.addView(tvW(pr.name, 15, INK, 700));
                addSpace(mid, 2);
                long prIn = sumFiltered(true, from, to, null, pr.id);
                mid.addView(fitMoney(num(tvW("entrou " + money(prIn), 12.5f,
                        prIn == 0 ? INK : MUTED, 500)), 12.5f));
                r.addView(mid, weightLp());
                long prOut = sumFiltered(false, from, to, null, pr.id);
                TextView prOutV = fitMoney(num(tvW(signedMoney(prOut, false), 15,
                        signedColor(prOut, false), 700)), 15);
                prOutV.setGravity(Gravity.END);
                r.addView(prOutV, lp(dp(140), ViewGroup.LayoutParams.WRAP_CONTENT));
                pressEffect(r);
                r.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openPersonDetail(pr, from, to, label); }
                });
                people.addView(r);
            }
            c.addView(people);
        }
        addSpace(c, 26);
        c.addView(sectionHeading("Lançamentos do mês"));
        addSpace(c, 12);
        c.addView(detailTxList(txsInRange(from, to, null, null, null), 30));
        openDetail(label.substring(0, 1).toUpperCase(new Locale("pt", "BR")) + label.substring(1),
                "Detalhe do mês", c);
    }

    void openPersonDetail(final Profile pr, long from, long to, String rangeLabel) {
        long in = sumFiltered(true, from, to, null, pr.id);
        long out = sumFiltered(false, from, to, null, pr.id);
        List<Tx> list = txsInRange(from, to, null, pr.id, null);
        LinearLayout c = col();
        LinearLayout head = row();
        head.addView(avatarView(pr, 56));
        LinearLayout mid = col();
        mid.setPadding(dp(14), 0, 0, 0);
        mid.addView(tvW(pr.name, 22, INK, 800));
        addSpace(mid, 3);
        mid.addView(tvW(list.size() + (list.size() == 1 ? " lançamento" : " lançamentos")
                + " em " + rangeLabel, 13, MUTED, 500));
        head.addView(mid, weightLp());
        c.addView(head);
        addSpace(c, 26);
        c.addView(divider());
        c.addView(statLineSigned("Entradas", in, true));
        c.addView(divider());
        c.addView(statLineSigned("Gastos", out, false));
        c.addView(divider());
        c.addView(statLine("Saldo do período", money(in - out),
                in - out < 0 ? RED : (in - out == 0 ? INK : PRIMARY)));
        c.addView(divider());
        Map<String, Long> byCat = new HashMap<String, Long>();
        for (Tx t : list) {
            if (t.income) continue;
            Long v = byCat.get(t.cat);
            byCat.put(t.cat, (v == null ? 0 : v) + t.cents);
        }
        if (!byCat.isEmpty()) {
            List<Map.Entry<String, Long>> sorted = new ArrayList<Map.Entry<String, Long>>(byCat.entrySet());
            Collections.sort(sorted, new Comparator<Map.Entry<String, Long>>() {
                public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                    return b.getValue().compareTo(a.getValue());
                }
            });
            Map<String, Long> ordered = new LinkedHashMap<String, Long>();
            for (Map.Entry<String, Long> e : sorted) ordered.put(e.getKey(), e.getValue());
            addSpace(c, 26);
            c.addView(sectionHeading("Onde " + pr.name + " gastou"));
            addSpace(c, 16);
            ChartView chart = new ChartView(this, ordered);
            chart.tap = new CatTap() {
                public void onTap(String cat) { openCategoryDetail(cat, from, to, rangeLabel); }
            };
            c.addView(chart, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            chart.animateIn();
        }
        addSpace(c, 26);
        c.addView(sectionHeading("Lançamentos"));
        addSpace(c, 12);
        c.addView(detailTxList(list, 30));
        openDetail(pr.name, "Detalhe da pessoa • " + rangeLabel, c);
    }

    void openFixedVarDetail(long from, long to, String rangeLabel) {
        List<Tx> fixed = new ArrayList<Tx>();
        List<Tx> variable = new ArrayList<Tx>();
        long fixedTotal = 0, varTotal = 0;
        for (Tx t : txsInRange(from, to, null, null, false)) {
            if (t.kind == TxKind.FIXED) { fixed.add(t); fixedTotal += t.cents; }
            else { variable.add(t); varTotal += t.cents; }
        }
        LinearLayout c = col();
        c.addView(divider());
        c.addView(statLine("Fixos pagos", money(fixedTotal), PRIMARY));
        c.addView(divider());
        c.addView(statLine("Variáveis", money(varTotal), INK));
        c.addView(divider());
        c.addView(statLine("Total fixo do mês", money(fixedMonthlyTotal()), MUTED));
        c.addView(divider());
        addSpace(c, 26);
        c.addView(sectionHeading("Fixos pagos"));
        addSpace(c, 12);
        c.addView(detailTxList(fixed, 30));
        addSpace(c, 26);
        c.addView(sectionHeading("Variáveis"));
        addSpace(c, 12);
        c.addView(detailTxList(variable, 30));
        openDetail("Fixos x variáveis", "Detalhe • " + rangeLabel, c);
    }

    void openDayDetail(long dayTs) {
        Calendar start = Calendar.getInstance(PluggyImport.TZ_BR);
        start.setTimeInMillis(dayTs);
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        long from = start.getTimeInMillis();
        long to = from + 24L * 3600 * 1000;
        List<Tx> list = txsInRange(from, to, null, null, null);
        long in = sumRange(true, from, to);
        long out = sumRange(false, from, to);
        LinearLayout c = col();
        c.addView(divider());
        c.addView(statLineSigned("Entradas do dia", in, true));
        c.addView(divider());
        c.addView(statLineSigned("Gastos do dia", out, false));
        c.addView(divider());
        addSpace(c, 26);
        c.addView(sectionHeading("Lançamentos"));
        addSpace(c, 12);
        c.addView(detailTxList(list, 40));
        String dow = WEEKDAY_NAMES[(start.get(Calendar.DAY_OF_WEEK) + 5) % 7];
        openDetail(dateStr(from), dow.substring(0, 1).toUpperCase(new Locale("pt", "BR"))
                + dow.substring(1) + " • detalhe do dia", c);
    }

    void openWeekdayDetail(int idx) {
        long since = System.currentTimeMillis() - 90L * 24 * 3600 * 1000;
        long[][] st = weekdayStats(null, since);
        List<Tx> list = new ArrayList<Tx>();
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        for (Tx t : txs) {
            if (t.income || !countable(t) || t.ts < since) continue;
            cal.setTimeInMillis(t.ts);
            if ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 == idx) list.add(t);
        }
        LinearLayout c = col();
        c.addView(eyebrow("Média por " + WEEKDAY_SHORT[idx] + " (90 dias)", MUTED));
        addSpace(c, 8);
        c.addView(fitMoney(num(tvW(money(weekdayAvg(st, idx)), 40, PRIMARY, 800)), 40));
        addSpace(c, 26);
        c.addView(divider());
        c.addView(statLine("Total no período", money(st[0][idx]), INK));
        c.addView(divider());
        c.addView(statLine("Lançamentos", String.valueOf(st[2][idx]), INK));
        c.addView(divider());
        addSpace(c, 26);
        c.addView(sectionHeading("Gastos de " + WEEKDAY_NAMES[idx]));
        addSpace(c, 12);
        c.addView(detailTxList(list, 30));
        String name = WEEKDAY_NAMES[idx];
        openDetail(name.substring(0, 1).toUpperCase(new Locale("pt", "BR")) + name.substring(1),
                "Detalhe do dia da semana", c);
    }

    // ---------- análises de tempo na aba Estatísticas ----------
    void addTimeAnalyses() {
        long since90 = System.currentTimeMillis() - 90L * 24 * 3600 * 1000;
        long[][] st = weekdayStats(null, since90);
        long total90 = 0;
        for (long v : st[0]) total90 += v;

        addSpace(statsDynamic, 34);
        statsDynamic.addView(sectionHeading("Seu ritmo na semana"));
        addSpace(statsDynamic, 6);
        statsDynamic.addView(tvW("Média de gasto por dia da semana, últimos 90 dias • toque para detalhar",
                13.5f, MUTED, 500));
        addSpace(statsDynamic, 12);
        if (total90 == 0) {
            statsDynamic.addView(tvW("Sem gastos recentes para ler o padrão da semana.", 13.5f, MUTED, 500));
        } else {
            long[] avgs = new long[7];
            int maxI = 0, minI = 0;
            for (int i = 0; i < 7; i++) {
                avgs[i] = weekdayAvg(st, i);
                if (avgs[i] > avgs[maxI]) maxI = i;
                if (avgs[i] < avgs[minI]) minI = i;
            }
            WeekdayView wv = new WeekdayView(this, avgs);
            wv.tap = new WeekdayTap() {
                public void onTap(int idx) { openWeekdayDetail(idx); }
            };
            statsDynamic.addView(wv, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            wv.animateIn();
            addSpace(statsDynamic, 10);
            TextView reading = tvW("Dia mais caro: " + WEEKDAY_NAMES[maxI] + " (média de "
                    + money(avgs[maxI]) + "). Mais econômico: " + WEEKDAY_NAMES[minI]
                    + " (" + money(avgs[minI]) + ").", 13.5f, MUTED, 500);
            reading.setLineSpacing(dp(3), 1f);
            statsDynamic.addView(reading);
            TextView shop = tvW(bestShoppingAnswer(), 13.5f, MUTED, 500);
            shop.setLineSpacing(dp(3), 1f);
            addSpace(statsDynamic, 8);
            statsDynamic.addView(shop);
        }

        // semanas do mês atual
        addSpace(statsDynamic, 34);
        statsDynamic.addView(sectionHeading("Semanas deste mês"));
        addSpace(statsDynamic, 14);
        {
            long[] weeks = new long[5];
            Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
            int curM = cal.get(Calendar.MONTH), curY = cal.get(Calendar.YEAR);
            for (Tx t : txs) {
                if (t.income || !countable(t)) continue;
                cal.setTimeInMillis(t.ts);
                if (cal.get(Calendar.MONTH) != curM || cal.get(Calendar.YEAR) != curY) continue;
                weeks[Math.min(4, (cal.get(Calendar.DAY_OF_MONTH) - 1) / 7)] += t.cents;
            }
            long maxW = 1;
            for (long v : weeks) maxW = Math.max(maxW, v);
            LinearLayout group = flatGroup();
            boolean firstW = true;
            for (int i = 0; i < 5; i++) {
                if (weeks[i] == 0 && i > 0) continue;
                if (!firstW) group.addView(divider());
                firstW = false;
                LinearLayout block = col();
                block.setPadding(0, dp(12), 0, dp(12));
                LinearLayout r = row();
                r.addView(tvW((i + 1) + "ª semana", 14.5f, INK, 600), weightLp());
                r.addView(num(tvW(money(weeks[i]), 14.5f, INK, 700)));
                block.addView(r);
                addSpace(block, 9);
                LinearLayout barBg = row();
                barBg.setBackground(rounded(MINT_SOFT, 999));
                View fill = new View(this);
                fill.setBackground(rounded(PRIMARY, 999));
                float f = barFrac(weeks[i] / (float) maxW);
                barBg.addView(fill, new LinearLayout.LayoutParams(0, dp(7), f));
                barBg.addView(new View(this), new LinearLayout.LayoutParams(0, dp(7), 1f - f));
                block.addView(barBg);
                group.addView(block);
            }
            statsDynamic.addView(group);
        }

        // calendário do mês (heatmap tocável)
        addSpace(statsDynamic, 34);
        statsDynamic.addView(sectionHeading("Calendário do mês"));
        addSpace(statsDynamic, 6);
        statsDynamic.addView(tvW("Quanto mais forte a cor, mais gastou no dia • toque num dia",
                13.5f, MUTED, 500));
        addSpace(statsDynamic, 14);
        statsDynamic.addView(buildHeatmap());

        // recordes e sequência
        addSpace(statsDynamic, 34);
        statsDynamic.addView(sectionHeading("Recordes"));
        addSpace(statsDynamic, 10);
        LinearLayout rec = flatGroup();
        java.util.TreeMap<Integer, long[]> hist = monthHistory();
        boolean firstR = true;
        if (!hist.isEmpty()) {
            int worstKey = -1, bestKey = -1;
            long worst = -1, bestLeft = Long.MIN_VALUE;
            for (Map.Entry<Integer, long[]> e : hist.entrySet()) {
                if (e.getValue()[1] > worst) { worst = e.getValue()[1]; worstKey = e.getKey(); }
                long left = e.getValue()[0] - e.getValue()[1];
                if (left > bestLeft) { bestLeft = left; bestKey = e.getKey(); }
            }
            final int wk = worstKey, bk = bestKey;
            LinearLayout r1 = row();
            r1.setPadding(0, dp(13), 0, dp(13));
            LinearLayout m1 = col();
            m1.addView(tvW("Mês que mais gastou", 14.5f, INK, 600));
            addSpace(m1, 2);
            m1.addView(tvW(monthLabelOfKey(wk), 12.5f, MUTED, 500));
            r1.addView(m1, weightLp());
            r1.addView(fitMoney(num(tvW(money(worst), 15, worst == 0 ? INK : RED, 700)), 15));
            pressEffect(r1);
            r1.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openMonthDetail(wk / 12, wk % 12); }
            });
            rec.addView(r1);
            firstR = false;
            rec.addView(divider());
            LinearLayout r2 = row();
            r2.setPadding(0, dp(13), 0, dp(13));
            LinearLayout m2 = col();
            m2.addView(tvW("Mês que mais sobrou", 14.5f, INK, 600));
            addSpace(m2, 2);
            m2.addView(tvW(monthLabelOfKey(bk), 12.5f, MUTED, 500));
            r2.addView(m2, weightLp());
            r2.addView(fitMoney(num(tvW(money(bestLeft), 15,
                    bestLeft == 0 ? INK : (bestLeft < 0 ? RED : GREEN), 700)), 15));
            pressEffect(r2);
            r2.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openMonthDetail(bk / 12, bk % 12); }
            });
            rec.addView(r2);
        }
        Tx biggest = null;
        for (Tx t : txs) {
            if (!t.income && countable(t) && (biggest == null || t.cents > biggest.cents)) biggest = t;
        }
        if (biggest != null) {
            if (!firstR) rec.addView(divider());
            firstR = false;
            LinearLayout r = row();
            r.setPadding(0, dp(13), 0, dp(13));
            LinearLayout m = col();
            m.addView(tvW("Maior gasto único", 14.5f, INK, 600));
            addSpace(m, 2);
            m.addView(tvW(biggest.desc + " • " + dateStr(biggest.ts), 12.5f, MUTED, 500));
            r.addView(m, weightLp());
            r.addView(fitMoney(num(tvW(money(biggest.cents), 15,
                    biggest.cents == 0 ? INK : RED, 700)), 15));
            rec.addView(r);
        }
        int[] streaks = noSpendStreaks();
        if (!firstR) rec.addView(divider());
        LinearLayout rs = row();
        rs.setPadding(0, dp(13), 0, dp(13));
        LinearLayout ms = col();
        ms.addView(tvW("Dias sem gastar", 14.5f, INK, 600));
        addSpace(ms, 2);
        ms.addView(tvW("sequência atual " + streaks[0] + " • recorde " + streaks[1]
                + " • " + streaks[2] + " dias zerados no mês", 12.5f, MUTED, 500));
        rs.addView(ms, weightLp());
        rs.addView(num(tvW(streaks[0] + (streaks[0] == 1 ? " dia" : " dias"), 15, PRIMARY, 700)));
        rec.addView(rs);
        statsDynamic.addView(rec);
    }

    /** Heatmap do mês atual: intensidade = gasto do dia; toque abre o dia. */
    View buildHeatmap() {
        LinearLayout wrap = col();
        wrap.setBackground(rounded(CARD, 20));
        wrap.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout head = row();
        for (int i = 0; i < 7; i++) {
            TextView h = tvW(WEEKDAY_SHORT[i], 11, MUTED, 700);
            h.setGravity(Gravity.CENTER);
            head.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        wrap.addView(head);
        addSpace(wrap, 8);
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        int year = cal.get(Calendar.YEAR), month = cal.get(Calendar.MONTH);
        int today = cal.get(Calendar.DAY_OF_MONTH);
        int daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
        long[] dayTotals = new long[daysInMonth + 1];
        long maxDay = 1;
        Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
        for (Tx t : txs) {
            if (t.income || !countable(t)) continue;
            c.setTimeInMillis(t.ts);
            if (c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month) {
                dayTotals[c.get(Calendar.DAY_OF_MONTH)] += t.cents;
                maxDay = Math.max(maxDay, dayTotals[c.get(Calendar.DAY_OF_MONTH)]);
            }
        }
        Calendar first = Calendar.getInstance(PluggyImport.TZ_BR);
        first.set(Calendar.DAY_OF_MONTH, 1);
        int offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7; // seg=0
        int cells = offset + daysInMonth;
        int rows = (cells + 6) / 7;
        for (int r = 0; r < rows; r++) {
            LinearLayout rowL = row();
            for (int colI = 0; colI < 7; colI++) {
                int dayNum = r * 7 + colI - offset + 1;
                FrameLayout cell = new FrameLayout(this);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(44), 1f);
                cp.setMargins(dp(2), dp(2), dp(2), dp(2));
                cell.setLayoutParams(cp);
                if (dayNum >= 1 && dayNum <= daysInMonth) {
                    float intensity = dayTotals[dayNum] / (float) maxDay;
                    int bg;
                    if (dayTotals[dayNum] == 0) bg = TONAL_SOFT;
                    else {
                        int alpha = (int) (50 + 205 * intensity);
                        bg = Color.argb(alpha, Color.red(PRIMARY), Color.green(PRIMARY), Color.blue(PRIMARY));
                    }
                    cell.setBackground(rounded(bg, 12));
                    TextView num = tvW(String.valueOf(dayNum), 13,
                            intensity > 0.55f ? Color.WHITE : (dayNum > today ? MUTED : INK),
                            dayNum == today ? 800 : 600);
                    num.setGravity(Gravity.CENTER);
                    FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                    cell.addView(num, np);
                    final Calendar dayCal = Calendar.getInstance(PluggyImport.TZ_BR);
                    dayCal.set(Calendar.YEAR, year);
                    dayCal.set(Calendar.MONTH, month);
                    dayCal.set(Calendar.DAY_OF_MONTH, dayNum);
                    pressEffect(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) { openDayDetail(dayCal.getTimeInMillis()); }
                    });
                }
                rowL.addView(cell);
            }
            wrap.addView(rowL);
        }
        return wrap;
    }

    List<String> buildInsights(Map<String, Long> byCat, long in, long out) {
        List<String> list = new ArrayList<String>();
        if (!byCat.isEmpty() && out > 0) {
            Map.Entry<String, Long> top = byCat.entrySet().iterator().next();
            int pct = (int) Math.round(top.getValue() * 100.0 / out);
            list.add(top.getKey() + " é onde mais sai dinheiro: " + money(top.getValue())
                    + ", " + pct + "% dos gastos do mês.");
            long cut = Math.round(top.getValue() * 0.20);
            if (cut >= 500) {
                list.add("Se reduzir " + top.getKey() + " em 20%, sobram " + money(cut) + " a mais no mês.");
            }
        }
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.add(Calendar.MONTH, -1);
        long prevOut = totalForMonth(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), false);
        if (prevOut > 0 && out > 0) {
            long diff = out - prevOut;
            if (Math.abs(diff) >= 1000) {
                list.add(diff > 0
                        ? "Vocês gastaram " + money(diff) + " a mais que no mês passado até aqui."
                        : "Vocês gastaram " + money(-diff) + " a menos que no mês passado. Bom caminho.");
            }
            Map<String, Long> prevByCat = outByCatForMonth(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH));
            String grewCat = null;
            long grewBy = 0;
            for (Map.Entry<String, Long> e : byCat.entrySet()) {
                Long prev = prevByCat.get(e.getKey());
                long d = e.getValue() - (prev == null ? 0 : prev);
                if (d > grewBy) { grewBy = d; grewCat = e.getKey(); }
            }
            if (grewCat != null && grewBy >= 3000) {
                list.add(grewCat + " foi a categoria que mais cresceu: +" + money(grewBy) + " vs. mês passado.");
            }
        }
        if (profiles.size() > 1 && out > 0) {
            Profile top = null;
            long topVal = -1;
            for (Profile pr : profiles) {
                long v = monthOutOf(pr.id);
                if (v > topVal) { topVal = v; top = pr; }
            }
            if (top != null && topVal > 0) {
                list.add(top.name + " foi quem mais gastou no mês: " + money(topVal) + ".");
            }
        }
        if (in > 0 && out > in) {
            list.add("Atenção: os gastos passaram as entradas em " + money(out - in) + " neste mês.");
        }
        // leitura de tempo: dia da semana e sequência sem gastar
        {
            long since90 = System.currentTimeMillis() - 90L * 24 * 3600 * 1000;
            long[][] st = weekdayStats(null, since90);
            long tot = 0;
            for (long v : st[0]) tot += v;
            if (tot > 0) {
                int maxI = 0;
                for (int i = 1; i < 7; i++) if (weekdayAvg(st, i) > weekdayAvg(st, maxI)) maxI = i;
                list.add("Seu dia mais caro é " + WEEKDAY_NAMES[maxI] + ", média de "
                        + money(weekdayAvg(st, maxI)) + " por " + WEEKDAY_SHORT[maxI] + ".");
            }
            int[] streaks = noSpendStreaks();
            if (streaks[0] >= 2) {
                list.add("Você está há " + streaks[0] + " dias sem gastar. Recorde: "
                        + streaks[1] + " dias.");
            }
        }
        return list;
    }

    View statLine(String label, String value, int color) {
        LinearLayout r = row();
        r.setPadding(0, dp(14), 0, dp(14));
        r.setMinimumHeight(dp(48));
        TextView lab = fitMoney(tvW(label, 14.5f, MUTED, 500), 14.5f);
        lab.setPadding(0, 0, dp(12), 0);
        r.addView(lab, weightLp());
        TextView val = fitMoney(num(tvW(value, 16, color, 700)), 16);
        val.setGravity(Gravity.END);
        r.addView(val, lp(dp(156), ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    /** v18: linha de estatística com sinal — zero neutro, sem +/− e sem cor. */
    View statLineSigned(String label, long cents, boolean income) {
        return statLine(label, signedMoney(cents, income), signedColor(cents, income));
    }

    // ---------- Assistente (conversa viva, só acrescenta bolhas) ----------
    // ---------- assistente: mini modelo local (AssistantBrain) ----------
    AssistantBrain brain;
    GenerativeBrain generativeBrain;
    BiboIntentEngine biboIntents;
    BiboUnified unifiedBrain;
    BiboPrototypes prototypes;
    String prototypesProfileId = null;
    BiboFrame.Frame lastFrame = null;
    IntentKind lastIntent = null;
    String lastIntentName = ""; // nome bruto só p/ expansão/rótulo
    AssistantBrain.Entities lastEntities = null;
    // v13: autonomia — anti-repetição, clarificação, aprendizado pessoal
    String lastQuestion = null;
    String lastAssistantAnswer = null;
    IntentKind forcedIntent = null;
    String pendingClarifyQuestion = null;
    List<IntentKind> pendingClarifyIntents = null;
    // v15: oferta feita pelo assistente aguardando confirmação ("Quer que eu
    // monte um plano...?" -> "Sim" executa o plano, nunca encerra genérico)
    OfferKind pendingOffer = null;
    // 1.0.1: contexto comparativo (família/direção/métrica da última
    // pergunta) para continuações como "e quem gastou menos?" e
    // "e o contrário?" responderem o que foi perguntado.
    ComparativeFamily lastCompFamily = ComparativeFamily.NONE;
    int lastCompDir = ComparativeBrain.NONE;
    boolean lastCompIncome = false;

    AssistantBrain brain() {
        if (brain == null) {
            brain = new AssistantBrain(getAssets());
            brain.restorePersonal(prefs.getString("personal_learning", ""));
        }
        return brain;
    }

    GenerativeBrain generative() {
        if (generativeBrain == null) generativeBrain = new GenerativeBrain(getAssets());
        return generativeBrain;
    }

    BiboIntentEngine biboIntents() {
        if (biboIntents == null) biboIntents = new BiboIntentEngine(getAssets());
        return biboIntents;
    }

    /** 1.9.0: classificador unificado (269 intenções + fora de domínio). */
    BiboUnified unified() {
        if (unifiedBrain == null) unifiedBrain = new BiboUnified(getAssets());
        return unifiedBrain;
    }

    /** Protótipos pessoais isolados por perfil, reversíveis no Perfil. */
    BiboPrototypes prototypes() {
        String pid = activeProfile().id;
        if (prototypes == null || !pid.equals(prototypesProfileId)) {
            prototypes = new BiboPrototypes();
            prototypes.restore(prefs.getString("bibo_prototypes_" + pid, ""));
            prototypesProfileId = pid;
        }
        return prototypes;
    }

    void learnPrototype(String text, String intentName, String origin) {
        try {
            BiboUnified u = unified();
            if (!u.loaded || intentName == null || intentName.isEmpty()) return;
            prototypes().learn(intentName, u.embed(text), origin,
                    System.currentTimeMillis());
            prefs.edit().putString("bibo_prototypes_" + activeProfile().id,
                    prototypes().serialize()).apply();
        } catch (Exception ignored) { }
    }

    /**
     * 1.5.0: segundo cérebro de intenções do Bibo. Só responde quando a
     * classificação nova está confiante e com margem, para nunca roubar
     * pergunta que o caminho antigo já respondia certo. Números vêm de
     * BiboPowers/BiboCalc sobre os dados reais, nunca do modelo.
     */
    String expansionAnswer(String q, String norm) {
        BiboIntentEngine.Intent hit = biboIntents().classify(q);
        // 1.9.0: arbitragem conjunta calibrada. O classificador
        // unificado enxerga todas as intenções no mesmo espaço e
        // decide; o segundo cérebro só responde com concordância ou
        // evidência forte, nunca mais por ordem de execução. Scores
        // de modelos diferentes não são comparados sem calibração:
        // o unificado fala em probabilidade calibrada, o motor antigo
        // em score/margem/cobertura/evidência positiva.
        BiboUnified.Result uni = null;
        try {
            if (unified().loaded) uni = unified().classify(q);
        } catch (Exception ignored) { }
        if (uni != null && uni.embedding != null) {
            double boost = prototypes().boostFor(uni.intent, uni.embedding);
            if (boost > 0) uni.probability =
                    Math.min(0.99, uni.probability + boost);
        }
        if (uni != null && uni.outOfDomain && uni.probability >= 0.55)
            return null; // fora de domínio: não rouba rota
        // Medido no dev: rota arbitrada com veto dos cérebros antigos
        // (89,6%) fica abaixo do unificado sozinho (93,9%). Com
        // probabilidade calibrada >= 0,55 o unificado é a decisão;
        // intenção histórica volta para o handler antigo, que ainda
        // pode discordar se estiver mais confiante que ele.
        if (uni != null && uni.probability >= 0.55) {
            BiboIntentEngine.Intent chosen = biboIntents().byName(uni.intent);
            if (chosen == null) return null;
            hit = chosen;
        } else {
            boolean agree = uni != null && hit != null
                    && uni.intent.equals(hit.name);
            boolean strongTemplate = hit != null && hit.score >= 1.2
                    && hit.margin >= 0.35 && hit.coverage >= 0.34;
            // wideMargin corrigido: margem larga com score negativo e
            // sem evidência positiva não aceita mais (era o roubo).
            boolean wideMargin = hit != null && hit.margin >= 3.0
                    && hit.coverage >= 0.5 && hit.positiveRatio >= 0.34;
            boolean calibratedAgree = agree && uni.probability >= 0.30;
            if (!strongTemplate && !wideMargin && !calibratedAgree)
                return null;
            if (uni != null && hit != null && !agree
                    && uni.probability >= 0.35)
                return null; // discordância moderada: não chutar
        }
        // 1.7.0: recorte do Pix só quando a pessoa fala Pix. Sem a
        // palavra, "quanto entrou/saiu" é o fluxo do mês inteiro.
        if ((hit.powerKey == PowerKey.PIX_ENTRADA
                || hit.powerKey == PowerKey.PIX_SAIDA)
                && !norm.contains("pix")) return null;
        // conceito x calculadora: número na pergunta pede conta,
        // "o que é" pede explicação.
        boolean hasNumber = q.matches(".*\\d.*");
        if (hit.handlerKind == HandlerKind.CALC && !hasNumber
                && (norm.startsWith("o que e") || norm.contains("conceito"))) return null;
        String ans = null;
        if (hit.handlerKind == HandlerKind.POWER) {
            ans = BiboPowers.answer(hit.powerKey, biboContext(), q);
        } else if (hit.handlerKind == HandlerKind.CALC) {
            ans = BiboCalc.answer(hit.calcKey, q);
        } else if (hit.answer != null && !hit.answer.isEmpty()) {
            ans = hit.answer;
            // educação/ajuda/social: resposta longa ganha respiro
            // depois da primeira frase, sem mudar uma palavra do texto.
            if (ans.length() > 180 && !ans.contains("\n")) {
                int cut = ans.indexOf(". ");
                if (cut > 30 && cut < ans.length() - 40) {
                    ans = ans.substring(0, cut + 1) + "\n\n"
                            + ans.substring(cut + 2);
                }
            }
        }
        if (ans == null) return null;
        lastIntent = IntentKind.fromKey(hit.name);
        lastIntentName = hit.name;
        return ans;
    }

    /**
     * 1.7.0: fluxo genérico do mês. "Quanto entrou?", "quanto saiu?"
     * e "quanto sobrou?" sem recorte respondem o mês inteiro, nunca o
     * Pix. Correção do print do Fernando na 1.6.0.
     */
    String flowAnswer(String q) {
        PowerKey flow = BiboPowers.genericFlow(q);
        if (flow == null) return null;
        BiboPowers.Context ctx = biboContext();
        ctx.accountsBalance = balance();
        String ans = BiboPowers.answer(flow, ctx, q);
        if (ans == null) return null;
        lastIntent = IntentKind.FLUXO_CAIXA;
        lastIntentName = flow.key;
        if (inMultiIntent) return ans;
        return pick("Olhei aqui pra ti: ", "Confere comigo: ",
                "Fechei a conta aqui: ")
                + Character.toLowerCase(ans.charAt(0)) + ans.substring(1);
    }

    BiboPowers.Context biboContext() {
        BiboPowers.Context ctx = new BiboPowers.Context();
        ctx.now = System.currentTimeMillis();
        for (Tx t : txs) {
            BiboPowers.Entry e = new BiboPowers.Entry(t.income, t.cents, t.ts,
                    t.desc, t.cat, authorName(t), t.kind, countable(t));
            e.account = t.accountId;
            ctx.entries.add(e);
        }
        for (FixedCost fc : fixedCosts) {
            ctx.fixed.add(new BiboPowers.Fixed(fc.name, fc.cents, fc.day,
                    fixedPaidThisMonth(fc)));
        }
        for (Box bx : boxes) {
            ctx.goals.add(new BiboPowers.Goal(bx.name, boxSaved(bx),
                    bx.target, bx.deadlineTs));
        }
        ctx.budgets.putAll(features().budgets);
        long balance = 0;
        for (BolsoFeatures.Account ac : features().accounts)
            balance += features().accountBalance(ac.id);
        ctx.accountsBalance = balance;
        long invoices = 0, available = 0, limit = 0;
        for (BolsoFeatures.CreditCard card : features().cards) {
            invoices += features().currentInvoiceTotal(card);
            available += features().cardAvailable(card);
            limit += card.limitCents;
        }
        ctx.invoicesTotal = invoices;
        ctx.limitAvailable = available;
        ctx.limitTotal = limit;
        long future = 0;
        for (BolsoFeatures.Installment in : features().installments)
            if (!in.paid) future += in.cents;
        ctx.futureInstallments = future;
        ctx.memories = memories.size();
        for (MemoryItem mi : activeMemories()) ctx.plans.add(mi.title);
        return ctx;
    }

    void savePersonalLearning() {
        prefs.edit().putString("personal_learning", brain().serializePersonal()).apply();
    }

    /** [início, fimExclusivo] + rótulo: FinanceTime, relógio único. */
    Object[] periodRange(PeriodKind period, int periodMonth) {
        long[] range = FinanceTime.periodRange(period, periodMonth,
                System.currentTimeMillis());
        return new Object[]{range[0], range[1],
                FinanceTime.periodLabel(period, periodMonth)};
    }

    long sumFiltered(boolean income, long from, long to, String cat, String profileId) {
        FinanceProjection.Criteria c = new FinanceProjection.Criteria();
        c.from = from;
        c.toExclusive = to;
        c.category = cat;
        c.profileId = profileId;
        c.income = income;
        long now = System.currentTimeMillis();
        PluggyImport.FlowSettings fs = flowSettings();
        long s = 0;
        for (Tx t : txs) {
            if (FinanceProjection.matches(t.income, t.ts, t.cat, t.profileId,
                    t.accountId, countable(t, now, fs),
                    t.income ? FinanceProjection.Nature.FLOW_IN
                            : FinanceProjection.Nature.FLOW_OUT,
                    false, c)) {
                s += t.cents;
            }
        }
        return s;
    }

    Profile profileByName(String name) {
        if (name == null) return null;
        for (Profile pr : profiles) if (pr.name.equals(name)) return pr;
        return null;
    }

    Box boxByName(String name) {
        if (name == null) return null;
        for (Box b : boxes) if (b.name.equals(name)) return b;
        return null;
    }

    final java.util.Random rnd = new java.util.Random();

    String pick(String... options) {
        return options[rnd.nextInt(options.length)];
    }

    String firstName() {
        String n = activeProfile().name.trim();
        int sp = n.indexOf(' ');
        return sp > 0 ? n.substring(0, sp) : n;
    }

    // proposta de ação vinda da conversa (confirmada em sheet customizado)
    ActionType pendingActionType = null;
    long pendingCents = 0;
    long pendingTs = 0;
    String pendingCat = null;
    String pendingDesc = null;
    String pendingRef = null; // id do custo fixo ou da caixinha

    void clearPendingAction() {
        pendingActionType = null;
        pendingCents = 0;
        pendingCat = null;
        pendingDesc = null;
        pendingRef = null;
    }

    // 1.6.0: fila de confirmações quando uma mensagem traz mais de um
    // comando ("adiciona 50 de mercado e guarda 100 na caixinha"):
    // cada ação confirma no seu sheet, em ordem, sem sobrescrever.
    final List<Object[]> pendingActionQueue = new ArrayList<Object[]>();
    boolean inMultiIntent = false;

    Object[] snapshotPendingAction() {
        return new Object[]{pendingActionType, pendingCents, pendingTs,
                pendingCat, pendingDesc, pendingRef};
    }

    void restorePendingAction(Object[] s) {
        pendingActionType = (ActionType) s[0];
        pendingCents = (Long) s[1];
        pendingTs = (Long) s[2];
        pendingCat = (String) s[3];
        pendingDesc = (String) s[4];
        pendingRef = (String) s[5];
    }

    /** Depois de confirmar/cancelar um sheet, mostra o próximo da fila. */
    Runnable nextQueuedAction() {
        return new Runnable() {
            public void run() {
                if (pendingActionQueue.isEmpty()) return;
                restorePendingAction(pendingActionQueue.remove(0));
                handler.postDelayed(new Runnable() {
                    public void run() { showPendingActionSheet(); }
                }, 350);
            }
        };
    }

    boolean partLooksIntentful(String part) {
        if (MultiIntent.looksIntentful(part)) return true;
        try {
            AssistantBrain.Result r = brain().classify(part);
            if (r != null && r.confidence >= 0.40) return true;
        } catch (Exception ignored) { }
        try {
            BiboIntentEngine.Intent hit = biboIntents().classify(part);
            if (hit != null && hit.score >= 1.2 && hit.margin >= 0.35) return true;
        } catch (Exception ignored) { }
        return false;
    }

    /**
     * 1.6.0: mensagem com mais de uma intenção. Segmenta, valida cada
     * parte, executa em ordem pelo caminho normal (comando continua
     * pedindo confirmação em sheet, um por vez) e responde tudo numa
     * resposta só organizada. Parte incerta vira esclarecimento só
     * daquela parte, sem derrubar o resto. Devolve null quando não é
     * multi-intenção segura, e aí o caminho único segue intacto.
     */
    // 1.8.0: esclarecimento financeiro pendente. Valor ambíguo nunca é
    // lançado nem descartado: o Bibo pergunta e a resposta curta retoma
    // a frase original ("soma", "separado", "foi entrada", "mercado").
    String pendingInformalOriginal = null;
    AmbiguityKind pendingInformalKind = null;
    boolean inInformal = false;

    String informalAmbiguityAnswer(String original, InformalFinance.Result r) {
        pendingInformalOriginal = original;
        pendingInformalKind = r.ambiguityKind;
        StringBuilder values = new StringBuilder();
        for (int i = 0; i < r.ambiguityValues.size(); i++) {
            if (i > 0) values.append(i == r.ambiguityValues.size() - 1 ? " e " : ", ");
            values.append(money(r.ambiguityValues.get(i)));
        }
        if (AmbiguityKind.VALORES_MESMA_CATEGORIA == r.ambiguityKind) {
            long sum = 0;
            for (Long v : r.ambiguityValues) sum += v;
            return "Peguei " + values + " em " + r.ambiguityDetail
                    + ", mas não vou chutar: tu quer que eu **some** num lançamento só de "
                    + money(sum) + " ou lance **separado**? Não lancei nada ainda.";
        }
        if (AmbiguityKind.DATA_INVALIDA == r.ambiguityKind) {
            return "A data **" + r.ambiguityDetail + "** não existe no "
                    + "calendário, então não vou deslocar o dia por conta "
                    + "própria. Qual é a data certa? Não lancei nada ainda.";
        }
        if (AmbiguityKind.PARCELAS == r.ambiguityKind) {
            return "Peguei parcelado em **" + r.ambiguityDetail + "** de "
                    + values + ". Tu quer que eu lance o **total** ou "
                    + "**uma parcela**? Não lancei nada ainda, e a "
                    + "contagem de parcelas nunca vira valor.";
        }
        if (AmbiguityKind.CATEGORIA == r.ambiguityKind) {
            return "Peguei " + values + ", mas não achei "
                    + (r.ambiguityDetail.isEmpty() ? "o alvo que tu citou"
                            : "**" + r.ambiguityDetail + "**")
                    + " entre os lançamentos da frase. Me diz qual fica? "
                    + "Não lancei nada ainda.";
        }
        if (AmbiguityKind.DIRECAO == r.ambiguityKind) {
            return "Peguei " + values + ", mas não sei se **entrou** ou **saiu**. "
                    + "Foi entrada ou gasto? Não lancei nada ainda.";
        }
        return "Peguei " + values + " solto, sem contexto seguro. "
                + "Foi entrada ou gasto, e de quê? Não lancei nada ainda, "
                + "pra nenhum valor sumir em silêncio.";
    }

    FixedCost informalFixedMatch(InformalFinance.Action a) {
        String desc = AssistantBrain.normalize(a.description);
        for (FixedCost fc : fixedCosts) {
            String name = AssistantBrain.normalize(fc.name);
            if (!name.isEmpty() && (desc.contains(name) || name.contains(desc)
                    || AssistantBrain.normalize(a.category).equals(
                            AssistantBrain.normalize(fc.cat))
                    && desc.contains(name))) return fc;
        }
        // "conta de luz" casa com fixo chamado Luz, e vice-versa
        for (FixedCost fc : fixedCosts) {
            String name = AssistantBrain.normalize(fc.name);
            if (desc.endsWith(name) || name.endsWith(desc)) return fc;
        }
        return null;
    }

    /**
     * Valida todas as ações antes de enfileirar qualquer confirmação:
     * ambiguidade no meio não lança metade da frase.
     * Devolve texto de esclarecimento ou null se está tudo certo.
     */
    String informalPrevalidate(String original, InformalFinance.Result r) {
        long projectedBalance = balance();
        for (InformalFinance.Action a : r.actions) {
            if (a.dateImprecise) {
                pendingInformalOriginal = original;
                pendingInformalKind = AmbiguityKind.DATA_IMPRECISA;
                return "Peguei " + money(a.cents) + " em " + a.description
                        + ", mas o período citado não tem dia definido e "
                        + "não vou lançar como se fosse hoje. Que dia foi? "
                        + "Responde tipo \"dia 5\" que eu completo. "
                        + "Não lancei nada ainda.";
            }
        }
        for (InformalFinance.Action a : r.actions) {
            if (a.type == ActionType.BOX_SAVE
                    || a.type == ActionType.BOX_WITHDRAW) {
                Box bx = null;
                String norm = AssistantBrain.normalize(original);
                for (Box b : boxes) {
                    if (norm.contains(AssistantBrain.normalize(b.name))) bx = b;
                }
                if (bx == null && boxes.size() == 1) bx = boxes.get(0);
                if (bx == null) {
                    pendingInformalOriginal = original;
                    pendingInformalKind = AmbiguityKind.CAIXINHA;
                    return boxes.isEmpty()
                            ? "Peguei " + money(a.cents) + " pra caixinha, mas tu ainda não tem caixinha criada. Cria uma na tela inicial que eu guardo. Não lancei nada ainda."
                            : "Peguei " + money(a.cents) + " pra caixinha, mas de qual? Tu tem: "
                            + boxNamesList() + ". Não lancei nada ainda.";
                }
                a.description = (a.type == ActionType.BOX_SAVE
                        ? "Guardado na caixinha " : "Retirada da caixinha ") + bx.name;
                a.setCategory("Caixinha");
                // guarda a caixinha escolhida na descrição; o id vai no
                // slot de confirmação pela busca do nome ao enfileirar
                if (a.type == ActionType.BOX_SAVE && a.cents > projectedBalance) {
                    return "Teu saldo projetado é " + money(projectedBalance)
                            + ", não cabe guardar " + money(a.cents)
                            + " agora. Não lancei nada ainda.";
                }
                if (a.type == ActionType.BOX_WITHDRAW && a.cents > boxSaved(bx)) {
                    return "Em " + bx.name + " só há " + money(boxSaved(bx))
                            + " guardado. Não lancei nada ainda.";
                }
                projectedBalance += a.type == ActionType.BOX_WITHDRAW ? a.cents : -a.cents;
                continue;
            }
            FixedCost fc = informalFixedMatch(a);
            if (fc != null && !a.income) {
                if (fixedPaidThisMonth(fc)) {
                    return fc.name + " já está marcado como pago neste mês ("
                            + money(fc.cents) + "). Não lancei de novo pra não duplicar.";
                }
                if (a.cents > 0 && a.cents != fc.cents) {
                    pendingInformalOriginal = original;
                    pendingInformalKind = AmbiguityKind.FIXO_VALOR;
                    return "Peguei " + money(a.cents) + " em " + a.description
                            + ", mas teu custo fixo " + fc.name + " é de "
                            + money(fc.cents) + ". Lanço como gasto avulso de "
                            + money(a.cents) + " ou marco o fixo como pago? "
                            + "Não lancei nada ainda.";
                }
                a.type = ActionType.FIXED;
                a.cents = fc.cents;
                a.setCategory(fc.cat);
                a.description = fc.name;
            }
            if (a.type == ActionType.FIXED && fc == null) {
                return "Peguei o pagamento de " + a.description
                        + ", mas não achei esse custo fixo cadastrado nem um valor. "
                        + "Me fala o valor que eu lanço como gasto. Não lancei nada ainda.";
            }
            projectedBalance += a.income ? a.cents : -a.cents;
        }
        return null;
    }


    /** Timestamp da ação informal: FinanceTime, validação estrita. */
    long informalActionTs(InformalFinance.Action a) {
        long ts = FinanceTime.actionTimestamp(a, System.currentTimeMillis());
        return ts == FinanceTime.INVALID ? System.currentTimeMillis() : ts;
    }

    /** Rótulo curto de quando, só quando não é hoje. */
    String informalWhenLabel(InformalFinance.Action a) {
        if (a.explicitDay > 0) {
            return ", dia " + a.explicitDay
                    + (a.explicitMonth >= 1 && a.explicitMonth <= 12
                    ? "/" + a.explicitMonth : "");
        }
        if (!a.hasDayOffset) {
            return a.period == PeriodKind.ONTEM ? ", ontem" : "";
        }
        switch (a.dayOffset) {
            case 0: return ", hoje";
            case -1: return ", ontem";
            case -2: return ", anteontem";
            case 1: return ", amanhã";
            case 2: return ", depois de amanhã";
            default:
                return a.dayOffset < 0
                        ? ", há " + (-a.dayOffset) + " dias"
                        : ", daqui a " + a.dayOffset + " dias";
        }
    }

    /** Frase do que foi suprimido (nunca em silêncio). */
    String informalSuppressedLine(InformalFinance.Result r) {
        if (!r.hasSuppressed()) return null;
        StringBuilder what = new StringBuilder();
        for (int i = 0; i < r.suppressedValues.size(); i++) {
            if (i > 0) what.append(i == r.suppressedValues.size() - 1
                    ? " e " : ", ");
            what.append(money(r.suppressedValues.get(i)));
            String label = i < r.suppressedLabels.size()
                    ? r.suppressedLabels.get(i) : "";
            if (label != null && !label.isEmpty()) {
                what.append(" de ").append(label);
            }
        }
        if (r.alreadyRegistered) {
            return what.length() > 0
                    ? "Beleza, " + what + " já tá registrado então: "
                    + "não lancei de novo pra não duplicar."
                    : "Beleza, já tá registrado então: não lancei de novo "
                    + "pra não duplicar.";
        }
        if (r.cancelled) {
            return what.length() > 0
                    ? "Fechado: não lancei " + what + ", como tu pediu."
                    : "Fechado: não lancei nada, como tu pediu.";
        }
        return what.length() > 0
                ? "Entendi: " + what + " não entrou, então não lancei."
                : "Entendi: não lancei nada.";
    }

    void queueInformalActions(InformalFinance.Result r) {
        pendingActionQueue.clear();
        // ordem da frase e timestamp por ação vêm do plano puro
        for (FinanceProjection.PlannedAction planned
                : FinanceProjection.planQueue(r.actions,
                        System.currentTimeMillis())) {
            InformalFinance.Action a = planned.action;
            String ref = null;
            if (a.type == ActionType.BOX_SAVE
                    || a.type == ActionType.BOX_WITHDRAW) {
                for (Box b : boxes) {
                    if (a.description.endsWith(b.name)) ref = b.id;
                }
            } else if (a.type == ActionType.FIXED) {
                FixedCost fc = informalFixedMatch(a);
                if (fc != null) ref = fc.id;
            }
            pendingActionQueue.add(new Object[]{a.type, a.cents, planned.ts,
                    a.category, a.description, ref});
        }
        if (!pendingActionQueue.isEmpty()) {
            restorePendingAction(pendingActionQueue.remove(0));
        }
    }

    String informalActionLine(InformalFinance.Action a) {
        if (a.type == ActionType.BOX_SAVE) {
            return "guardar " + money(a.cents) + " — " + a.description
                    + informalWhenLabel(a);
        }
        if (a.type == ActionType.BOX_WITHDRAW) {
            return "retirar " + money(a.cents) + " — " + a.description
                    + informalWhenLabel(a);
        }
        if (a.type == ActionType.FIXED) {
            return "marcar " + a.description + " como pago, " + money(a.cents)
                    + informalWhenLabel(a);
        }
        return (a.income ? "entrada de " : "gasto de ") + money(a.cents)
                + " em " + a.category
                + (a.description != null && !a.description.equals(a.category)
                ? " (" + a.description + ")" : "")
                + informalWhenLabel(a);
    }

    /**
     * Pergunta final com projeção centralizada: confirmados e
     * pendentes somam pela mesma FinanceProjection, filtrados por
     * período, categoria, perfil, conta e natureza da pergunta.
     * Saldo acumulado, resultado do período e disponibilidade são
     * respostas diferentes e nomeadas como tal.
     */
    String informalQuestionAnswer(InformalFinance.Result r,
            InformalFinance.Question q) {
        String norm = AssistantBrain.normalize(q.text);
        long now = System.currentTimeMillis();
        List<String> empty = new ArrayList<String>();
        AssistantBrain.Entities e = brain().extract(q.text, empty, empty, empty);
        String cat = e.categories.isEmpty() ? null : e.categories.get(0);
        Profile person = e.person != null ? profileByName(e.person) : null;
        String profileId = person != null ? person.id : null;

        // confirmados + pendentes na mesma lista, mesmo critério
        List<FinanceProjection.Entry> entries =
                new ArrayList<FinanceProjection.Entry>();
        PluggyImport.FlowSettings fs = flowSettings();
        for (Tx t : txs) {
            entries.add(new FinanceProjection.Entry(t.income, t.cents, t.ts,
                    t.cat, t.profileId, t.accountId, countable(t, now, fs),
                    t.income ? FinanceProjection.Nature.FLOW_IN
                            : FinanceProjection.Nature.FLOW_OUT, false));
        }
        for (InformalFinance.Action a : r.actions) {
            entries.add(FinanceProjection.pendingEntry(a, now,
                    activeProfile().id, null));
        }

        boolean asksLeft = norm.contains("sobr") || norm.contains("restou");
        boolean asksBalance = norm.contains("saldo")
                || norm.contains("quanto tenho")
                || norm.contains("disponivel");
        PeriodKind period = e.period;
        if (period == PeriodKind.NONE) {
            if (norm.contains("hoje")) period = PeriodKind.HOJE;
            else if (norm.contains("ontem")) period = PeriodKind.ONTEM;
            else period = PeriodKind.MES;
        }
        FinanceProjection.Criteria criteria =
                new FinanceProjection.Criteria()
                        .period(FinanceTime.periodRange(period,
                                e.periodMonth, now));
        criteria.category = cat;
        criteria.profileId = profileId;
        String label = FinanceTime.periodLabel(period, e.periodMonth);
        String catSuffix = cat != null ? " com " + cat : "";

        if (asksBalance && !asksLeft) {
            long delta = FinanceProjection.pendingBalanceDelta(entries,
                    profileId, null);
            if (r.statedBalanceCents >= 0) {
                long projected = r.statedBalanceCents + delta;
                return "Pelos valores que tu citou, se confirmar tudo, "
                        + "teu saldo disponível fica em " + money(projected)
                        + " — tu partiu de " + money(r.statedBalanceCents)
                        + " e eu não lancei esse saldo inicial.";
            }
            return "Se confirmar tudo, teu saldo acumulado fica em "
                    + money(balance() + delta) + ".";
        }
        if (asksLeft) {
            if (r.statedBalanceCents >= 0
                    && period == PeriodKind.MES && cat == null) {
                long delta = FinanceProjection.pendingBalanceDelta(entries,
                        profileId, null);
                long projected = r.statedBalanceCents + delta;
                return "Pelos valores que tu citou, se confirmar tudo, "
                        + (projected >= 0 ? "sobram " + money(projected)
                        : "faltam " + money(-projected))
                        + " — tu partiu de " + money(r.statedBalanceCents)
                        + " e eu não lancei esse saldo inicial.";
            }
            long in = FinanceProjection.sumIn(entries, criteria);
            long out = FinanceProjection.sumOut(entries, criteria);
            long left = in - out;
            return "Se confirmar tudo, " + label + catSuffix + " "
                    + (left >= 0 ? "sobram " + money(left)
                    : "faltam " + money(-left))
                    + " — entrariam " + money(in) + " e sairiam "
                    + money(out) + " contando esses lançamentos.";
        }
        if (norm.contains("quanto entr") || norm.contains("quanto receb")
                || norm.contains("quanto ganh")) {
            return "Se confirmar tudo, " + label + catSuffix + " entram "
                    + money(FinanceProjection.sumIn(entries, criteria))
                    + " no total.";
        }
        if (norm.contains("quanto gast") || norm.contains("quanto saiu")
                || norm.contains("quanto pag")) {
            return "Se confirmar tudo, tu gastou "
                    + money(FinanceProjection.sumOut(entries, criteria))
                    + catSuffix + " " + label + ".";
        }
        boolean wasMulti = inMultiIntent;
        inMultiIntent = true;
        inInformal = true;
        try {
            String ans = assistantAnswer(q.text);
            if (pendingActionType != null) {
                pendingActionQueue.add(snapshotPendingAction());
                clearPendingAction();
            }
            return ans;
        } finally {
            inMultiIntent = wasMulti;
            inInformal = false;
        }
    }

    String informalAnswer(String original, InformalFinance.Result r) {
        if (r == null || !r.handled) return null;
        if (r.hasAmbiguity()) return informalAmbiguityAnswer(original, r);
        if (r.actions.isEmpty()) {
            // negação/cancelamento/já registrado: responde, nunca some.
            // Pergunta pura (ex.: saldo com vocativo) segue o caminho
            // normal, que sabe responder o número.
            String suppressed = informalSuppressedLine(r);
            if (suppressed == null) return null;
            if (!r.questions.isEmpty()) {
                StringBuilder onlyQ = new StringBuilder();
                for (InformalFinance.Question iq : r.questions) {
                    if (onlyQ.length() > 0) onlyQ.append(' ');
                    onlyQ.append(iq.text);
                }
                boolean wasMulti = inMultiIntent;
                inMultiIntent = true;
                inInformal = true;
                try {
                    String ans = assistantAnswer(onlyQ.toString());
                    return ans == null ? suppressed
                            : suppressed + "\n\n" + ans;
                } finally {
                    inMultiIntent = wasMulti;
                    inInformal = false;
                }
            }
            lastIntent = IntentKind.INFORMAL_FINANCEIRO;
            lastIntentName = lastIntent.key;
            lastQuestion = original;
            lastAssistantAnswer = suppressed;
            return suppressed;
        }
        if (r.simulation) {
            // hipótese: projeta e responde, nada entra na fila
            List<String> simLines = new ArrayList<String>();
            for (InformalFinance.Action a : r.actions) {
                simLines.add(informalActionLine(a));
            }
            for (InformalFinance.Question q : r.questions) {
                String ans = informalQuestionAnswer(r, q);
                if (ans != null) simLines.add(ans);
            }
            if (simLines.isEmpty()) {
                long delta = 0;
                for (InformalFinance.Action a : r.actions) {
                    delta += a.income ? a.cents : -a.cents;
                }
                simLines.add("teu saldo iria para "
                        + money(balance() + delta));
            }
            StringBuilder sim = new StringBuilder(
                    "Simulação, sem lançar nada:");
            for (String line : simLines) sim.append("\n\n- ").append(line);
            lastIntent = IntentKind.INFORMAL_FINANCEIRO;
            lastIntentName = lastIntent.key;
            lastQuestion = original;
            lastAssistantAnswer = sim.toString();
            return sim.toString();
        }
        String problem = informalPrevalidate(original, r);
        if (problem != null) return problem;
        pendingInformalOriginal = null;
        pendingInformalKind = null;
        queueInformalActions(r);
        List<String> lines = new ArrayList<String>();
        for (InformalFinance.Action a : r.actions) lines.add(informalActionLine(a));
        if (r.corrected) {
            lines.add("valor corrigido como tu falou, o antigo ficou fora");
        } else {
            String suppressedLine = informalSuppressedLine(r);
            if (suppressedLine != null) lines.add(suppressedLine);
        }
        for (InformalFinance.Question q : r.questions) {
            String ans = informalQuestionAnswer(r, q);
            if (ans != null) lines.add(ans);
        }
        StringBuilder sb = new StringBuilder();
        if (r.thanks) sb.append("Imagina! ");
        if (lines.size() == 1) {
            sb.append("Entendi: ").append(lines.get(0))
                    .append(". Confirma aqui embaixo que eu lanço.");
        } else {
            sb.append("Peguei tudo, confere comigo:");
            for (String line : lines) sb.append("\n\n- ").append(line);
            sb.append("\n\nConfirma um por um aqui embaixo que eu lanço na ordem.");
        }
        lastIntent = IntentKind.INFORMAL_FINANCEIRO;
        lastIntentName = lastIntent.key;
        lastQuestion = original;
        lastAssistantAnswer = sb.toString();
        return sb.toString();
    }

    /** Resposta curta ao esclarecimento retoma a frase original. */
    String informalClarificationFollowUp(String q, String norm) {
        if (pendingInformalOriginal == null) return null;
        String original = pendingInformalOriginal;
        AmbiguityKind kind = pendingInformalKind;
        String t = norm.trim();
        if (kind == AmbiguityKind.PARCELAS
                && (t.contains("total") || t.contains("tudo"))) {
            pendingInformalOriginal = null; pendingInformalKind = null;
            return informalAnswer(original,
                    InformalFinance.parse(original, ResolveMode.SUM));
        }
        if (kind == AmbiguityKind.PARCELAS
                && (t.contains("parcela") || t.contains("uma"))) {
            pendingInformalOriginal = null; pendingInformalKind = null;
            return informalAnswer(original,
                    InformalFinance.parse(original, ResolveMode.SEPARATE));
        }
        if (t.contains("soma") || t.contains("junta") || t.equals("um so")
                || t.equals("um lançamento") || t.equals("um lancamento")) {
            pendingInformalOriginal = null; pendingInformalKind = null;
            return informalAnswer(original,
                    InformalFinance.parse(original, ResolveMode.SUM));
        }
        if (t.contains("separado") || t.contains("dois")) {
            pendingInformalOriginal = null; pendingInformalKind = null;
            return informalAnswer(original,
                    InformalFinance.parse(original, ResolveMode.SEPARATE));
        }
        if (kind == AmbiguityKind.FIXO_VALOR) {
            if (t.contains("avulso") || t.contains("gasto")) {
                pendingInformalOriginal = null; pendingInformalKind = null;
                // força gasto avulso tirando o nome do fixo da frase
                InformalFinance.Result r = InformalFinance.parse(original);
                for (InformalFinance.Action a : r.actions) a.description = a.category;
                return informalAnswer(original, r);
            }
            if (t.contains("fixo") || t.contains("pago")) {
                pendingInformalOriginal = null; pendingInformalKind = null;
                InformalFinance.Result r = InformalFinance.parse(original);
                for (InformalFinance.Action a : r.actions) a.cents = -1;
                return informalAnswer(original, r);
            }
            return null;
        }
        if (t.split("\\s+").length <= 4) {
            String combined = original + " " + q;
            InformalFinance.Result r = InformalFinance.parse(combined);
            if (r.handled && !r.hasAmbiguity()) {
                pendingInformalOriginal = null; pendingInformalKind = null;
                return informalAnswer(combined, r);
            }
            if (r.hasAmbiguity()) return informalAmbiguityAnswer(combined, r);
        }
        // assunto novo: o esclarecimento expira sem lançar nada
        pendingInformalOriginal = null;
        pendingInformalKind = null;
        return null;
    }

    String multiIntentAnswer(String q) {
        if (dialogueStage != DialogueStage.NONE) return null;
        MultiIntent.Segmentation seg = MultiIntent.segment(q);
        if (seg.parts.size() < 2) return null;
        List<String> parts = new ArrayList<String>();
        List<Boolean> intentful = new ArrayList<Boolean>();
        int good = 0;
        for (int i = 0; i < seg.parts.size(); i++) {
            String part = seg.parts.get(i);
            boolean cont = i > 0 && MultiIntent.isContinuation(part);
            if (cont) part = MultiIntent.expandContinuation(
                    seg.parts.get(i - 1), part);
            boolean ok = cont || partLooksIntentful(part);
            parts.add(part);
            intentful.add(ok);
            if (ok) good++;
        }
        if (good < 2) return null;

        List<String> answers = new ArrayList<String>();
        pendingActionQueue.clear();
        inMultiIntent = true;
        try {
            for (int i = 0; i < parts.size(); i++) {
                if (!intentful.get(i)) {
                    answers.add("Essa parte eu não peguei direito: “"
                            + seg.parts.get(i) + "”. Me fala de outro jeito "
                            + "que eu respondo essa também.");
                    continue;
                }
                String ans = assistantAnswer(parts.get(i));
                if (pendingActionType != null) {
                    pendingActionQueue.add(snapshotPendingAction());
                    clearPendingAction();
                }
                answers.add(ans == null ? "Essa eu não consegui responder."
                        : ans);
            }
        } finally {
            inMultiIntent = false;
        }
        // primeira confirmação volta para o slot que o chat já mostra;
        // as seguintes esperam na fila, em ordem.
        if (!pendingActionQueue.isEmpty()) {
            restorePendingAction(pendingActionQueue.remove(0));
        }
        String composed = MultiIntent.compose(answers, seg.truncated);
        pendingOffer = detectOffer(composed);
        lastQuestion = q;
        lastAssistantAnswer = composed;
        return composed;
    }

    boolean isSocialIntent(IntentKind intent) {
        return intent != null && (intent == IntentKind.SAUDACAO
                || intent == IntentKind.COMO_ESTA
                || intent == IntentKind.QUEM_E_VOCE
                || intent == IntentKind.ELOGIO
                || intent == IntentKind.FRUSTRACAO
                || intent == IntentKind.MOTIVACAO
                || intent == IntentKind.PIADA || intent == IntentKind.PERDIDO
                || intent == IntentKind.CONFIRMACAO
                || intent == IntentKind.NEGACAO
                || intent == IntentKind.DESPEDIDA
                || intent == IntentKind.AGRADECIMENTO);
    }

    // ---------- memória de longo prazo + diálogo de planejamento (v12) ----------
    MemoryItem memoryById(String id) {
        for (MemoryItem mi : memories) if (mi.id.equals(id)) return mi;
        return null;
    }

    List<MemoryItem> activeMemories() {
        List<MemoryItem> out = new ArrayList<MemoryItem>();
        for (MemoryItem mi : memories) {
            if (mi.state != MemoryState.ARCHIVED
                    && mi.state != MemoryState.DONE) out.add(mi);
        }
        Collections.sort(out, new Comparator<MemoryItem>() {
            public int compare(MemoryItem a, MemoryItem b) {
                long da = a.dateTs > 0 ? a.dateTs : Long.MAX_VALUE;
                long db = b.dateTs > 0 ? b.dateTs : Long.MAX_VALUE;
                if (da != db) return da < db ? -1 : 1;
                return b.lastTs > a.lastTs ? 1 : -1;
            }
        });
        return out;
    }

    MemoryItem addMemory(MemoryType type, String title, String detail) {
        // evita duplicar o mesmo plano contado de novo
        for (MemoryItem mi : memories) {
            if (mi.state != MemoryState.ARCHIVED
                    && AssistantBrain.normalize(mi.title).equals(AssistantBrain.normalize(title))) {
                mi.lastTs = System.currentTimeMillis();
                save();
                return mi;
            }
        }
        MemoryItem mi = new MemoryItem();
        mi.id = "m" + System.currentTimeMillis();
        mi.type = type; mi.typeRaw = "";
        mi.title = title;
        mi.detail = detail == null ? "" : detail;
        mi.profileId = activeProfile().id;
        mi.profileName = activeProfile().name;
        mi.createdTs = System.currentTimeMillis();
        mi.lastTs = mi.createdTs;
        memories.add(mi);
        save();
        return mi;
    }

    void touchMemory(MemoryItem mi) {
        mi.lastTs = System.currentTimeMillis();
        save();
    }

    String memoryWhen(MemoryItem mi) {
        if (mi.dateTs <= 0) return "sem data definida";
        long days = Math.round((mi.dateTs - System.currentTimeMillis()) / (24.0 * 3600 * 1000));
        String d = new SimpleDateFormat("d 'de' MMMM 'de' yyyy", new Locale("pt", "BR"))
                .format(new Date(mi.dateTs));
        if (days < 0) return d + " (já passou)";
        if (days == 0) return d + " (é hoje)";
        if (days < 45) return d + " (faltam " + days + (days == 1 ? " dia" : " dias") + ")";
        long months = Math.max(1, Math.round(days / 30.0));
        return d + " (faltam cerca de " + months + (months == 1 ? " mês" : " meses") + ")";
    }

    String memoryLine(MemoryItem mi) {
        StringBuilder sb = new StringBuilder(mi.title);
        if (mi.dateTs > 0) sb.append(" — ").append(memoryWhen(mi));
        if (mi.budgetCents > 0) sb.append(", orçamento de ").append(money(mi.budgetCents));
        if (!mi.boxId.isEmpty()) {
            for (Box b : boxes) {
                if (b.id.equals(mi.boxId)) {
                    int pct = b.target > 0 ? (int) Math.min(100, boxSaved(b) * 100 / b.target) : 0;
                    sb.append(", caixinha em ").append(pct).append("%");
                }
            }
        }
        return sb.toString();
    }

    boolean isSkip(String norm) {
        return norm.contains("sei la") || norm.contains("nao sei") || norm.contains("depois")
                || norm.contains("ainda nao") || norm.contains("sem data")
                || norm.contains("nao tenho") || norm.contains("talvez")
                || norm.contains("pula") || norm.contains("deixa pra")
                || norm.equals("nao") || norm.contains("nao pensei");
    }

    static final String[] MONTHS_PT = {"janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};

    /** Data em linguagem natural. Retorna ts, 0 = não achei, -1 = usuário pulou. */
    long parseDateNatural(String q) {
        String norm = " " + AssistantBrain.normalize(q) + " ";
        if (isSkip(norm)) return -1;
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.set(Calendar.HOUR_OF_DAY, 12);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        // daqui a N meses/semanas/anos (número ou palavra)
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "daqui a? (\\d+|um|uma|dois|duas|tres|quatro|cinco|seis|sete|oito|nove|dez|doze) (mes|meses|semana|semanas|ano|anos)")
                .matcher(norm);
        if (m.find()) {
            int n = wordNumber(m.group(1));
            if (m.group(2).startsWith("mes")) cal.add(Calendar.MONTH, n);
            else if (m.group(2).startsWith("semana")) cal.add(Calendar.WEEK_OF_YEAR, n);
            else cal.add(Calendar.YEAR, n);
            return cal.getTimeInMillis();
        }
        if (norm.contains(" ano que vem ")) {
            cal.add(Calendar.YEAR, 1);
            cal.set(Calendar.MONTH, Calendar.JANUARY);
            cal.set(Calendar.DAY_OF_MONTH, 15);
            return cal.getTimeInMillis();
        }
        if (norm.contains(" fim do ano ") || norm.contains(" final do ano ") || norm.contains(" natal ")) {
            cal.set(Calendar.MONTH, Calendar.DECEMBER);
            cal.set(Calendar.DAY_OF_MONTH, 20);
            if (cal.getTimeInMillis() < System.currentTimeMillis()) cal.add(Calendar.YEAR, 1);
            return cal.getTimeInMillis();
        }
        if (norm.contains(" meio do ano ")) {
            cal.set(Calendar.MONTH, Calendar.JUNE);
            cal.set(Calendar.DAY_OF_MONTH, 15);
            if (cal.getTimeInMillis() < System.currentTimeMillis()) cal.add(Calendar.YEAR, 1);
            return cal.getTimeInMillis();
        }
        if (norm.contains(" carnaval ")) {
            cal.set(Calendar.MONTH, Calendar.FEBRUARY);
            cal.set(Calendar.DAY_OF_MONTH, 15);
            if (cal.getTimeInMillis() < System.currentTimeMillis()) cal.add(Calendar.YEAR, 1);
            return cal.getTimeInMillis();
        }
        if (norm.contains(" mes que vem ") || norm.contains(" proximo mes ")) {
            cal.add(Calendar.MONTH, 1);
            cal.set(Calendar.DAY_OF_MONTH, 15);
            return cal.getTimeInMillis();
        }
        // dia 20 de janeiro / 20 de janeiro / em dezembro / dezembro
        for (int i = 0; i < MONTHS_PT.length; i++) {
            if (norm.contains(" " + MONTHS_PT[i] + " ")) {
                int day = 15;
                java.util.regex.Matcher dm = java.util.regex.Pattern.compile(
                        "(\\d{1,2}) de " + MONTHS_PT[i]).matcher(norm);
                if (dm.find()) day = Math.min(28, Integer.parseInt(dm.group(1)));
                cal.set(Calendar.MONTH, i);
                cal.set(Calendar.DAY_OF_MONTH, day);
                // ano explícito?
                java.util.regex.Matcher ym = java.util.regex.Pattern.compile("(20\\d\\d)").matcher(norm);
                if (ym.find()) cal.set(Calendar.YEAR, Integer.parseInt(ym.group(1)));
                else if (cal.getTimeInMillis() < System.currentTimeMillis() - 24L * 3600 * 1000) {
                    cal.add(Calendar.YEAR, 1);
                }
                return cal.getTimeInMillis();
            }
        }
        java.util.regex.Matcher slash = java.util.regex.Pattern.compile("(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?").matcher(q);
        if (slash.find()) {
            int day = Integer.parseInt(slash.group(1));
            int mon = Integer.parseInt(slash.group(2)) - 1;
            if (day >= 1 && day <= 31 && mon >= 0 && mon <= 11) {
                cal.set(Calendar.MONTH, mon);
                cal.set(Calendar.DAY_OF_MONTH, Math.min(28, day));
                if (slash.group(3) != null) {
                    int y = Integer.parseInt(slash.group(3));
                    cal.set(Calendar.YEAR, y < 100 ? 2000 + y : y);
                } else if (cal.getTimeInMillis() < System.currentTimeMillis() - 24L * 3600 * 1000) {
                    cal.add(Calendar.YEAR, 1);
                }
                return cal.getTimeInMillis();
            }
        }
        return 0;
    }

    int wordNumber(String w) {
        if (w.matches("\\d+")) return Integer.parseInt(w);
        String[] names = {"zero", "um", "dois", "tres", "quatro", "cinco", "seis",
                "sete", "oito", "nove", "dez", "onze", "doze", "treze", "catorze",
                "quinze", "dezesseis", "dezessete", "dezoito", "dezenove", "vinte"};
        for (int i = 0; i < names.length; i++) if (names[i].equals(w)) return i;
        if (w.equals("uma")) return 1;
        if (w.equals("duas")) return 2;
        return 1;
    }

    /** Valor em linguagem natural: 5 mil, cinco mil, 2k, mil e quinhentos, uns 500. */
    long parseMoneyNatural(String q, AssistantBrain.Entities e) {
        String norm = " " + AssistantBrain.normalize(q) + " ";
        java.util.regex.Matcher km = java.util.regex.Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*k\\b").matcher(q.toLowerCase());
        if (km.find()) {
            double v = Double.parseDouble(km.group(1).replace(",", "."));
            return Math.round(v * 1000 * 100);
        }
        java.util.regex.Matcher mil = java.util.regex.Pattern.compile(
                "(\\d+(?:[.,]\\d+)?|um|uma|dois|duas|tres|quatro|cinco|seis|sete|oito|nove|dez|doze|quinze|vinte|trinta|cinquenta) mil(?: e (quinhentos|duzentos|trezentos|quatrocentos|seiscentos|setecentos|oitocentos|novecentos))?")
                .matcher(norm);
        if (mil.find()) {
            double base;
            String g1 = mil.group(1);
            if (g1.matches("[\\d.,]+")) base = Double.parseDouble(g1.replace(",", "."));
            else base = wordNumber(g1);
            double extra = 0;
            if (mil.group(2) != null) {
                String[] hundreds = {"", "cento", "duzentos", "trezentos", "quatrocentos",
                        "quinhentos", "seiscentos", "setecentos", "oitocentos", "novecentos"};
                for (int i = 1; i < hundreds.length; i++) {
                    if (hundreds[i].equals(mil.group(2))) extra = i * 100;
                }
            }
            return Math.round((base * 1000 + extra) * 100);
        }
        if (norm.contains(" mil ")) return 1000L * 100;
        if (e != null && e.moneyCents > 0) return e.moneyCents;
        return -1;
    }

    String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase(new Locale("pt", "BR")) + s.substring(1);
    }

    /** Extrai destino/objeto de um plano a partir da frase original. */
    Object[] extractPlan(String q, IntentKind intent) {
        String norm = AssistantBrain.normalize(q);
        String raw = q.trim().replaceAll("[.!?]+$", "");
        // viagem: "viajar pra Jamaica", "ir para Paris", "conhecer o Japão"
        java.util.regex.Matcher vm = java.util.regex.Pattern.compile(
                "(?i)(?:viajar|viagem|ir|voar|conhecer|visitar|passar as f[eé]rias)\\s+(?:pra|para|pro|ao|a|o|na|no)?\\s*([A-Za-zÀ-ÿ][A-Za-zÀ-ÿ ]{1,30})$")
                .matcher(raw);
        if ((intent == IntentKind.PLANO_VIAGEM || norm.contains("viaj") || norm.contains("viagem")) && vm.find()) {
            String dest = vm.group(1).trim();
            dest = dest.replaceAll("(?i)\\s+(em|no|na|daqui|ano|mes|dezembro|janeiro).*$", "").trim();
            if (!dest.isEmpty() && dest.length() > 2) {
                return new Object[]{MemoryType.TRIP, "Viagem para " + capitalize(dest), capitalize(dest)};
            }
        }
        // compra: "comprar uma moto", "quero um carro novo"
        java.util.regex.Matcher cm = java.util.regex.Pattern.compile(
                "(?i)(?:comprar|adquirir|pegar|trocar de|quero|sonho com)\\s+(?:um|uma|o|a)?\\s*([A-Za-zÀ-ÿ][A-Za-zÀ-ÿ ]{1,28})$")
                .matcher(raw);
        String[] objects = {"moto", "carro", "celular", "notebook", "computador", "bicicleta",
                "casa", "apartamento", "terreno", "geladeira", "televisao", "tv", "sofa",
                "violao", "camera", "console", "videogame", "relogio", "tenis"};
        for (String obj : objects) {
            if (norm.contains(" " + obj + " ") || norm.endsWith(" " + obj)) {
                String pretty = obj.equals("televisao") ? "TV" : obj;
                return new Object[]{MemoryType.PURCHASE, "Comprar " + pretty, pretty};
            }
        }
        if (intent == IntentKind.PLANO_COMPRA && cm.find()) {
            String obj = cm.group(1).trim();
            if (obj.length() > 2) return new Object[]{MemoryType.PURCHASE, "Comprar " + obj.toLowerCase(), obj};
        }
        if (norm.contains("aniversario") || norm.contains("festa") || norm.contains("casamento")
                || norm.contains("formatura")) {
            String what = norm.contains("aniversario") ? "Aniversário"
                    : norm.contains("casamento") ? "Casamento"
                    : norm.contains("formatura") ? "Formatura" : "Festa";
            return new Object[]{MemoryType.EVENT, what, what};
        }
        if (norm.contains("curso") || norm.contains("faculdade") || norm.contains("estudar")) {
            return new Object[]{MemoryType.DREAM, "Curso", "curso"};
        }
        if (norm.contains("reserva") || norm.contains("emergencia")) {
            return new Object[]{MemoryType.DREAM, "Reserva de emergência", "reserva"};
        }
        if (norm.contains("mudanca") || norm.contains("mudar de casa") || norm.contains("sair de casa")) {
            return new Object[]{MemoryType.DREAM, "Mudança", "mudança"};
        }
        if (norm.contains("presente")) {
            return new Object[]{MemoryType.EVENT, "Presente", "presente"};
        }
        if (intent == IntentKind.PLANO_VIAGEM) return new Object[]{MemoryType.TRIP, "Viagem", "viagem"};
        if (intent == IntentKind.PLANO_EVENTO) return new Object[]{MemoryType.EVENT, "Evento", "evento"};
        if (intent == IntentKind.PLANO_SONHO) return new Object[]{MemoryType.DREAM, "Um sonho", "sonho"};
        return null;
    }

    boolean looksLikePlan(String norm, IntentKind intent) {
        if (intent == IntentKind.PLANO_CAIXINHA
                || intent == IntentKind.PLANO_COMPRA
                || intent == IntentKind.PLANO_EVENTO
                || intent == IntentKind.PLANO_SEGURAR
                || intent == IntentKind.PLANO_SONHO
                || intent == IntentKind.PLANO_VIAGEM) return true;
        return (norm.contains("quero viajar") || norm.contains("quero ir pra")
                || norm.contains("sonho em viajar") || norm.contains("planejando uma viagem")
                || norm.contains("quero comprar") || norm.contains("sonho em comprar")
                || norm.contains("quero juntar pra") || norm.contains("quero guardar pra")
                || norm.contains("vou fazer uma festa") || norm.contains("quero fazer um curso"));
    }

    long monthlyForPlan(MemoryItem mi) {
        if (mi.budgetCents <= 0) return 0;
        long saved = 0;
        for (Box b : boxes) if (b.id.equals(mi.boxId)) saved = boxSaved(b);
        long missing = Math.max(0, mi.budgetCents - saved);
        long months = 6;
        if (mi.dateTs > System.currentTimeMillis()) {
            months = Math.max(1, Math.round((mi.dateTs - System.currentTimeMillis())
                    / (30.0 * 24 * 3600 * 1000)));
        }
        return (missing + months - 1) / months;
    }

    String startPlanDialogue(String q, IntentKind intent, AssistantBrain.Entities e) {
        Object[] plan = extractPlan(q, intent);
        if (plan == null) return null;
        MemoryItem mi = addMemory((MemoryType) plan[0],
                (String) plan[1], (String) plan[2]);
        // data/orçamento podem já vir na mesma frase
        long date = parseDateNatural(q);
        if (date > 0) mi.dateTs = date;
        long budget = parseMoneyNatural(q, e);
        // valor solto na frase de plano costuma ser orçamento, se for alto
        if (budget >= 10000) mi.budgetCents = budget;
        touchMemory(mi);
        StringBuilder sb = new StringBuilder();
        if (mi.type == MemoryType.TRIP) {
            sb.append(pick("Que legal, " + firstName() + "! ", "Aí sim! ", "Boa demais! "))
                    .append(mi.detail).append(" tá na minha memória agora. ");
        } else if (mi.type == MemoryType.PURCHASE) {
            sb.append("Boa meta! Guardei aqui: ").append(mi.title.toLowerCase()).append(". ");
        } else {
            sb.append("Anotado e guardado na memória: ").append(mi.title).append(". ");
        }
        if (mi.dateTs > 0 && mi.budgetCents > 0) {
            dialogueStage = DialogueStage.AWAITING_BOX;
            dialogueMemoryId = mi.id;
            save();
            sb.append("Data: ").append(memoryWhen(mi)).append(". Orçamento: ")
                    .append(money(mi.budgetCents)).append(", ou seja, uns ")
                    .append(money(monthlyForPlan(mi))).append(" por mês. ")
                    .append("Quer que eu crie a caixinha ").append(mi.title)
                    .append(" com esse alvo e prazo? Confirma aqui embaixo.");
            pendingActionType = ActionType.PLAN_BOX;
            pendingRef = mi.id;
            pendingCents = mi.budgetCents;
            pendingDesc = mi.title;
            return sb.toString();
        }
        if (mi.dateTs > 0) {
            dialogueStage = DialogueStage.AWAITING_BUDGET;
            dialogueMemoryId = mi.id;
            save();
            sb.append("Data guardada: ").append(memoryWhen(mi))
                    .append(". E quanto você imagina gastar no total? Pode falar tipo “uns 5 mil” — ou “sei lá” que eu guardo sem orçamento por enquanto.");
            return sb.toString();
        }
        dialogueStage = DialogueStage.AWAITING_DATE;
        dialogueMemoryId = mi.id;
        save();
        sb.append("Você já tem alguma data em mente? Pode ser “em dezembro”, “daqui a 6 meses”, "
                + "“dia 20 de janeiro” — ou “ainda não sei” que a gente decide depois.");
        return sb.toString();
    }

    /** Turnos seguintes do planejamento: data, orçamento, caixinha. */
    String handleDialogue(String q, AssistantBrain.Entities e, IntentKind intent) {
        MemoryItem mi = memoryById(dialogueMemoryId);
        if (mi == null) {
            dialogueStage = DialogueStage.NONE;
            dialogueMemoryId = "";
            save();
            return null;
        }
        String norm = AssistantBrain.normalize(q);
        // desistir / mudar de assunto com pergunta financeira clara encerra o fluxo
        if (norm.contains("esquece isso") || norm.contains("cancela") || norm.contains("deixa pra la")) {
            dialogueStage = DialogueStage.NONE;
            dialogueMemoryId = "";
            save();
            return "Beleza, parei o planejamento por aqui. O plano " + mi.title
                    + " continua guardado na memória; quando quiser retomar, é só falar.";
        }
        if (dialogueStage == DialogueStage.AWAITING_DATE) {
            long date = parseDateNatural(q);
            if (date > 0) {
                mi.dateTs = date;
                touchMemory(mi);
                dialogueStage = DialogueStage.AWAITING_BUDGET;
                save();
                return pick("Perfeito: ", "Fechado: ") + memoryWhen(mi)
                        + ". E de orçamento, quanto você imagina? Tipo “uns 5 mil”, “2k” — ou “sei lá” que eu deixo em aberto.";
            }
            if (date == -1 || isSkip(norm)) {
                dialogueStage = DialogueStage.AWAITING_BUDGET;
                save();
                return "Sem problema, deixo a data em aberto e te pergunto de novo mais pra frente. "
                        + "E de valor, tem uma ideia de quanto quer juntar? Se não tiver, fala “sei lá” também.";
            }
            return "Não peguei a data. Pode falar “em dezembro”, “daqui a 6 meses”, “20 de janeiro” ou “ainda não sei”.";
        }
        if (dialogueStage == DialogueStage.AWAITING_BUDGET) {
            long budget = parseMoneyNatural(q, e);
            if (budget > 0) {
                mi.budgetCents = budget;
                touchMemory(mi);
                dialogueStage = DialogueStage.AWAITING_BOX;
                save();
                String monthly = mi.dateTs > 0
                        ? " Guardando uns " + money(monthlyForPlan(mi)) + " por mês, você chega lá."
                        : "";
                pendingActionType = ActionType.PLAN_BOX;
                pendingRef = mi.id;
                pendingCents = budget;
                pendingDesc = mi.title;
                return "Anotado: " + money(budget) + " de orçamento." + monthly
                        + " Quer que eu crie a caixinha " + mi.title
                        + " com esse alvo" + (mi.dateTs > 0 ? " e prazo" : "")
                        + "? Confirma aqui embaixo que eu já deixo tudo ligado.";
            }
            if (isSkip(norm)) {
                dialogueStage = DialogueStage.NONE;
                dialogueMemoryId = "";
                save();
                return "Fechado, guardei o plano sem orçamento por enquanto: " + memoryLine(mi)
                        + ". Quando tiver um valor em mente, me fala que a gente monta a caixinha. "
                        + "E se quiser, eu te lembro de vez em quando de como tá o planejamento — é só ligar os lembretes no Perfil.";
            }
            return "Não peguei o valor. Pode falar “uns 5 mil”, “2k”, “3000 reais” ou “sei lá”.";
        }
        if (dialogueStage == DialogueStage.AWAITING_BOX) {
            // a confirmação é pelo sheet; texto aqui só orienta
            if (norm.contains("sim") || norm.contains("cria") || norm.contains("pode")) {
                pendingActionType = ActionType.PLAN_BOX;
                pendingRef = mi.id;
                pendingCents = mi.budgetCents;
                pendingDesc = mi.title;
                return "Boa! Confirma aqui embaixo que eu crio a caixinha " + mi.title + ".";
            }
            if (isSkip(norm) || norm.equals("nao")) {
                dialogueStage = DialogueStage.NONE;
                dialogueMemoryId = "";
                save();
                return "Tranquilo, sem caixinha por enquanto. O plano " + mi.title
                        + " fica guardado na memória e a gente retoma quando quiser.";
            }
            return "É só confirmar no botão aqui embaixo pra criar a caixinha, ou falar “depois” que eu guardo o plano sem ela.";
        }
        return null;
    }

    MemoryItem findMemoryMentioned(String q) {
        String norm = " " + AssistantBrain.normalize(q) + " ";
        MemoryItem best = null;
        for (MemoryItem mi : activeMemories()) {
            String title = AssistantBrain.normalize(mi.title);
            String detail = AssistantBrain.normalize(mi.detail);
            if ((!detail.isEmpty() && norm.contains(" " + detail + " "))
                    || norm.contains(title)
                    || (mi.type == MemoryType.TRIP && norm.contains(" viagem "))
                    || (mi.type == MemoryType.PURCHASE && norm.contains(" compra "))) {
                best = mi;
                break;
            }
        }
        if (best == null && activeMemories().size() == 1) best = activeMemories().get(0);
        if (best == null && !activeMemories().isEmpty()) {
            // recuperação semântica: embeddings do mini modelo, cosseno
            // entre a pergunta e cada memória guardada
            try {
                float[] qv = brain().embed(q);
                if (qv != null && qv.length > 0) {
                    double bestScore = 0.45;
                    for (MemoryItem mi : activeMemories()) {
                        float[] mv = brain().embed(mi.title + " " + mi.detail + " " + mi.type.key);
                        if (mv == null || mv.length != qv.length) continue;
                        double score = AssistantBrain.cosine(qv, mv);
                        if (score > bestScore) {
                            bestScore = score;
                            best = mi;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return best;
    }

    String memoryAnswer(String q, IntentKind intent, AssistantBrain.Entities e) {
        String norm = AssistantBrain.normalize(q);
        if (intent == IntentKind.MEMORIA_LISTAR || norm.contains("o que tu lembra")
                || norm.contains("o que voce lembra") || norm.contains("o que sabe de mim")
                || norm.contains("sua memoria")) {
            List<MemoryItem> list = activeMemories();
            if (list.isEmpty()) {
                return "Por enquanto não guardei nada, " + firstName() + ". Me conta um plano — tipo "
                        + "“quero viajar pra Jamaica” — que eu lembro, acompanho e até monto a caixinha com você. "
                        + "Dá pra ver e apagar tudo na aba Perfil, em Memória do Bibo.";
            }
            StringBuilder sb = new StringBuilder("Claro que lembro. Guardei isto aqui:\n");
            for (MemoryItem mi : list) sb.append("• ").append(memoryLine(mi)).append("\n");
            sb.append("Quer retomar algum deles ou me contar um plano novo?");
            return sb.toString();
        }
        if (intent == IntentKind.MEMORIA_ESQUECER || norm.contains("esquece")) {
            MemoryItem mi = findMemoryMentioned(q);
            if (mi == null) return "Esquecer o quê, exatamente? Me fala o plano, tipo “esquece a viagem”.";
            pendingActionType = ActionType.MEMORY_DELETE;
            pendingRef = mi.id;
            pendingDesc = mi.title;
            pendingCents = 0;
            return "Quer que eu apague da memória o plano " + mi.title + "? Confirma aqui embaixo.";
        }
        if (intent == IntentKind.MEMORIA_EDITAR || norm.contains("muda a data")
                || norm.contains("troca a data") || norm.contains("adiar")) {
            MemoryItem mi = findMemoryMentioned(q);
            long date = parseDateNatural(q);
            if (mi != null && date > 0) {
                mi.dateTs = date;
                touchMemory(mi);
                for (Box b : boxes) if (b.id.equals(mi.boxId)) b.deadlineTs = date;
                save();
                onDataChanged();
                return "Data atualizada: " + mi.title + " agora é " + memoryWhen(mi)
                        + (mi.budgetCents > 0 ? ". O ritmo fica em uns " + money(monthlyForPlan(mi)) + " por mês." : ".");
            }
            if (mi != null) {
                dialogueStage = DialogueStage.AWAITING_DATE;
                dialogueMemoryId = mi.id;
                save();
                return "Pra quando você quer mudar " + mi.title + "? Pode falar “em março”, “daqui a 4 meses”...";
            }
            return "Mudar a data de qual plano? Me fala o nome dele junto.";
        }
        if (intent == IntentKind.MEMORIA_SALVAR || norm.startsWith("lembra que")
                || norm.contains("guarda isso") || norm.contains("anota isso")) {
            String fact = q.replaceAll("(?i)^(lembra que|guarda isso[: ]*|anota isso[: ]*|salva isso[: ]*)", "").trim();
            if (fact.length() < 4) return "Guardo sim. Me conta o que é que eu salvo na memória.";
            MemoryItem mi = addMemory(MemoryType.FACT, capitalize(fact), fact);
            return "Guardado na memória: “" + mi.title + "”. "
                    + "Você pode ver, editar ou apagar na aba Perfil, em Memória do Bibo.";
        }
        if (intent == IntentKind.PLANEJAMENTO_RETOMAR || norm.contains("como ta o planejamento")
                || norm.contains("como esta o planejamento") || norm.contains("e a viagem")
                || norm.contains("e o plano")) {
            MemoryItem mi = findMemoryMentioned(q);
            if (mi == null) {
                List<MemoryItem> list = activeMemories();
                if (list.isEmpty()) return "Ainda não temos nenhum plano guardado. Me conta um sonho ou uma viagem que a gente planeja junto.";
                mi = list.get(0);
            }
            touchMemory(mi);
            StringBuilder sb = new StringBuilder();
            sb.append("Vamos ao plano: ").append(memoryLine(mi)).append(". ");
            if (mi.dateTs <= 0) {
                dialogueStage = DialogueStage.AWAITING_DATE;
                dialogueMemoryId = mi.id;
                save();
                sb.append("Ainda falta a data. Já pensou em quando quer?");
            } else if (mi.budgetCents <= 0) {
                dialogueStage = DialogueStage.AWAITING_BUDGET;
                dialogueMemoryId = mi.id;
                save();
                sb.append("Ainda falta o orçamento. Quanto você imagina gastar?");
            } else if (mi.boxId.isEmpty()) {
                dialogueStage = DialogueStage.AWAITING_BOX;
                dialogueMemoryId = mi.id;
                save();
                pendingActionType = ActionType.PLAN_BOX;
                pendingRef = mi.id;
                pendingCents = mi.budgetCents;
                pendingDesc = mi.title;
                sb.append("Falta só a caixinha pra começar a guardar. Crio uma de ")
                        .append(money(mi.budgetCents)).append("? Confirma aqui embaixo.");
            } else {
                sb.append("Ritmo sugerido: ").append(money(monthlyForPlan(mi)))
                        .append(" por mês. Quer guardar algum valor agora? É só falar “guarda 100 na caixinha”.");
            }
            return sb.toString();
        }
        // memoria_consultar / fato_pessoal / pergunta direta sobre plano
        MemoryItem mi = findMemoryMentioned(q);
        if (mi != null) {
            touchMemory(mi);
            return "Lembro sim: " + memoryLine(mi) + ". "
                    + (mi.dateTs > 0 ? "" : "Ainda sem data — quer definir agora? ");
        }
        if (intent == IntentKind.MEMORIA_CONSULTAR || intent == IntentKind.FATO_PESSOAL) {
            return "Isso eu ainda não guardei. Me conta que eu salvo na memória — ou pergunta “o que tu lembra de mim?” que eu listo tudo.";
        }
        return null;
    }

    // ---------- check-ins e notificações consentidas ----------
    /** Hoje como inteiro AAAAMMDD; string só nas prefs/JSON. */
    int todayKey() {
        Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
        return DayKeys.encode(c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** Assunto relevante para puxar no chat, no máximo 1x/dia por tema. */
    String checkinText(boolean mark) {
        int today = todayKey();
        String todayJson = DayKeys.keyString(today);
        // custo fixo vencendo em até 3 dias e pendente
        Calendar now = Calendar.getInstance(PluggyImport.TZ_BR);
        for (FixedCost fc : pendingFixedThisMonth()) {
            int diff = fc.day - now.get(Calendar.DAY_OF_MONTH);
            String key = "fixed:" + fc.id + ":" + todayJson;
            if (diff >= 0 && diff <= 3 && DayKeys.parseKey(prefs.getString("checkin_" + fc.id, "")) != today) {
                if (mark) prefs.edit().putString("checkin_" + fc.id, todayJson).apply();
                return "Passando pra avisar: " + fc.name + " (" + money(fc.cents) + ") vence "
                        + (diff == 0 ? "hoje" : diff == 1 ? "amanhã" : "em " + diff + " dias")
                        + " e ainda tá pendente. Quer que eu marque quando pagar? É só falar “paguei "
                        + fc.name.toLowerCase() + "”.";
            }
        }
        for (MemoryItem mi : activeMemories()) {
            if (today == mi.lastCheckinDay) continue;
            long staleDays = (System.currentTimeMillis() - mi.lastTs) / (24L * 3600 * 1000);
            boolean nearDate = mi.dateTs > 0
                    && mi.dateTs - System.currentTimeMillis() < 60L * 24 * 3600 * 1000
                    && mi.dateTs > System.currentTimeMillis();
            if (nearDate || staleDays >= 7) {
                if (mark) {
                    mi.lastCheckinDay = today;
                    save();
                }
                StringBuilder sb = new StringBuilder();
                sb.append(pick("E aí, " + firstName() + ", como tá o planejamento de ",
                        "Passando pra saber: como anda o plano de "))
                        .append(mi.title).append("? ");
                if (mi.dateTs > 0) sb.append("A data é ").append(memoryWhen(mi)).append(". ");
                if (!mi.boxId.isEmpty()) {
                    for (Box b : boxes) {
                        if (b.id.equals(mi.boxId)) {
                            int pct = b.target > 0 ? (int) Math.min(100, boxSaved(b) * 100 / b.target) : 0;
                            sb.append("A caixinha tá em ").append(pct).append("% (")
                                    .append(money(boxSaved(b))).append(" de ").append(money(b.target)).append("). ");
                        }
                    }
                } else if (mi.budgetCents > 0) {
                    sb.append("Ainda não criamos a caixinha de ").append(money(mi.budgetCents)).append(". ");
                }
                sb.append("Quer retomar de onde paramos?");
                return sb.toString();
            }
        }
        for (Box b : boxes) {
            long saved = boxSaved(b);
            int pct = b.target > 0 ? (int) (saved * 100 / b.target) : 0;
            if (pct >= 80 && pct < 100 && DayKeys.parseKey(prefs.getString("checkin_box_" + b.id, "")) != today) {
                if (mark) prefs.edit().putString("checkin_box_" + b.id, todayJson).apply();
                return "Olha só: a caixinha " + b.name + " tá em " + pct + "% ("
                        + money(saved) + " de " + money(b.target) + "). Falta pouquinho!";
            }
        }
        // v13: categoria subindo forte vs. mês passado, com sugestão concreta
        if (DayKeys.parseKey(prefs.getString("checkin_insight_day", "")) != today) {
            Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
            Map<String, Long> cur = monthOutByCat();
            cal.add(Calendar.MONTH, -1);
            Map<String, Long> prev = outByCatForMonth(
                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH));
            String grewCat = null;
            long grewBy = 0, grewPrev = 0;
            for (Map.Entry<String, Long> e : cur.entrySet()) {
                long p = prev.containsKey(e.getKey()) ? prev.get(e.getKey()) : 0;
                long d = e.getValue() - p;
                if (p >= 5000 && d >= 5000 && d * 100 >= p * 30 && d > grewBy) {
                    grewBy = d;
                    grewCat = e.getKey();
                    grewPrev = p;
                }
            }
            if (grewCat != null) {
                if (mark) prefs.edit().putString("checkin_insight_day", todayJson).apply();
                long cut = Math.round((grewPrev + grewBy) * 0.20);
                return "Reparei uma coisa: " + grewCat + " subiu " + money(grewBy)
                        + " vs. o mês passado (de " + money(grewPrev) + " para "
                        + money(grewPrev + grewBy) + "). Se segurar uns 20% aí, sobram "
                        + money(cut) + " no mês — dá pra mandar pra uma caixinha. Quer que eu detalhe?";
            }
            // plano atrasado em relação ao prazo
            for (MemoryItem mi : activeMemories()) {
                if (mi.dateTs <= System.currentTimeMillis() || mi.budgetCents <= 0
                        || mi.boxId.isEmpty()) continue;
                for (Box b : boxes) {
                    if (!b.id.equals(mi.boxId)) continue;
                    long saved = boxSaved(b);
                    long missing = Math.max(0, mi.budgetCents - saved);
                    long monthsLeft = Math.max(1, Math.round(
                            (mi.dateTs - System.currentTimeMillis()) / (30.0 * 24 * 3600 * 1000)));
                    long needed = missing / monthsLeft;
                    if (needed >= 10000 && saved * 100 < mi.budgetCents * 40) {
                        if (mark) prefs.edit().putString("checkin_insight_day", todayJson).apply();
                        return "Sobre " + mi.title + ": faltam " + money(missing) + " e o prazo é "
                                + memoryWhen(mi) + ". Pra chegar lá são uns " + money(needed)
                                + " por mês a partir de agora. Quer que eu monte esse ritmo com você?";
                    }
                }
            }
        }
        return null;
    }

    void maybeAssistantCheckin() {
        if (chatContainer == null) return;
        if (pendingCheckinText != null) {
            String text = pendingCheckinText;
            pendingCheckinText = null;
            pendingOffer = detectOffer(text);
            View bubble = chatBubble(text, false);
            chatContainer.addView(bubble);
            bubbleEnterAnim(bubble, false);
            scrollChatToBottom();
            return;
        }
        String text = checkinText(true);
        if (text != null) {
            pendingOffer = detectOffer(text);
            View bubble = chatBubble(text, false);
            chatContainer.addView(bubble);
            bubbleEnterAnim(bubble, false);
            scrollChatToBottom();
        }
    }

    void maybeDeliverCheckin() {
        if (currentTab == TabKind.ASSISTANT) maybeAssistantCheckin();
    }

    boolean notificationPermissionGranted() {
        if (Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    void requestRemindersConsent() {
        confirmSheet(R.drawable.ic_bell, "Lembretes do Bibo?",
                "De vez em quando, no fim da tarde, eu te mando uma notificação curta sobre seus planos, "
                        + "caixinhas e contas perto de vencer. Sem spam: você escolhe a frequência e pode desligar quando quiser. "
                        + "Tudo continua só neste aparelho.",
                "Quero lembretes", false, new Runnable() {
                    public void run() {
                        if (Build.VERSION.SDK_INT >= 33 && !notificationPermissionGranted()) {
                            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 42);
                        } else {
                            remindersOn = true;
                            prefs.edit().putBoolean("reminders_on", true).apply();
                            scheduleReminders();
                            dirty.add(TabKind.PROFILE);
                            refreshVisible();
                            snack("Lembretes do Bibo ligados");
                        }
                    }
                });
    }

    /** Agenda o próximo check-in (18h30) conforme a frequência escolhida. */
    void scheduleReminders() {
        try {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            Intent intent = new Intent(this, CheckinReceiver.class);
            PendingIntent pi = PendingIntent.getBroadcast(this, 7001, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (!remindersOn || !notificationPermissionGranted()) {
                am.cancel(pi);
                return;
            }
            Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
            cal.set(Calendar.HOUR_OF_DAY, 18);
            cal.set(Calendar.MINUTE, 30);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            if (cal.getTimeInMillis() <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_MONTH, 1);
            if (reminderFreq == ReminderFreq.WEEKLY) {
                while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.THURSDAY) cal.add(Calendar.DAY_OF_MONTH, 1);
            } else if (reminderFreq == ReminderFreq.TWICE_WEEK) {
                while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY
                        && cal.get(Calendar.DAY_OF_WEEK) != Calendar.THURSDAY) {
                    cal.add(Calendar.DAY_OF_MONTH, 1);
                }
            }
            // snapshot do texto para o receiver (ele não conhece a UI)
            String text = checkinText(false);
            prefs.edit().putString("reminder_snapshot", text == null ? "" : text).apply();
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        } catch (Exception ignored) {
        }
    }

    // ---------- tela Memória do assistente ----------
    LinearLayout memoryListHost;

    void openMemoryScreen() {
        LinearLayout c = col();
        c.addView(overlayHeader("Memória do Bibo",
                "Planos e fatos que eu guardei conversando com você. Só neste aparelho."));
        memoryListHost = col();
        c.addView(memoryListHost);
        fillMemoryList();
        Button add = bigButton("Contar um plano novo", 1);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeOverlay();
                selectTab(TabKind.ASSISTANT);
                snack("Me conta no chat, tipo: quero viajar pra Jamaica");
            }
        });
        LinearLayout panel = col();
        panel.addView(overlayScroll(c), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panel.addView(overlayBottomBar(add));
        openOverlay(panel);
    }

    void fillMemoryList() {
        if (memoryListHost == null) return;
        memoryListHost.removeAllViews();
        List<MemoryItem> list = new ArrayList<MemoryItem>(memories);
        Collections.sort(list, new Comparator<MemoryItem>() {
            public int compare(MemoryItem a, MemoryItem b) {
                return b.lastTs > a.lastTs ? 1 : -1;
            }
        });
        if (list.isEmpty()) {
            memoryListHost.addView(emptyState(R.drawable.ic_spark, "Nada guardado ainda",
                    "Conte um plano no chat — uma viagem, uma compra, um sonho — que eu lembro e acompanho com você."));
            return;
        }
        LinearLayout group = flatGroup();
        boolean first = true;
        for (final MemoryItem mi : list) {
            if (!first) group.addView(divider());
            first = false;
            LinearLayout row = row();
            row.setPadding(dp(4), dp(13), dp(4), dp(13));
            int icon = mi.type == MemoryType.TRIP ? R.drawable.ic_arrow_up
                    : mi.type == MemoryType.PURCHASE ? R.drawable.ic_cart
                    : mi.type == MemoryType.EVENT ? R.drawable.ic_play
                    : mi.type == MemoryType.DREAM ? R.drawable.ic_spark
                    : mi.type == MemoryType.COMMITMENT ? R.drawable.ic_bell
                    : R.drawable.ic_info;
            row.addView(iconBadge(icon, MINT_SOFT, PRIMARY, 44, 21));
            LinearLayout mid = col();
            mid.setPadding(dp(13), 0, dp(8), 0);
            mid.addView(tvW(mi.title, 15.5f, INK, 700));
            addSpace(mid, 3);
            StringBuilder sub = new StringBuilder();
            sub.append(mi.state == MemoryState.ARCHIVED ? "Arquivado • "
                    : mi.state == MemoryState.DONE ? "Concluído • "
                    : mi.state == MemoryState.SAVING ? "Guardando • " : "Planejando • ");
            sub.append(mi.dateTs > 0 ? memoryWhen(mi) : "sem data");
            if (mi.budgetCents > 0) sub.append(" • ").append(money(mi.budgetCents));
            sub.append(" • ").append(mi.profileName);
            TextView s = tvW(sub.toString(), 12.5f, MUTED, 500);
            s.setLineSpacing(dp(2), 1f);
            mid.addView(s);
            row.addView(mid, weightLp());
            row.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
            pressEffect(row);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openMemoryEditSheet(mi); }
            });
            group.addView(row);
        }
        memoryListHost.addView(group);
        addSpace(memoryListHost, 18);
        TextView wipe = tvW("Apagar toda a memória", 14.5f, RED, 700);
        wipe.setGravity(Gravity.CENTER);
        wipe.setPadding(0, dp(12), 0, dp(12));
        pressEffect(wipe);
        wipe.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmSheet(R.drawable.ic_trash, "Apagar toda a memória?",
                        "Planos e fatos guardados pelo Bibo serão apagados. Caixinhas e lançamentos ficam.",
                        "Apagar memória", true, new Runnable() {
                            public void run() {
                                memories.clear();
                                dialogueStage = DialogueStage.NONE;
                                dialogueMemoryId = "";
                                save();
                                fillMemoryList();
                                snack("Memória apagada");
                                nextQueuedAction().run();
                            }
                        }, nextQueuedAction());
            }
        });
        memoryListHost.addView(wipe);
    }

    void openMemoryEditSheet(final MemoryItem mi) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(tvW(mi.title, 20, INK, 800));
                addSpace(sheet, 6);
                TextView d = tvW(memoryLine(mi) + "\nGuardado em " + dateStr(mi.createdTs)
                        + " por " + mi.profileName + ".", 14, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 16);
                final EditText title = input("Título", false);
                title.setText(mi.title);
                sheet.addView(title, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 12);
                final EditText date = input("Data, ex.: 20/12/2026 ou em dezembro", false);
                if (mi.dateTs > 0) date.setText(dateStr(mi.dateTs));
                sheet.addView(date, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 12);
                final EditText budget = input("Orçamento, ex.: 5.000,00", true);
                attachMoneyMask(budget);
                if (mi.budgetCents > 0) budget.setText(money(mi.budgetCents).replace("R$", "").trim());
                sheet.addView(budget, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 18);
                Button saveBtn = bigButton("Salvar alterações", 1);
                saveBtn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String t = title.getText().toString().trim();
                        if (t.isEmpty()) { shake(title); return; }
                        mi.title = t;
                        String dv = date.getText().toString().trim();
                        if (dv.isEmpty()) mi.dateTs = 0;
                        else {
                            long parsed = parseDateNatural(dv);
                            if (parsed > 0) mi.dateTs = parsed;
                        }
                        Long b = parseMoney(budget.getText().toString(), true);
                        mi.budgetCents = b == null ? 0 : b;
                        touchMemory(mi);
                        for (Box bx : boxes) {
                            if (bx.id.equals(mi.boxId)) {
                                if (mi.budgetCents > 0) bx.target = mi.budgetCents;
                                bx.deadlineTs = mi.dateTs;
                            }
                        }
                        save();
                        onDataChanged();
                        closeSheet(new Runnable() {
                            public void run() {
                                fillMemoryList();
                                snack("Memória atualizada");
                            }
                        });
                    }
                });
                sheet.addView(saveBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 8);
                LinearLayout actions = row();
                TextView archive = tvW(mi.state == MemoryState.ARCHIVED ? "Desarquivar" : "Arquivar", 15, PRIMARY, 700);
                archive.setGravity(Gravity.CENTER);
                archive.setPadding(0, dp(10), 0, dp(10));
                pressEffect(archive);
                archive.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        mi.state = mi.state == MemoryState.ARCHIVED
                                ? MemoryState.PLANNING : MemoryState.ARCHIVED;
                        mi.stateRaw = "";
                        touchMemory(mi);
                        closeSheet(new Runnable() {
                            public void run() { fillMemoryList(); }
                        });
                    }
                });
                actions.addView(archive, weightLp());
                TextView done = tvW("Concluir", 15, PRIMARY, 700);
                done.setGravity(Gravity.CENTER);
                done.setPadding(0, dp(10), 0, dp(10));
                pressEffect(done);
                done.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        mi.state = MemoryState.DONE; mi.stateRaw = "";
                        touchMemory(mi);
                        closeSheet(new Runnable() {
                            public void run() { fillMemoryList(); }
                        });
                    }
                });
                actions.addView(done, weightLp());
                TextView del = tvW("Apagar", 15, RED, 700);
                del.setGravity(Gravity.CENTER);
                del.setPadding(0, dp(10), 0, dp(10));
                pressEffect(del);
                del.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() {
                                confirmSheet(R.drawable.ic_trash, "Apagar esta memória?",
                                        mi.title + " sai da memória do Bibo. Caixinha e lançamentos ficam.",
                                        "Apagar", true, new Runnable() {
                                            public void run() {
                                                memories.remove(mi);
                                                save();
                                                fillMemoryList();
                                                snack("Memória apagada");
                                            }
                                        });
                            }
                        });
                    }
                });
                actions.addView(del, weightLp());
                sheet.addView(actions);
            }
        });
    }

    // ---------- v13: camada de autonomia sobre o roteador factual ----------
    String intentLabel(IntentKind intent) {
        if (intent == null) return "outra coisa";
        switch (intent) {
            case GASTOS_CATEGORIA:
            case COMPARAR_CATEGORIAS: return "quanto pesa uma categoria";
            case GASTOS_TOTAL: return "total de gastos";
            case SALDO: return "seu saldo";
            case DIA_SEMANA: return "dia da semana que mais gasta";
            case CAIXINHA_STATUS:
            case CAIXINHA_SIMULACAO: return "caixinha e quanto guardar";
            case FIXOS_STATUS:
            case FIXOS_VENCIMENTO: return "custos fixos e vencimentos";
            case RESUMO: return "resumo do mês";
            case CARTAO_FATURA: return "fatura e limite do cartão";
            case ORCAMENTO_CATEGORIA: return "orçamento por categoria";
            case CONTAS_SALDO: return "saldo por conta";
            case FLUXO_CAIXA: return "fluxo de caixa futuro";
            case ECONOMIZAR: return "onde economizar";
            case MEMORIA_APAGAR:
            case MEMORIA_CONSULTAR:
            case MEMORIA_EDITAR:
            case MEMORIA_ESQUECER:
            case MEMORIA_LISTAR:
            case MEMORIA_SALVAR:
            case PLANO_CAIXINHA:
            case PLANO_COMPRA:
            case PLANO_EVENTO:
            case PLANO_SEGURAR:
            case PLANO_SONHO:
            case PLANO_VIAGEM:
            case PLANEJAMENTO_RETOMAR: return "seus planos e memória";
            case POSSO_GASTAR: return "se cabe gastar um valor";
            case ENTRADAS: return "entradas e renda";
            case MAIOR_GASTO: return "maior gasto";
            default: return intent.key.replace('_', ' ');
        }
    }

    /** Pergunta composta: decompõe em caixinha/plano + fixos + saldo. */
    String compoundAnswer(String q, String norm) {
        boolean asksSaving = norm.contains("guard") || norm.contains("junt")
                || norm.contains("separ");
        boolean asksLeftover = norm.contains("sobr") || norm.contains("aluguel")
                || norm.contains("moradia") || norm.contains("fixo")
                || norm.contains("conta");
        if (!asksSaving || !asksLeftover) return null;
        List<String> pNames = new ArrayList<String>();
        for (Profile pr : profiles) pNames.add(pr.name);
        List<String> bNames = new ArrayList<String>();
        for (Box bx : boxes) bNames.add(bx.name);
        List<String> fNames = new ArrayList<String>();
        for (FixedCost fc : fixedCosts) fNames.add(fc.name);
        AssistantBrain.Entities e = brain().extract(q, pNames, bNames, fNames);
        if (e.moneyCents <= 0) return null;
        // alvo: caixinha citada, plano da memória ou maior caixinha
        long target = -1, saved = 0;
        String targetName = null;
        Box bx = boxByName(e.box);
        if (bx == null) {
            for (MemoryItem mi : activeMemories()) {
                String hay = AssistantBrain.normalize(mi.title + " " + mi.detail);
                boolean cited = false;
                for (String w : hay.split("\\s+")) {
                    if (w.length() > 3 && norm.contains(w)) cited = true;
                }
                if (cited && mi.budgetCents > 0) {
                    target = mi.budgetCents;
                    targetName = mi.title;
                    if (!mi.boxId.isEmpty()) {
                        for (Box b2 : boxes) if (b2.id.equals(mi.boxId)) saved = boxSaved(b2);
                    }
                    break;
                }
            }
        }
        if (bx != null) {
            target = bx.target;
            saved = boxSaved(bx);
            targetName = bx.name;
        }
        if (target <= 0 && !boxes.isEmpty()) {
            bx = boxes.get(0);
            target = bx.target;
            saved = boxSaved(bx);
            targetName = bx.name;
        }
        if (target <= 0) return null;
        long missing = Math.max(0, target - saved);
        long months = missing == 0 ? 0 : (missing + e.moneyCents - 1) / e.moneyCents;
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.add(Calendar.MONTH, (int) months);
        String when = new SimpleDateFormat("MMMM 'de' yyyy", new Locale("pt", "BR"))
                .format(cal.getTime());
        long fixedTotal = fixedMonthlyTotal();
        long pend = pendingFixedTotal();
        long income = monthIn();
        StringBuilder sb = new StringBuilder();
        sb.append("Vamos por partes. Pra ").append(targetName).append(" faltam ")
                .append(money(missing)).append(" (alvo de ").append(money(target))
                .append(", já guardados ").append(money(saved)).append("). Guardando ")
                .append(money(e.moneyCents)).append(" por mês, você chega lá em ")
                .append(months).append(months == 1 ? " mês" : " meses")
                .append(" (").append(when).append("). ");
        sb.append("Seus custos fixos somam ").append(money(fixedTotal))
                .append(" por mês");
        if (pend > 0) sb.append(", com ").append(money(pend)).append(" ainda pendentes neste mês");
        sb.append(". ");
        if (income > 0) {
            long leftover = income - fixedTotal - e.moneyCents;
            sb.append("Com as entradas deste mês (").append(money(income))
                    .append("), depois dos fixos e de guardar ").append(money(e.moneyCents))
                    .append(leftover >= 0
                            ? ", ainda sobrariam " + money(leftover) + " pro resto do mês. Cabe."
                            : ", faltariam " + money(-leftover) + " — nesse ritmo aperta; guardar um pouco menos por mês resolve.");
        } else {
            sb.append("Seu saldo atual é ").append(money(balance()))
                    .append("; quando entrarem os próximos valores eu confirmo se o ritmo cabe sem apertar os fixos.");
        }
        lastIntent = IntentKind.CAIXINHA_SIMULACAO;
        return sb.toString();
    }

    // ---------- v15: ofertas do assistente executam na confirmação ----------
    OfferKind detectOffer(String answer) {
        return AssistantBrain.detectOffer(answer);
    }

    boolean isConfirmation(String norm) {
        return AssistantBrain.isConfirmation(norm);
    }

    String savingsPlanAnswer() {
        Calendar now = Calendar.getInstance(PluggyImport.TZ_BR);
        int day = now.get(Calendar.DAY_OF_MONTH);
        int daysInMonth = now.getActualMaximum(Calendar.DAY_OF_MONTH);
        int daysLeft = Math.max(1, daysInMonth - day);
        long bal = balance(), in = monthIn(), out = monthOut(), pend = pendingFixedTotal();
        long free = bal - pend;
        StringBuilder sb = new StringBuilder();
        sb.append("Bora, plano rápido até o fim do mês (faltam ").append(daysLeft)
                .append(daysLeft == 1 ? " dia" : " dias").append("):\n");
        sb.append("• Saldo de ").append(money(bal));
        if (pend > 0) sb.append(", menos ").append(money(pend))
                .append(" de fixos pendentes, sobram ").append(money(free))
                .append(" livres");
        sb.append(".\n");
        if (free > 0) {
            sb.append("• Ritmo seguro: até ").append(money(free / daysLeft))
                    .append(" por dia daqui pra frente")
                    .append(out > 0 && day > 0
                            ? " (seu ritmo atual é " + money(out / day) + " por dia)" : "")
                    .append(".\n");
        } else {
            sb.append("• O saldo não cobre os fixos pendentes: segura o variável no zero "
                    + "até entrar dinheiro, senão o mês fecha no vermelho.\n");
        }
        Map<String, Long> byCat = monthOutByCat();
        int shown = 0;
        for (Map.Entry<String, Long> en : byCat.entrySet()) {
            if (shown >= 3 || en.getValue() <= 0) break;
            long dailyAvg = day > 0 ? en.getValue() / day : en.getValue();
            long projected = dailyAvg * daysLeft;
            long cut = Math.round(projected * 0.20);
            sb.append("• ").append(en.getKey()).append(": ").append(money(en.getValue()))
                    .append(" até agora. Segurando uns 20% do ritmo, economiza ~")
                    .append(money(cut)).append(" até o fim do mês.\n");
            shown++;
        }
        if (byCat.isEmpty()) {
            sb.append("• Ainda não há gastos lançados neste mês pra cortar — o plano aqui é "
                    + "lançar tudo que sair pra eu enxergar onde pesa.\n");
        }
        if (in > 0) sb.append("Entraram ").append(money(in)).append(" e saíram ")
                .append(money(out)).append(" no mês. ");
        sb.append("Quer que eu acompanhe esse ritmo e te avise se sair da linha?");
        return sb.toString();
    }

    String monthSummaryAnswer() {
        long in = monthIn(), out = monthOut(), pend = pendingFixedTotal();
        StringBuilder sb = new StringBuilder("Resumo do mês, ").append(firstName()).append(": ");
        sb.append("entraram ").append(money(in)).append(", saíram ").append(money(out))
                .append(", sobra de ").append(money(in - out)).append(". ");
        Map<String, Long> byCat = monthOutByCat();
        if (!byCat.isEmpty()) {
            Map.Entry<String, Long> top = byCat.entrySet().iterator().next();
            sb.append("Onde mais pesa é ").append(top.getKey()).append(" (")
                    .append(money(top.getValue())).append("). ");
        }
        if (pend > 0) sb.append("Ainda faltam ").append(money(pend)).append(" de fixos. ");
        sb.append("Saldo atual: ").append(money(balance())).append(".");
        return sb.toString();
    }

    String executeOffer(OfferKind offer, String norm) {
        if (offer == OfferKind.PLANO_SEGURAR) {
            pendingOffer = OfferKind.ACOMPANHAR_RITMO;
            return savingsPlanAnswer();
        }
        if (offer == OfferKind.ACOMPANHAR_RITMO) {
            return "Fechado: quando você abrir o chat eu confiro o ritmo do dia contra o plano "
                    + "e te aviso se estiver gastando acima do seguro. E os lembretes em Perfil, "
                    + "Bibo, chamam você de vez em quando sem spam.";
        }
        if (offer == OfferKind.RESUMO_MES) return monthSummaryAnswer();
        if (offer == OfferKind.DETALHE_FIXOS) {
            if (norm.contains("resumo")) return monthSummaryAnswer();
            List<FixedCost> pend = pendingFixedThisMonth();
            if (pend.isEmpty()) return "Fixos do mês: tudo pago. Total fixo de "
                    + money(fixedMonthlyTotal()) + " por mês.";
            StringBuilder sb = new StringBuilder("Fixos pendentes deste mês:\n");
            for (FixedCost fc : pend) {
                sb.append("• ").append(fc.name).append(": ").append(money(fc.cents))
                        .append(", vence dia ").append(fc.day)
                        .append(" (").append(fixedResponsible(fc)).append(")\n");
            }
            sb.append("Total a pagar: ").append(money(pendingFixedTotal()))
                    .append(". Quando pagar, é só falar “paguei ").append(pend.get(0).name)
                    .append("” que eu marco.");
            return sb.toString();
        }
        if (offer == OfferKind.ONDE_FOI || offer == OfferKind.DETALHE_CATEGORIA) {
            Map<String, Long> byCat = monthOutByCat();
            long out = monthOut();
            if (byCat.isEmpty() || out <= 0) return "Neste mês ainda não saiu nada lançado, "
                    + firstName() + ". Saldo de " + money(balance()) + ".";
            StringBuilder sb = new StringBuilder("Onde o dinheiro foi neste mês (")
                    .append(money(out)).append(" no total):\n");
            int i = 0;
            for (Map.Entry<String, Long> en : byCat.entrySet()) {
                if (i++ >= 5) break;
                sb.append("• ").append(en.getKey()).append(": ").append(money(en.getValue()))
                        .append(" (").append(Math.round(en.getValue() * 100.0 / out)).append("%)\n");
            }
            sb.append("Quer que eu monte um plano rápido de onde dá pra segurar até o fim do mês?");
            pendingOffer = OfferKind.PLANO_SEGURAR;
            return sb.toString();
        }
        if (offer == OfferKind.RITMO_PLANO) {
            for (MemoryItem mi : activeMemories()) {
                if (mi.budgetCents <= 0 || mi.boxId.isEmpty()
                        || mi.dateTs <= System.currentTimeMillis()) continue;
                for (Box b : boxes) {
                    if (!b.id.equals(mi.boxId)) continue;
                    long missing = Math.max(0, mi.budgetCents - boxSaved(b));
                    long monthsLeft = Math.max(1, Math.round(
                            (mi.dateTs - System.currentTimeMillis()) / (30.0 * 24 * 3600 * 1000)));
                    return "Ritmo pra " + mi.title + ": faltam " + money(missing) + " em "
                            + monthsLeft + (monthsLeft == 1 ? " mês" : " meses") + ", ou seja "
                            + money(missing / monthsLeft) + " por mês (uns "
                            + money(missing / monthsLeft / 4) + " por semana). "
                            + "É só falar “guarda " + moneyCompact(missing / monthsLeft)
                            + " na caixinha " + b.name + "” quando for guardar que eu lanço.";
                }
            }
            pendingOffer = OfferKind.ACOMPANHAR_RITMO;
            return savingsPlanAnswer();
        }
        if (offer == OfferKind.RETOMAR_PLANO) {
            forcedIntent = IntentKind.PLANEJAMENTO_RETOMAR;
            String ans = assistantAnswerInner("como tá o planejamento");
            forcedIntent = null;
            return ans;
        }
        if (offer == OfferKind.SUGESTOES) {
            // v16: confirmação após a mensagem de capacidades entrega algo
            // concreto (onde pesa + plano), nunca encerra genérico
            Map<String, Long> byCat = monthOutByCat();
            if (byCat.isEmpty()) return monthSummaryAnswer();
            Map.Entry<String, Long> top = byCat.entrySet().iterator().next();
            pendingOffer = OfferKind.PLANO_SEGURAR;
            return "Então bora pelo que mais pesa: " + top.getKey() + " levou "
                    + money(top.getValue()) + " neste mês. Quer que eu monte um plano "
                    + "rápido de onde dá pra segurar até o fim do mês?";
        }
        if (offer == OfferKind.LEMBRETE_PAGAR) {
            return "Combinado: quando pagar, fala aqui “paguei o aluguel” (ou o nome do custo) "
                    + "que eu marco como pago e lanço no extrato na hora.";
        }
        return monthSummaryAnswer();
    }


    List<String> profileNames() {
        List<String> names = new ArrayList<String>();
        for (Profile pr : profiles) names.add(pr.name);
        return names;
    }

    long[] profileSpent() {
        long[] v = new long[profiles.size()];
        for (int i = 0; i < profiles.size(); i++) v[i] = monthOutOf(profiles.get(i).id);
        return v;
    }

    long[] profileBrought() {
        long[] v = new long[profiles.size()];
        for (int i = 0; i < profiles.size(); i++) v[i] = monthInOf(profiles.get(i).id);
        return v;
    }

    /**
     * Perguntas de motivo (1.0.2): "pq Fernando gastou mais?" pede a
     * causa nos lançamentos, não confirmação. Roda antes do comparativo
     * para motivo nunca virar "isso, foi X". Retorna null se não for
     * pergunta de motivo sobre os dados.
     */
    String whyAnswer(String norm) {
        if (!ComparativeBrain.isWhy(norm)) return null;
        int dir = ComparativeBrain.direction(norm, lastCompDir);

        // caixinha longe da meta
        if (norm.contains("caixinha") || norm.contains("meta")
                || norm.contains("objetivo")) {
            Box citedBox = null;
            for (Box bx : boxes) {
                if (norm.contains(AssistantBrain.normalize(bx.name))) citedBox = bx;
            }
            if (citedBox == null && !boxes.isEmpty()) {
                // a mais longe da meta, em %
                long worst = Long.MAX_VALUE;
                for (Box bx : boxes) {
                    long pct = bx.target > 0 ? boxSaved(bx) * 100 / bx.target : 0;
                    if (pct < worst) { worst = pct; citedBox = bx; }
                }
            }
            if (citedBox != null) {
                int deposits = 0;
                long lastDep = 0;
                long lastTs = 0;
                for (Tx t : txs) {
                    if (t.kind == TxKind.BOX && citedBox.id.equals(t.refId)
                            && !t.income) {
                        deposits++;
                        if (t.ts >= lastTs) { lastTs = t.ts; lastDep = t.cents; }
                    }
                }
                int monthsLeft = 0;
                if (citedBox.deadlineTs > System.currentTimeMillis()) {
                    monthsLeft = (int) Math.max(1, Math.round(
                            (citedBox.deadlineTs - System.currentTimeMillis())
                                    / (30.0 * 24 * 3600 * 1000)));
                }
                lastIntent = IntentKind.CAIXINHA_STATUS;
                return ComparativeBrain.whyBox(citedBox.name, boxSaved(citedBox),
                        citedBox.target, deposits, lastDep, monthsLeft);
            }
        }

        // saldo caiu
        if (norm.contains("saldo")) {
            List<ComparativeBrain.Item> cats = new ArrayList<ComparativeBrain.Item>();
            for (Map.Entry<String, Long> en : monthOutByCat().entrySet()) {
                cats.add(new ComparativeBrain.Item(en.getKey(), en.getValue()));
            }
            lastIntent = IntentKind.SALDO;
            return ComparativeBrain.whyBalance(balance(), monthIn(), monthOut(),
                    pendingFixedTotal(), cats);
        }

        // categoria que pesa (nome citado ou "categoria")
        String citedCat = null;
        for (String cat : monthOutByCat().keySet()) {
            if (norm.contains(AssistantBrain.normalize(cat))) citedCat = cat;
        }
        if (citedCat != null || (norm.contains("categoria")
                && (norm.contains("pesa") || norm.contains("pesando")
                || norm.contains("caro") || norm.contains("gast")))) {
            if (citedCat == null && !monthOutByCat().isEmpty()) {
                citedCat = monthOutByCat().keySet().iterator().next();
            }
            if (citedCat != null) {
                long total = 0;
                int count = 0;
                Tx biggest = null;
                Map<String, Long> byPerson = new HashMap<String, Long>();
                for (Tx t : txs) {
                    if (!t.income && sameMonth(t.ts) && countable(t)
                            && citedCat.equals(t.cat)) {
                        total += t.cents;
                        count++;
                        if (biggest == null || t.cents > biggest.cents) biggest = t;
                        Long v = byPerson.get(t.profileName);
                        byPerson.put(t.profileName, (v == null ? 0 : v) + t.cents);
                    }
                }
                String topPerson = null;
                long topCents = 0;
                for (Map.Entry<String, Long> en : byPerson.entrySet()) {
                    if (en.getValue() > topCents) {
                        topCents = en.getValue();
                        topPerson = en.getKey();
                    }
                }
                lastIntent = IntentKind.COMPARAR_CATEGORIAS;
                return ComparativeBrain.whyCategory(citedCat, total, monthOut(),
                        count, biggest == null ? null : biggest.desc,
                        biggest == null ? 0 : biggest.cents, topPerson, topCents);
            }
        }

        // pessoa: citada, ou extremo na direção, ou quem está usando
        Profile citedProfile = null;
        for (Profile pr : profiles) {
            if (norm.contains(AssistantBrain.normalize(pr.name))) citedProfile = pr;
        }
        boolean personWhy = citedProfile != null || norm.contains("quem")
                || norm.contains("gast") || norm.contains("tanto");
        if (personWhy && !norm.contains("mes")) {
            Profile subject = citedProfile;
            if (subject == null && profiles.size() >= 2
                    && dir != ComparativeBrain.NONE) {
                long[] spent = profileSpent();
                List<ComparativeBrain.Item> items =
                        new ArrayList<ComparativeBrain.Item>();
                for (int i = 0; i < profiles.size(); i++) {
                    items.add(new ComparativeBrain.Item(profiles.get(i).name, spent[i]));
                }
                subject = profiles.get(ComparativeBrain.extremeIndex(items, dir));
            }
            if (subject == null) subject = activeProfile();
            // premissa errada: citou quem não é o extremo pedido
            if (citedProfile != null && dir != ComparativeBrain.NONE
                    && profiles.size() >= 2) {
                long[] spent = profileSpent();
                List<ComparativeBrain.Item> items =
                        new ArrayList<ComparativeBrain.Item>();
                for (int i = 0; i < profiles.size(); i++) {
                    items.add(new ComparativeBrain.Item(profiles.get(i).name, spent[i]));
                }
                int win = ComparativeBrain.extremeIndex(items, dir);
                if (!profiles.get(win).id.equals(citedProfile.id)
                        && spent[win] != monthOutOf(citedProfile.id)) {
                    subject = profiles.get(win);
                    String prefix = "Na verdade quem gastou "
                            + (dir == ComparativeBrain.LESS ? "menos" : "mais")
                            + " foi " + subject.name + ", não "
                            + citedProfile.name + " (" + money(monthOutOf(citedProfile.id))
                            + "). ";
                    return prefix + whyPersonText(subject, dir);
                }
            }
            lastIntent = IntentKind.COMPARAR_PESSOAS;
            if (dir != ComparativeBrain.NONE) {
                lastCompFamily = ComparativeFamily.PESSOA;
                lastCompDir = dir;
                lastCompIncome = false;
            }
            return whyPersonText(subject, dir);
        }

        // mês caro / gastou tanto no mês
        if (norm.contains("mes") || norm.contains("tanto")
                || norm.contains("caro")) {
            Calendar prev = Calendar.getInstance(PluggyImport.TZ_BR);
            prev.add(Calendar.MONTH, -1);
            long prevOut = 0;
            for (Tx t : txs) {
                if (t.income || !countable(t)) continue;
                Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
                c.setTimeInMillis(t.ts);
                if (c.get(Calendar.YEAR) == prev.get(Calendar.YEAR)
                        && c.get(Calendar.MONTH) == prev.get(Calendar.MONTH)) {
                    prevOut += t.cents;
                }
            }
            Tx biggest = null;
            for (Tx t : txs) {
                if (!t.income && sameMonth(t.ts) && countable(t)
                        && (biggest == null || t.cents > biggest.cents)) {
                    biggest = t;
                }
            }
            List<ComparativeBrain.Item> cats = new ArrayList<ComparativeBrain.Item>();
            for (Map.Entry<String, Long> en : monthOutByCat().entrySet()) {
                cats.add(new ComparativeBrain.Item(en.getKey(), en.getValue()));
            }
            lastIntent = IntentKind.MES_MAIS_CARO;
            return ComparativeBrain.whyMonth(monthOut(), prevOut, cats,
                    biggest == null ? null : biggest.desc,
                    biggest == null ? 0 : biggest.cents);
        }
        return null;
    }

    /** Monta os dados da pessoa e compõe a explicação do motivo. */
    String whyPersonText(Profile subject, int dir) {
        Map<String, Long> byCat = new HashMap<String, Long>();
        Tx biggest = null;
        int count = 0;
        java.util.Set<String> days = new java.util.HashSet<String>();
        for (Tx t : txs) {
            if (!t.income && sameMonth(t.ts) && countable(t)
                    && subject.id.equals(t.profileId)) {
                Long v = byCat.get(t.cat);
                byCat.put(t.cat, (v == null ? 0 : v) + t.cents);
                count++;
                Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
                c.setTimeInMillis(t.ts);
                days.add(c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR));
                if (biggest == null || t.cents > biggest.cents) biggest = t;
            }
        }
        List<ComparativeBrain.Item> cats = new ArrayList<ComparativeBrain.Item>();
        for (Map.Entry<String, Long> en : byCat.entrySet()) {
            cats.add(new ComparativeBrain.Item(en.getKey(), en.getValue()));
        }
        cats = ComparativeBrain.sorted(cats, ComparativeBrain.MORE);
        String otherName = null;
        long otherSpent = 0;
        for (Profile pr : profiles) {
            if (!pr.id.equals(subject.id)
                    && (otherName == null || monthOutOf(pr.id) > otherSpent)) {
                otherName = pr.name;
                otherSpent = monthOutOf(pr.id);
            }
        }
        return ComparativeBrain.whyPerson(subject.name, monthOutOf(subject.id),
                cats, biggest == null ? null : biggest.desc,
                biggest == null ? 0 : biggest.cents, count, days.size(),
                otherName, otherSpent, dir);
    }

    /**
     * Comparativos com direção e contexto (1.0.1). Retorna null quando a
     * pergunta não é comparativa, deixando o fluxo normal seguir.
     */
    String comparativeAnswer(String q, String norm) {
        int dir = ComparativeBrain.direction(norm, lastCompDir);
        boolean opposite = norm.contains("contrario") || norm.contains("oposto")
                || norm.contains("inverso") || norm.contains("outro lado");
        boolean pronoun = norm.equals("e ela") || norm.equals("e ele")
                || norm.equals("e a outra") || norm.equals("e o outro");
        boolean continuation = opposite || pronoun
                || norm.startsWith("e quem") || norm.startsWith("e qual");

        // ---- pessoas: quem gastou/trouxe mais ou menos ----
        boolean personMetric = norm.contains("gast") || norm.contains("trouxe")
                || norm.contains("entr") || norm.contains("receb") || norm.contains("ganh");
        boolean personAsk = dir != ComparativeBrain.NONE && personMetric
                && (norm.contains("quem") || norm.contains("qual de")
                || norm.contains("qual dos") || continuation);
        String cited = null;
        for (Profile pr : profiles) {
            if (norm.contains(AssistantBrain.normalize(pr.name))) cited = pr.name;
        }
        boolean personConfirm = dir != ComparativeBrain.NONE && personMetric
                && cited != null && !norm.contains("quem");
        if ((personAsk || personConfirm || (pronoun && lastCompFamily == ComparativeFamily.PESSOA))
                && profiles.size() >= 2) {
            boolean income = (norm.contains("trouxe") || norm.contains("entr")
                    || norm.contains("receb") || norm.contains("ganh"))
                    && !norm.contains("gast");
            if (continuation && !norm.contains("gast") && !norm.contains("trouxe")
                    && !norm.contains("entr")) income = lastCompIncome;
            int useDir = dir == ComparativeBrain.NONE
                    ? (lastCompDir == ComparativeBrain.MORE
                    ? ComparativeBrain.LESS : ComparativeBrain.MORE) : dir;
            String ans;
            if (personConfirm) {
                ans = ComparativeBrain.confirmPerson(profileNames(), profileSpent(),
                        profileBrought(), income, useDir, norm);
            } else if (pronoun) {
                // "e ela?" depois de "quem gastou mais?": responde a outra
                // pessoa pelo nome, com o valor e a posição dela.
                List<ComparativeBrain.Item> items = new ArrayList<ComparativeBrain.Item>();
                long[] vals = income ? profileBrought() : profileSpent();
                for (int i = 0; i < profiles.size(); i++) {
                    items.add(new ComparativeBrain.Item(profiles.get(i).name, vals[i]));
                }
                int prevWin = ComparativeBrain.extremeIndex(items, lastCompDir);
                String other = null;
                for (int i = 0; i < profiles.size(); i++) {
                    if (i != prevWin) { other = profiles.get(i).name; break; }
                }
                ans = other == null ? null : ComparativeBrain.confirmPerson(
                        profileNames(), profileSpent(), profileBrought(), income,
                        useDir, AssistantBrain.normalize(other));
            } else {
                ans = ComparativeBrain.personAnswer(profileNames(), profileSpent(),
                        profileBrought(), income, useDir);
            }
            if (ans != null) {
                lastCompFamily = ComparativeFamily.PESSOA;
                lastCompDir = useDir;
                lastCompIncome = income;
                lastIntent = IntentKind.COMPARAR_PESSOAS;
                return ans;
            }
        }

        // ---- categoria que mais/menos pesa ----
        boolean categoryAsk = dir != ComparativeBrain.NONE
                && (norm.contains("categoria") || norm.contains("onde")
                || norm.contains("em que") || norm.contains("o que"))
                && (norm.contains("pesa") || norm.contains("pesando")
                || norm.contains("gast") || norm.contains("dinheiro"))
                && !norm.contains("quem") && !norm.contains("dia")
                && !norm.contains("semana") && !norm.contains("mes ");
        if (categoryAsk || (opposite && lastCompFamily == ComparativeFamily.CATEGORIA)) {
            Map<String, Long> byCat = monthOutByCat();
            if (!byCat.isEmpty()) {
                List<ComparativeBrain.Item> items = new ArrayList<ComparativeBrain.Item>();
                for (Map.Entry<String, Long> en : byCat.entrySet()) {
                    items.add(new ComparativeBrain.Item(en.getKey(), en.getValue()));
                }
                int useDir = dir == ComparativeBrain.NONE ? ComparativeBrain.MORE : dir;
                lastCompFamily = ComparativeFamily.CATEGORIA;
                lastCompDir = useDir;
                lastIntent = IntentKind.COMPARAR_CATEGORIAS;
                return ComparativeBrain.rankingAnswer("Categoria", items, useDir, false,
                        "A categoria que mais pesa neste mês",
                        "A categoria que menos pesa neste mês");
            }
        }

        // ---- dia da semana mais/menos caro ----
        if (dir != ComparativeBrain.NONE && (norm.contains("dia") || norm.contains("semana"))
                && (norm.contains("gast") || norm.contains("caro") || norm.contains("barato")
                || norm.contains("economico") || norm.contains("leve"))) {
            lastCompFamily = ComparativeFamily.DIA;
            lastCompDir = dir;
            lastIntent = IntentKind.DIA_SEMANA;
            return weekdayAnswer(dir);
        }
        if (opposite && lastCompFamily == ComparativeFamily.DIA) {
            lastCompDir = dir;
            return weekdayAnswer(dir);
        }

        // ---- mês mais/menos caro (ou que mais/menos sobrou) ----
        if (dir != ComparativeBrain.NONE && norm.contains("mes")
                && (norm.contains("caro") || norm.contains("barato")
                || norm.contains("gast") || norm.contains("sobr"))) {
            lastCompFamily = ComparativeFamily.MES;
            lastCompDir = dir;
            lastIntent = IntentKind.MES_MAIS_CARO;
            return monthRecordAnswer(dir, norm.contains("sobr"));
        }
        if (opposite && lastCompFamily == ComparativeFamily.MES) {
            lastCompDir = dir;
            return monthRecordAnswer(dir, false);
        }

        // ---- caixinha mais perto/longe da meta ----
        if (norm.contains("caixinha")
                && (norm.contains("perto") || norm.contains("longe")
                || norm.contains("distante") || norm.contains("meta")
                || norm.contains("objetivo")) && dir != ComparativeBrain.NONE
                && boxes.size() >= 2) {
            List<ComparativeBrain.Item> items = new ArrayList<ComparativeBrain.Item>();
            for (Box bx : boxes) {
                long pct = bx.target > 0 ? Math.min(100, boxSaved(bx) * 100 / bx.target) : 0;
                items.add(new ComparativeBrain.Item(bx.name, pct));
            }
            lastCompFamily = ComparativeFamily.CAIXINHA;
            lastCompDir = dir;
            lastIntent = IntentKind.CAIXINHA_STATUS;
            return ComparativeBrain.rankingAnswer("Caixinha", items, dir, true,
                    "A caixinha mais perto da meta", "A caixinha mais longe da meta");
        }

        // ---- conta com maior/menor saldo ----
        if (norm.contains("conta") && norm.contains("saldo")
                && dir != ComparativeBrain.NONE
                && features().accounts.size() >= 2) {
            List<ComparativeBrain.Item> items = new ArrayList<ComparativeBrain.Item>();
            for (BolsoFeatures.Account ac : features().accounts) {
                items.add(new ComparativeBrain.Item(ac.name, features().accountBalance(ac.id)));
            }
            lastCompFamily = ComparativeFamily.CONTA;
            lastCompDir = dir;
            lastIntent = IntentKind.CONTAS_SALDO;
            return ComparativeBrain.rankingAnswer("Conta", items, dir, false,
                    "A conta com maior saldo", "A conta com menor saldo");
        }
        return null;
    }

    String assistantAnswer(String q) {
        String norm = AssistantBrain.normalize(q);
        // v15: confirmação de oferta pendente executa a ação oferecida
        if (pendingOffer != null && dialogueStage == DialogueStage.NONE
                && (pendingClarifyIntents == null || pendingClarifyIntents.isEmpty())) {
            if (isConfirmation(norm)) {
                OfferKind offer = pendingOffer;
                pendingOffer = null;
                String ans = executeOffer(offer, norm);
                if (pendingOffer == null) pendingOffer = detectOffer(ans);
                lastQuestion = q;
                lastAssistantAnswer = ans;
                return ans;
            }
            // mudou de assunto ou recusou: a oferta expira
            pendingOffer = null;
        }
        // escolha de clarificação anterior ("1", "2" ou o rótulo tocado)
        if (pendingClarifyIntents != null && !pendingClarifyIntents.isEmpty()) {
            int choice = -1;
            String t = norm.trim();
            if (t.equals("1") || t.equals("primeira") || t.equals("primeiro")) choice = 0;
            else if (t.equals("2") || t.equals("segunda") || t.equals("segundo")) choice = 1;
            else if (t.equals("3") || t.equals("terceira") || t.equals("terceiro")) choice = 2;
            else {
                for (int i = 0; i < pendingClarifyIntents.size(); i++) {
                    if (AssistantBrain.normalize(intentLabel(pendingClarifyIntents.get(i))).equals(t))
                        choice = i;
                }
            }
            if (choice >= 0 && choice < pendingClarifyIntents.size()) {
                IntentKind chosen = pendingClarifyIntents.get(choice);
                String original = pendingClarifyQuestion;
                pendingClarifyIntents = null;
                pendingClarifyQuestion = null;
                brain().learnPersonal(original, chosen);
                savePersonalLearning();
                learnPrototype(original, chosen.key, "clarificacao");
                forcedIntent = chosen;
                String ans = assistantAnswerInner(original);
                forcedIntent = null;
                lastQuestion = original;
                lastAssistantAnswer = ans;
                return "Entendi, obrigado por confirmar — aprendi aqui no aparelho. " + ans;
            }
            pendingClarifyIntents = null;
            pendingClarifyQuestion = null;
        }
        // correção explícita: aprende localmente e reinterpreta
        boolean explicitCorrection = norm.startsWith("nao era isso")
                || norm.startsWith("quis dizer") || norm.contains("nao foi isso");
        if (explicitCorrection && lastQuestion != null) {
            List<String> empty = new ArrayList<String>();
            AssistantBrain.Entities ce = brain().extract(q, empty, empty, empty);
            IntentKind corrected = !ce.categories.isEmpty()
                    ? IntentKind.COMPARAR_CATEGORIAS : lastIntent;
            if (corrected != null) {
                brain().learnPersonal(lastQuestion, corrected);
                savePersonalLearning();
                learnPrototype(lastQuestion, corrected.key, "correcao");
                forcedIntent = corrected;
                String ans = assistantAnswerInner(q);
                forcedIntent = null;
                lastQuestion = q;
                lastAssistantAnswer = ans;
                return "Foi mal, corrigido — e aprendi pra próxima. " + ans;
            }
        }
        if ((norm.equals("isso mesmo") || norm.equals("acertou")
                || norm.equals("era isso")) && lastQuestion != null && lastIntent != null) {
            brain().learnPersonal(lastQuestion, lastIntent);
            savePersonalLearning();
            learnPrototype(lastQuestion,
                    lastIntentName.isEmpty() ? lastIntent.key : lastIntentName,
                    "confirmacao");
            String ans = pick("Boa, registrei aqui no aparelho pra acertar mais fácil da próxima.",
                    "Perfeito, aprendi com essa. Quer ver mais algum número?");
            lastQuestion = q;
            lastAssistantAnswer = ans;
            return ans;
        }
        // 1.8.0: linguagem informal — abreviações expandidas, ações sem
        // conector, verbo implícito e ambiguidade que pergunta em vez
        // de ignorar valor. Diálogo de plano em curso não é roubado.
        if (!inMultiIntent && !inInformal && dialogueStage == DialogueStage.NONE) {
            // 1.9.0: desejo/hipótese não é lançamento ("estava
            // pensando em gastar 200" != "gastei 200").
            BiboFrame.Frame frame = BiboFrame.build(q, "", 0);
            lastFrame = frame;
            if (frame.modality == BiboFrame.Modality.DESEJO
                    && frame.direction == BiboFrame.Direction.SAIDA
                    && q.matches(".*\\d.*")) {
                String ans = "Entendi como ideia, não lancei nada. "
                        + "Se quiser, eu simulo o impacto antes de tu "
                        + "decidir — é só pedir **simula** com o valor.";
                lastQuestion = q;
                lastAssistantAnswer = ans;
                return ans;
            }
            String follow = informalClarificationFollowUp(q, norm);
            if (follow != null) return follow;
            InformalFinance.Result informal = InformalFinance.parse(q);
            String informalAns = informalAnswer(q, informal);
            if (informalAns != null) return informalAns;
            // cortesia/abreviação não rouba a pergunta: "obrigado bibo
            // qnt sobrou" segue como "quanto sobrou" no caminho normal
            if (informal.courtesy && !informal.questions.isEmpty()) {
                StringBuilder onlyQ = new StringBuilder();
                for (InformalFinance.Question iq : informal.questions) {
                    if (onlyQ.length() > 0) onlyQ.append(' ');
                    onlyQ.append(iq.text);
                }
                q = onlyQ.toString();
                norm = AssistantBrain.normalize(q);
            } else {
                q = InformalFinance.expandAbbreviations(q);
                norm = AssistantBrain.normalize(q);
            }
        }
        // 1.6.0: múltiplas intenções numa mensagem só. Segmenta e
        // responde parte por parte pelo caminho normal; intenção única
        // não muda em nada.
        if (!inMultiIntent) {
            String multi = multiIntentAnswer(q);
            if (multi != null) return multi;
        }
        // 1.7.0: fluxo genérico do mês antes de qualquer recorte
        String flow = flowAnswer(q);
        if (flow != null) {
            pendingOffer = detectOffer(flow);
            lastQuestion = q;
            lastAssistantAnswer = flow;
            return flow;
        }
        // 1.0.2: pergunta de motivo ("pq X gastou mais?") responde a
        // causa nos lançamentos, nunca confirmação — antes do
        // comparativo, que via nome + direção e confirmava.
        String why = whyAnswer(norm);
        if (why != null) {
            pendingOffer = detectOffer(why);
            lastQuestion = q;
            lastAssistantAnswer = why;
            return why;
        }
        // 1.0.1: comparativos com direção (mais/menos), confirmação com
        // entidade e continuações — antes do classificador, que não
        // distingue "menos" de "mais" e repetia o template.
        String comparative = comparativeAnswer(q, norm);
        if (comparative != null) {
            pendingOffer = detectOffer(comparative);
            lastQuestion = q;
            lastAssistantAnswer = comparative;
            return comparative;
        }
        // raciocínio composto com ferramentas internas
        String compound = compoundAnswer(q, norm);
        if (compound != null) {
            pendingOffer = detectOffer(compound);
            lastQuestion = q;
            lastAssistantAnswer = compound;
            return compound;
        }
        // v14: contas, cartão, orçamento e fluxo de caixa (ferramentas internas)
        String featureAns = features().featureAnswer(q, norm);
        if (featureAns != null) {
            pendingOffer = detectOffer(featureAns);
            lastQuestion = q;
            lastAssistantAnswer = featureAns;
            return featureAns;
        }
        // 1.5.0: intenções novas do Bibo (análise, cálculo, educação,
        // ajuda e social), só com confiança e margem.
        String expansion = expansionAnswer(q, norm);
        if (expansion != null) {
            pendingOffer = detectOffer(expansion);
            lastQuestion = q;
            lastAssistantAnswer = expansion;
            return expansion;
        }
        // família do erro do print: comparativo por categoria nunca vira dia da semana
        List<String> emptyNames = new ArrayList<String>();
        AssistantBrain.Entities probe = brain().extract(q, emptyNames, emptyNames, emptyNames);
        boolean categoryComparative = !probe.categories.isEmpty()
                && (norm.contains("mais") || norm.contains("pesando")
                || norm.contains("pesa") || norm.contains("comendo")
                || norm.contains("devora") || norm.contains("consome"))
                && !norm.contains("dia") && !norm.contains("semana");
        boolean categoryRanking = probe.categories.isEmpty()
                && (norm.contains("qual categoria") || norm.contains("em que eu gasto mais")
                || norm.contains("onde eu mais gasto") || norm.contains("dinheiro vai mais")
                || norm.contains("onde gastei mais") || norm.contains("onde gasto mais")
                || norm.contains("em que gastei mais") || norm.contains("em que mais gasto")
                || norm.contains("onde meu dinheiro") || norm.contains("categoria que mais")
                || norm.contains("maior categoria") || norm.contains("o que mais pesa")
                || norm.contains("qual gasto mais pesa") || norm.contains("onde vai meu dinheiro"))
                && !norm.contains("dia") && !norm.contains("semana") && !norm.contains("pessoa")
                && !norm.contains("quem");
        // maior gasto (lançamento único) também responde direto, sem clarificação
        boolean biggestTx = norm.contains("maior gasto") || norm.contains("maior despesa")
                || norm.contains("compra mais cara") || norm.contains("gasto mais caro")
                || norm.contains("maior valor que saiu");
        if (biggestTx && !categoryRanking) forcedIntent = IntentKind.MAIOR_GASTO;
        if (categoryComparative || categoryRanking) forcedIntent = IntentKind.COMPARAR_CATEGORIAS;
        // guardas da rodada de estresse: esquecer plano e dia da semana
        if ((norm.contains("esquec") || norm.contains("apaga"))
                && (norm.contains("viagem") || norm.contains("plano")
                || norm.contains("memoria") || norm.contains("isso"))) {
            forcedIntent = IntentKind.MEMORIA_ESQUECER;
        }
        if ((norm.contains("que dia") || norm.contains("qual dia"))
                && (norm.contains("gast") || norm.contains("sai")
                || norm.contains("dinheiro") || norm.contains("caro"))) {
            forcedIntent = IntentKind.DIA_SEMANA;
        }

        String answer = assistantAnswerInner(q);
        forcedIntent = null;

        // autoconfiança: se o modelo ficou inseguro, oferece interpretações
        if (answer != null && answer.startsWith("__CLARIFY__")) {
            String[] parts = answer.split("\\|");
            pendingClarifyQuestion = q;
            pendingClarifyIntents = new ArrayList<IntentKind>();
            StringBuilder sb = new StringBuilder(
                    "Quero acertar em vez de chutar. Você quis dizer:");
            for (int i = 1; i < parts.length && i <= 3; i++) {
                IntentKind clarifyKind = IntentKind.fromKey(parts[i]);
                pendingClarifyIntents.add(clarifyKind);
                sb.append("\n").append(i).append(") ")
                        .append(intentLabel(clarifyKind));
            }
            sb.append("\nToca numa opção aqui embaixo ou responde o número — eu aprendo com a escolha.");
            answer = sb.toString();
            lastQuestion = q;
            lastAssistantAnswer = answer;
            return answer;
        }
        // enriquecimento generativo seguro (só linguagem, sem fato novo)
        answer = enrichGenerative(answer, q);
        // anti-repetição: mesma resposta para pergunta diferente não sai
        // igual — recompõe com foco no número, sem fingir que conferiu.
        if (answer != null && answer.equals(lastAssistantAnswer)
                && lastQuestion != null && !q.equals(lastQuestion)) {
            answer = "É o mesmo número da pergunta anterior, " + firstName() + ": "
                    + Character.toLowerCase(answer.charAt(0)) + answer.substring(1);
        }
        pendingOffer = detectOffer(answer);
        lastQuestion = q;
        lastAssistantAnswer = answer;
        return answer;
    }

    /** Acrescenta uma frase gerada pelo GRU em respostas sociais/conceituais. */
    String enrichGenerative(String answer, String q) {
        if (answer == null || lastIntent == null) return answer;
        GenerativeTopic topic = null;
        if (lastIntent == IntentKind.SAUDACAO
                || lastIntent == IntentKind.COMO_ESTA
                || lastIntent == IntentKind.ELOGIO
                || lastIntent == IntentKind.AGRADECIMENTO)
            topic = GenerativeTopic.SOCIAL;
        else if (lastIntent == IntentKind.MOTIVACAO
                || lastIntent == IntentKind.FRUSTRACAO)
            topic = GenerativeTopic.MOTIVACAO;
        else if (lastIntent == IntentKind.CONCEITO_CAIXINHA
                || lastIntent == IntentKind.CONCEITO_FIXO
                || lastIntent == IntentKind.CONCEITO_META
                || lastIntent == IntentKind.ECONOMIZAR)
            topic = GenerativeTopic.FINANCAS;
        else if (lastIntent == IntentKind.AJUDA
                || lastIntent == IntentKind.QUEM_E_VOCE
                || lastIntent == IntentKind.PERDIDO)
            topic = GenerativeTopic.EXPLICACAO;
        if (topic == null) return answer;
        // nem sempre: variação natural, determinística por pergunta+dia
        long seed = (q + DayKeys.keyString(todayKey())).hashCode();
        if (Math.abs(seed % 10) >= 7) return answer;
        try {
            String gen = generative().generate(topic, null, seed);
            if (gen == null) return answer;
            // verificador de fatos: trecho gerado sem fato autorizado
            // (nenhum número) ou é descartado inteiro.
            if (!BiboFactCheck.generatedTextIsGrounded(gen, null, null))
                return answer;
            String genNorm = AssistantBrain.normalize(gen);
            if (AssistantBrain.normalize(answer).contains(
                    genNorm.substring(0, Math.min(30, genNorm.length())))) return answer;
            return answer + " " + gen;
        } catch (Exception e) {
            return answer;
        }
    }

    String assistantAnswerInner(String q) {
        AssistantBrain b = brain();
        List<String> pNames = new ArrayList<String>();
        for (Profile pr : profiles) pNames.add(pr.name);
        List<String> bNames = new ArrayList<String>();
        for (Box bx : boxes) bNames.add(bx.name);
        List<String> fNames = new ArrayList<String>();
        for (FixedCost fc : fixedCosts) fNames.add(fc.name);
        AssistantBrain.Entities e = b.extract(q, pNames, bNames, fNames);
        AssistantBrain.Result r = b.classify(q);
        // 1.9.0: paráfrase que o cérebro antigo não reconhece pode ser
        // resgatada pelo unificado quando ele está confiante e a
        // intenção é das históricas (handler existente).
        if (forcedIntent == null) {
            try {
                BiboUnified.Result uni = unified().classify(q);
                IntentKind kind = IntentKind.fromKey(uni.intent);
                // decisão unificada: probabilidade calibrada alta
                // vence o cérebro antigo (medido no dev: veto dele
                // derrubava a rota abaixo do unificado sozinho).
                if (kind != IntentKind.UNKNOWN && uni.probability >= 0.55
                        && !uni.outOfDomain) {
                    r.setIntent(kind, uni.intent);
                    r.confidence = uni.probability;
                }
            } catch (Exception ignored) { }
        }
        if (forcedIntent != null) {
            r.intent = forcedIntent;
            r.intentName = forcedIntent.key;
            r.confidence = 0.95;
        }

        String norm = AssistantBrain.normalize(q);
        // v12: diálogo de planejamento em andamento tem prioridade
        if (dialogueStage != DialogueStage.NONE) {
            String dlg = handleDialogue(q, e, r.intent);
            if (dlg != null) {
                lastIntent = IntentKind.PLANEJAMENTO;
                lastEntities = e;
                return dlg;
            }
        }
        // v12: memória de longo prazo e planos novos
        if (r.intent == IntentKind.MEMORIA_APAGAR
                || r.intent == IntentKind.MEMORIA_CONSULTAR
                || r.intent == IntentKind.MEMORIA_EDITAR
                || r.intent == IntentKind.MEMORIA_ESQUECER
                || r.intent == IntentKind.MEMORIA_LISTAR
                || r.intent == IntentKind.MEMORIA_SALVAR
                || r.intent == IntentKind.PLANEJAMENTO_RETOMAR
                || r.intent == IntentKind.FATO_PESSOAL) {
            String mem = memoryAnswer(q, r.intent, e);
            if (mem != null) {
                lastIntent = r.intent;
                lastEntities = e;
                return mem;
            }
        }
        if (looksLikePlan(norm, r.intent)) {
            String plan = startPlanDialogue(q, r.intent, e);
            if (plan != null) {
                lastIntent = IntentKind.PLANEJAMENTO;
                lastEntities = e;
                return plan;
            }
        }
        if (r.intent == IntentKind.LEMBRETE_CONFIG) {
            lastIntent = r.intent;
            lastEntities = e;
            return remindersOn
                    ? "Os lembretes estão ligados (" + (reminderFreq == ReminderFreq.DAILY ? "todo dia"
                    : reminderFreq == ReminderFreq.WEEKLY ? "1x por semana" : "2x por semana")
                    + ", no fim da tarde). Dá pra mudar na aba Perfil, em Bibo."
                    : "Os lembretes estão desligados. Se ligar na aba Perfil, em Bibo, eu te chamo de vez em quando "
                    + "pra saber como tá o planejamento dos seus planos. Sem spam, prometo.";
        }
        boolean continuation = norm.startsWith("e ") || norm.split("\\s+").length <= 4;
        IntentKind intent = r.intent;
        double conf = r.confidence;
        // correção: "não, foi mês passado" / "na verdade foi em lazer"
        boolean correction = (norm.startsWith("nao ") || norm.startsWith("na verdade")
                || norm.startsWith("quis dizer") || norm.startsWith("corrige"))
                && lastIntent != null
                && (e.period != PeriodKind.NONE || e.person != null || !e.categories.isEmpty() || e.box != null);
        if (correction) {
            intent = lastIntent;
            conf = 0.9;
        }
        // memória de conversa: continuação curta reaproveita intenção e entidades
        if (!correction && lastIntent != null && (conf < 0.55 || continuation)
                && (e.period != PeriodKind.NONE || e.person != null || !e.categories.isEmpty()
                || e.box != null || e.moneyCents >= 0)
                && !isSocialIntent(intent)) {
            // só reaproveita se a pergunta nova não é claramente outra intenção forte
            if (conf < 0.50) intent = lastIntent;
        }
        // v13: ambiguidade real (confiança baixa e 2ª intenção colada) -> pergunta
        if (forcedIntent == null && intent == r.intent
                && conf >= 0.10 && conf < 0.35 && r.secondIntent != null
                && r.secondConfidence > conf - 0.15
                && e.categories.isEmpty() && e.moneyCents < 0 && e.period == PeriodKind.NONE
                && norm.split("\\s+").length >= 4) {
            StringBuilder sig = new StringBuilder("__CLARIFY__|")
                    .append(r.intent.key).append('|')
                            .append(r.secondIntent.key);
            if (r.thirdIntent != IntentKind.UNKNOWN
                    && r.thirdIntent != r.intent
                    && r.thirdIntent != r.secondIntent) {
                sig.append('|').append(r.thirdIntent.key);
            }
            return sig.toString();
        }
        if (intent == IntentKind.UNKNOWN
                || (conf < 0.10 && intent == r.intent)) {
            // v13: em vez de fallback seco, oferece as interpretações prováveis
            if (r.intent != IntentKind.UNKNOWN
                    && r.secondIntent != IntentKind.UNKNOWN
                    && r.intent != r.secondIntent) {
                StringBuilder sig = new StringBuilder("__CLARIFY__|")
                        .append(r.intent.key).append('|')
                            .append(r.secondIntent.key);
                if (r.thirdIntent != IntentKind.UNKNOWN
                        && r.thirdIntent != r.intent
                        && r.thirdIntent != r.secondIntent) {
                    sig.append('|').append(r.thirdIntent.key);
                }
                return sig.toString();
            }
            return pick(
                    "Hmm, essa eu não peguei, " + firstName() + ". Mas eu manjo dos seus números: pergunta tipo “quanto gastei com mercado essa semana?”, “posso gastar 200 reais?” ou só fala “gastei 50 no mercado” que eu lanço pra você.",
                    "Não entendi bem, foi mal. Tenta de outro jeito? Eu respondo sobre saldo, gastos, caixinhas, custos fixos e até lanço gasto pela conversa: “gastei 80 de gasolina ontem”.",
                    "Essa passou batida por aqui. Quer tentar “quem gastou mais?”, “qual dia eu mais gasto?” ou “como tá minha meta?”");
        }
        // mescla entidades com o contexto anterior
        if (lastEntities != null && intent == lastIntent) {
            if (e.period == PeriodKind.NONE) {
                e.period = lastEntities.period;
                e.periodMonth = lastEntities.periodMonth;
            }
            if (e.person == null) e.person = lastEntities.person;
            if (e.categories.isEmpty()) {
                e.categories = lastEntities.categories;
                e.categoryKinds = lastEntities.categoryKinds;
            }
            if (e.box == null) e.box = lastEntities.box;
        }
        lastIntent = intent;
        lastIntentName = intent == r.intent ? r.intentName : intent.key;
        lastEntities = e;

        Object[] range = periodRange(e.period, e.periodMonth);
        long from = (Long) range[0], to = (Long) range[1];
        String pLabel = (String) range[2];
        Profile person = profileByName(e.person);
        String cat = e.categories.isEmpty() ? null : e.categories.get(0);
        long in = monthIn(), out = monthOut();

        if (intent == IntentKind.SAUDACAO) {
            String greet = pick("Oi, " + firstName() + "!", "E aí, " + firstName() + "!",
                    "Opa, " + firstName() + "!", "Fala, " + firstName() + "!");
            long pend = pendingFixedTotal();
            if (pend > 0) return greet + " Só pra você saber: ainda faltam " + money(pend)
                    + " de custos fixos neste mês. Quer que eu detalhe ou prefere ver o resumo?";
            if (balance() < 0) return greet + " Saldo em " + money(balance())
                    + " por aqui, mês puxado. Quer que eu veja onde o dinheiro foi?";
            return greet + pick(" Saldo de " + money(balance()) + " por aqui. Quer ver como tá o mês ou lançar alguma coisa?",
                    " Tudo certo por aqui, saldo de " + money(balance()) + ". Me pergunta qualquer coisa dos seus gastos.",
                    " Como posso ajudar? Posso resumir o mês, simular uma compra ou lançar um gasto pra você.");
        }
        if (intent == IntentKind.COMO_ESTA) {
            return pick("Tô bem, obrigado por perguntar! Rodando aqui no seu aparelho, de olho nos números.",
                    "Tudo certo por aqui, " + firstName() + ". E você, como tá o bolso hoje?",
                    "Na paz. Saldo de " + money(balance()) + " e nenhuma conta vencida me tirando o sono. E aí, o que manda?");
        }
        if (intent == IntentKind.QUEM_E_VOCE) {
            return "Sou o Bibo, o urso do bolso.: um modelo local que roda só aqui no seu celular, treinado com dados públicos em português e com o domínio das suas finanças. "
                    + "Tenho memória dos seus planos, aprendo com suas correções aqui no aparelho e gero parte das respostas com uma rede neural pequena — mas número eu só falo se vier dos seus lançamentos. "
                    + "Não uso internet e seus dados não saem do aparelho.";
        }
        if (intent == IntentKind.ELOGIO) {
            return pick("Valeu, " + firstName() + "! Fico feliz que tá curtindo. A ideia é essa: seu dinheiro organizado sem complicação.",
                    "Boa! Obrigado. Se quiser deixar ainda melhor, me fala o que falta que a gente evolui junto.",
                    "Show! E olha que eu ainda tô aprendendo com seus lançamentos. Bora cuidar desse saldo?");
        }
        if (intent == IntentKind.FRUSTRACAO) {
            StringBuilder sb = new StringBuilder();
            sb.append(pick("Respira, " + firstName() + ". ", "Eu sei, mês apertado pesa. ", "Calma que a gente resolve junto. "));
            if (out > 0) {
                Map<String, Long> byCatF = monthOutByCat();
                if (!byCatF.isEmpty()) {
                    Map.Entry<String, Long> topF = byCatF.entrySet().iterator().next();
                    sb.append("Neste mês saíram ").append(money(out)).append(" e entraram ").append(money(in))
                            .append(". Onde mais pesa é ").append(topF.getKey()).append(" (")
                            .append(money(topF.getValue())).append("). ");
                }
            }
            long pendF = pendingFixedTotal();
            if (pendF > 0) sb.append("Ainda faltam ").append(money(pendF)).append(" de fixos. ");
            sb.append("Quer que eu monte um plano rápido de onde dá pra segurar até o fim do mês?");
            return sb.toString();
        }
        if (intent == IntentKind.MOTIVACAO) {
            long inBoxes = 0;
            for (Box bx : boxes) inBoxes += boxSaved(bx);
            if (inBoxes > 0) return "Olha o que você já fez: " + money(inBoxes)
                    + " guardados nas caixinhas, de pouquinho em pouquinho. Isso é disciplina de verdade, "
                    + firstName() + ". Continua que o eu do futuro agradece.";
            return "Guardar dinheiro é maratona, não corrida de 100 metros, " + firstName()
                    + ". Começa pequeno: cria uma caixinha e guarda o que der, nem que sejam 10 reais. O hábito vale mais que o valor.";
        }
        if (intent == IntentKind.PIADA) {
            return pick("Por que o dinheiro foi ao médico? Porque ele andava muito curto no fim do mês.",
                    "Qual é o cúmulo da economia? Comprar uma passagem só de ida pra fugir das contas. Brincadeira à parte, quer ver onde dá pra economizar de verdade?",
                    "Meu salário e eu temos uma relação à distância: ele chega e some no mesmo dia. Quer que eu te ajude a fazer ele ficar mais tempo?");
        }
        if (intent == IntentKind.PERDIDO) {
            return "Sem problema, " + firstName() + ", a gente começa do básico: primeiro define quanto você tem hoje na tela inicial (atalho Ajustar). "
                    + "Depois lança entradas e gastos conforme acontecem — pode até falar aqui comigo: “gastei 50 no mercado”. "
                    + "Em uma semana eu já consigo te mostrar onde o dinheiro tá indo. Quer que eu resuma o que já tem lançado?";
        }
        if (intent == IntentKind.CONFIRMACAO) {
            return "Beleza. Quer que eu monte um plano rápido de onde dá pra "
                    + "segurar até o fim do mês?";
        }
        if (intent == IntentKind.NEGACAO) {
            return pick("Tranquilo, deixo pra lá. Se mudar de ideia, tô aqui.",
                    "Sem problema. Quer ver outra coisa do seu dinheiro?",
                    "Beleza, nada feito então.");
        }
        if (intent == IntentKind.CONCEITO_FIXO) {
            return "Custo fixo é o que se repete todo mês com valor parecido: aluguel, água, luz, internet. "
                    + "No bolso. você cadastra uma vez e todo mês ele aparece como pendente; quando paga, o lançamento entra sozinho no extrato. "
                    + (fixedCosts.isEmpty() ? "Você ainda não cadastrou nenhum — fica no atalho Fixos da tela inicial."
                    : "Os seus somam " + money(fixedMonthlyTotal()) + " por mês.");
        }
        if (intent == IntentKind.CONCEITO_CAIXINHA) {
            return "A caixinha é um cofrinho com objetivo: você cria, por exemplo, Viagem com alvo de 3.000, e vai guardando de pouquinho. "
                    + "O dinheiro sai do saldo principal e fica separado, sem contar como gasto nas estatísticas. "
                    + "Diferente da meta mensal, que é quanto você quer que sobre no mês.";
        }
        if (intent == IntentKind.CONCEITO_META) {
            long goal = prefs.getLong("goal_cents", 0);
            return "A meta mensal é quanto você quer que sobre no fim do mês (entradas menos gastos). "
                    + (goal > 0 ? "A sua é de " + money(goal) + " e até agora sobraram " + money(in - out) + "."
                    : "Você ainda não definiu uma — fica na aba Perfil, e eu acompanho o progresso pra você.");
        }
        if (intent == IntentKind.AJUDA_LANCAR) {
            return "Três jeitos: pelos atalhos Entrada e Gasto na tela inicial, pelo + no Extrato, ou falando aqui comigo — "
                    + "“gastei 50 no mercado” ou “recebi 600 de freela” que eu monto o lançamento e você só confirma. "
                    + "Toque num lançamento no Extrato para ver o detalhe, recategorizar ou excluir. Se você mandar lembrar do destinatário, eu aprendo a categoria aqui no aparelho. Pra acertar o saldo, use o atalho Ajustar.";
        }
        if (intent == IntentKind.AJUDA_PERFIL) {
            return "Na aba Perfil, em Perfis da casa, você adiciona outra pessoa com nome e cor. "
                    + "Pra trocar quem está usando, toque no avatar na tela inicial. Cada lançamento guarda quem fez, "
                    + "o saldo é da casa em conjunto e nas Estatísticas dá pra ver quem gastou mais.";
        }
        if (intent == IntentKind.AJUDA_TEMA) {
            return "Na aba Perfil, em Aparência, você escolhe Claro, Escuro ou Sistema (segue o modo noturno do celular). "
                    + "Troca na hora, sem perder nada. Você está no tema " + (darkTheme ? "escuro" : "claro") + " agora.";
        }
        if (intent == IntentKind.DESPEDIDA) {
            return pick("Até mais, " + firstName() + "! Saldo em " + money(balance()) + ", qualquer coisa chama.",
                    "Falou! Cuida do bolso aí que eu cuido dos números aqui.");
        }
        if (intent == IntentKind.AGRADECIMENTO) return pick("Por nada!", "Imagina!", "Tamo junto!")
                + pick(" Se quiser, pergunta quanto gastou, quem gastou mais ou se dá pra gastar um valor.",
                        " Precisando de outro número, é só falar.");
        if (intent == IntentKind.AJUDA) {
            return "Eu converso sobre o seu dinheiro e respondo com os dados lançados, sem internet. "
                    + "Posso resumir o mês, comparar com o mês passado, dizer qual dia você mais gasta, simular se cabe uma compra, "
                    + "acompanhar caixinhas e custos fixos — e lanço pra você pela conversa: “gastei 80 de gasolina ontem”. "
                    + "Experimenta perguntar “qual dia eu mais gasto?” ou “onde dá pra economizar?”.";
        }

        // ---------- ações pela conversa (propõe, confirma em sheet) ----------
        if (intent == IntentKind.ACAO_GASTO || intent == IntentKind.ACAO_ENTRADA) {
            boolean income = intent == IntentKind.ACAO_ENTRADA;
            if (e.moneyCents < 0) {
                return income ? "Recebeu quanto? Me fala o valor que eu lanço, tipo “recebi 600 de freela”."
                        : "Gastou quanto? Me fala o valor que eu lanço, tipo “gastei 50 no mercado”.";
            }
            String useCat = cat != null ? cat : (income ? "Salário/Freela" : "Outros");
            pendingActionType = income ? ActionType.INCOME : ActionType.EXPENSE;
            pendingCents = e.moneyCents;
            pendingCat = useCat;
            pendingDesc = descFromChat(q, useCat, income);
            pendingTs = e.period == PeriodKind.ONTEM
                    ? System.currentTimeMillis() - 24L * 3600 * 1000
                    : System.currentTimeMillis();
            pendingRef = null;
            return pick("Entendi: ", "Beleza, anotei aqui: ")
                    + (income ? "entrada" : "gasto") + " de " + money(pendingCents)
                    + " em " + useCat + (e.period == PeriodKind.ONTEM ? ", ontem" : "")
                    + ", no nome de " + activeProfile().name + ". Confirma aqui embaixo que eu lanço.";
        }
        if (intent == IntentKind.ACAO_PAGAR_FIXO) {
            FixedCost fc = null;
            for (FixedCost f : fixedCosts) if (f.name.equals(e.fixed)) fc = f;
            if (fc == null && e.fixed == null) {
                // tenta casar pelo nome/categoria citado (ex.: "paguei a luz" sem fixo Luz)
                for (FixedCost f : fixedCosts) {
                    if (AssistantBrain.normalize(q).contains(AssistantBrain.normalize(f.name))) { fc = f; break; }
                }
            }
            if (fc == null) {
                if (e.moneyCents > 0) {
                    pendingActionType = ActionType.EXPENSE;
                    pendingCents = e.moneyCents;
                    pendingCat = cat != null ? cat : "Contas";
                    pendingDesc = descFromChat(q, pendingCat, false);
                    pendingTs = System.currentTimeMillis();
                    pendingRef = null;
                    return "Não achei esse custo fixo cadastrado, mas lanço como gasto de "
                            + money(pendingCents) + " em " + pendingCat + " se você confirmar aqui embaixo.";
                }
                return fixedCosts.isEmpty()
                        ? "Você ainda não tem custos fixos cadastrados. Cadastra no atalho Fixos da tela inicial (aluguel, água, luz…) que depois é só falar “paguei a luz”."
                        : "Qual deles você pagou? Seus fixos: " + fixedNamesList() + ".";
            }
            if (fixedPaidThisMonth(fc)) {
                return fc.name + " já está marcado como pago neste mês (" + money(fc.cents) + "). Nada a fazer.";
            }
            pendingActionType = ActionType.FIXED;
            pendingCents = fc.cents;
            pendingCat = fc.cat;
            pendingDesc = fc.name;
            pendingTs = System.currentTimeMillis();
            pendingRef = fc.id;
            return "Boa, " + fc.name + " de " + money(fc.cents) + " (" + fixedResponsible(fc)
                    + "). Confirma aqui embaixo que eu marco como pago e lanço no extrato.";
        }
        if (intent == IntentKind.ACAO_GUARDAR) {
            boolean withdraw = norm.contains("tira") || norm.contains("retira")
                    || norm.contains("saca") || norm.contains("pega");
            if (boxes.isEmpty()) {
                return "Você ainda não tem caixinha. Cria uma na tela inicial, tipo Viagem, que depois é só falar “guarda 100 na caixinha”.";
            }
            Box bx = boxByName(e.box);
            if (bx == null && boxes.size() == 1) bx = boxes.get(0);
            if (bx == null) return "De qual caixinha? Você tem: " + boxNamesList() + ".";
            if (e.moneyCents < 0) {
                return withdraw ? "Quer retirar quanto de " + bx.name + "? Tem " + money(boxSaved(bx)) + " guardado."
                        : "Quer guardar quanto em " + bx.name + "? Faltam " + money(Math.max(0, bx.target - boxSaved(bx))) + " pro objetivo.";
            }
            if (withdraw && e.moneyCents > boxSaved(bx)) {
                return "Em " + bx.name + " só há " + money(boxSaved(bx)) + " guardado. Quer retirar esse valor todo?";
            }
            if (!withdraw && e.moneyCents > balance()) {
                return "Seu saldo principal é " + money(balance()) + ", não cabe guardar " + money(e.moneyCents) + " agora.";
            }
            pendingActionType = withdraw ? ActionType.BOX_WITHDRAW
                        : ActionType.BOX_SAVE;
            pendingCents = e.moneyCents;
            pendingCat = "Caixinha";
            pendingDesc = (withdraw ? "Retirada da caixinha " : "Guardado na caixinha ") + bx.name;
            pendingTs = System.currentTimeMillis();
            pendingRef = bx.id;
            return (withdraw ? "Retirar " : "Guardar ") + money(pendingCents)
                    + (withdraw ? " de " : " em ") + bx.name + ". Confirma aqui embaixo que eu faço.";
        }

        // ---------- análises de tempo ----------
        if (intent == IntentKind.DIA_SEMANA) return weekdayAnswer(ComparativeBrain.direction(norm, lastCompDir));
        if (intent == IntentKind.MES_MAIS_CARO) return monthRecordAnswer(ComparativeBrain.direction(norm, lastCompDir), norm.contains("sobr"));
        if (intent == IntentKind.DIAS_SEM_GASTAR) return noSpendAnswer();
        if (intent == IntentKind.MELHOR_DIA_COMPRAS) return bestShoppingAnswer();
        if (intent == IntentKind.SEMANA_GASTO) return weekOfMonthAnswer();

        if (intent == IntentKind.SALDO) {
            StringBuilder sb = new StringBuilder();
            sb.append(pick("Hoje você tem ", "Teu saldo agora é ",
                    "Olhei aqui: você tem ")).append(money(balance())).append(".");
            sb.append("\n\nNeste mês entraram ").append(money(in))
              .append(" e saíram ").append(money(out)).append(", então ")
              .append(in - out >= 0 ? "sobraram " + money(in - out)
                                    : "faltaram " + money(out - in))
              .append(".");
            long inBoxes = 0;
            for (Box bx : boxes) inBoxes += boxSaved(bx);
            if (inBoxes > 0) sb.append(" Fora isso, tem ").append(money(inBoxes)).append(" guardado nas caixinhas.");
            long pend = pendingFixedTotal();
            if (pend > 0) sb.append("\n\n*Ainda faltam ").append(money(pend)).append(" de custos fixos neste mês.*");
            return sb.toString();
        }
        if (intent == IntentKind.GASTOS_TOTAL || intent == IntentKind.GASTOS_CATEGORIA || intent == IntentKind.GASTOS_PESSOA) {
            long total = sumFiltered(false, from, to, cat, person != null ? person.id : null);
            if (total == 0) {
                return "Nenhum gasto " + (cat != null ? "em " + cat + " " : "")
                        + (person != null ? "de " + person.name + " " : "") + pLabel + " nos lançamentos.";
            }
            StringBuilder sb = new StringBuilder();
            sb.append(person != null ? person.name + " gastou " : "Você gastou ")
                    .append(money(total));
            if (cat != null) sb.append(" com ").append(cat);
            sb.append(" ").append(pLabel).append(".");
            long allOut = sumFiltered(false, from, to, null, null);
            if (cat != null && allOut > 0) {
                sb.append(" Isso é ").append(Math.round(total * 100.0 / allOut)).append("% de todos os gastos do período.");
            }
            if (cat == null && person == null) {
                Map<String, Long> byCat = new HashMap<String, Long>();
                for (Tx t : txs) {
                    if (!t.income && countable(t) && t.ts >= from && t.ts < to) {
                        Long v = byCat.get(t.cat);
                        byCat.put(t.cat, (v == null ? 0 : v) + t.cents);
                    }
                }
                String topCat = null;
                long topVal = -1;
                for (Map.Entry<String, Long> en : byCat.entrySet()) {
                    if (en.getValue() > topVal) { topVal = en.getValue(); topCat = en.getKey(); }
                }
                if (topCat != null) sb.append("\n\nQuem mais pesou foi **")
                        .append(topCat).append("**, com ").append(money(topVal))
                        .append(".");
            }
            return sb.toString();
        }
        if (intent == IntentKind.ENTRADAS) {
            long total = sumFiltered(true, from, to, cat, person != null ? person.id : null);
            if (total == 0) return "Nenhuma entrada " + pLabel + " nos lançamentos.";
            return "Entraram " + money(total) + " " + pLabel
                    + (person != null ? " no nome de " + person.name : "")
                    + (cat != null ? " em " + cat : "") + ".";
        }
        if (intent == IntentKind.MAIOR_GASTO) {
            Tx best = null;
            for (Tx t : txs) {
                if (!t.income && countable(t) && t.ts >= from && t.ts < to
                        && (person == null || person.id.equals(t.profileId))) {
                    if (best == null || t.cents > best.cents) best = t;
                }
            }
            if (best == null) return "Ainda não há gastos lançados " + pLabel + ".";
            return "O maior gasto " + pLabel + " foi “" + best.desc + "” (" + best.cat + "), "
                    + money(best.cents) + " em " + dateStr(best.ts)
                    + ", lançado por " + authorName(best) + ".";
        }
        if (intent == IntentKind.COMPARAR_MESES) {
            Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
            long cur = totalForMonth(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), false);
            cal.add(Calendar.MONTH, -1);
            long prev = totalForMonth(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), false);
            if (prev == 0) return "No mês passado não há gastos lançados para comparar. Neste mês foram " + money(cur) + ".";
            long diff = cur - prev;
            int pct = (int) Math.round(Math.abs(diff) * 100.0 / prev);
            return "Neste mês: " + money(cur) + ". Mês passado: " + money(prev) + ". "
                    + (diff > 0 ? "São " + money(diff) + " a mais (" + pct + "% acima)."
                    : diff < 0 ? "São " + money(-diff) + " a menos (" + pct + "% abaixo). Bom caminho."
                    : "Exatamente o mesmo total.");
        }
        if (intent == IntentKind.COMPARAR_PESSOAS) {
            if (profiles.size() < 2) return "Por enquanto só há um perfil na casa. Adicione outra pessoa na aba Perfil para comparar.";
            int dir = ComparativeBrain.direction(norm, lastCompDir);
            if (dir == ComparativeBrain.NONE) dir = ComparativeBrain.MORE;
            boolean income = (norm.contains("trouxe") || norm.contains("entr")
                    || norm.contains("receb") || norm.contains("ganh"))
                    && !norm.contains("gast");
            lastCompFamily = ComparativeFamily.PESSOA;
            lastCompDir = dir;
            lastCompIncome = income;
            return ComparativeBrain.personAnswer(profileNames(), profileSpent(),
                    profileBrought(), income, dir);
        }
        if (intent == IntentKind.COMPARAR_CATEGORIAS) {
            if (e.categories.size() < 2) {
                // ranking do período pedido, com posição/% da categoria citada
                Map<String, Long> byCat = new HashMap<String, Long>();
                for (Tx t : txs) {
                    if (!t.income && countable(t) && t.ts >= from && t.ts < to) {
                        Long v = byCat.get(t.cat);
                        byCat.put(t.cat, (v == null ? 0 : v) + t.cents);
                    }
                }
                if (byCat.isEmpty()) return "Sem gastos " + pLabel + " para comparar categorias.";
                List<Map.Entry<String, Long>> ranking =
                        new ArrayList<Map.Entry<String, Long>>(byCat.entrySet());
                java.util.Collections.sort(ranking,
                        new java.util.Comparator<Map.Entry<String, Long>>() {
                            public int compare(Map.Entry<String, Long> a,
                                               Map.Entry<String, Long> b) {
                                return b.getValue().compareTo(a.getValue());
                            }
                        });
                long totalOut = sumFiltered(false, from, to, null, null);
                Map.Entry<String, Long> top = ranking.get(0);
                StringBuilder sb = new StringBuilder();
                String cited = e.categories.isEmpty() ? null : e.categories.get(0);
                if (cited != null) {
                    long citedVal = byCat.containsKey(cited) ? byCat.get(cited) : 0;
                    int pos = -1;
                    for (int i = 0; i < ranking.size(); i++) {
                        if (ranking.get(i).getKey().equals(cited)) pos = i + 1;
                    }
                    if (citedVal == 0) {
                        sb.append("Em ").append(cited).append(" não saiu nada ").append(pLabel)
                                .append(". Quem mais pesa é ").append(top.getKey())
                                .append(", com ").append(money(top.getValue())).append(".");
                    } else if (pos == 1) {
                        sb.append("Sim, ").append(cited).append(" é onde você mais gastou ")
                                .append(pLabel).append(": ").append(money(citedVal))
                                .append(", ").append(Math.round(citedVal * 100.0 / Math.max(1, totalOut)))
                                .append("% de todos os gastos.");
                    } else {
                        sb.append(cited).append(" somou ").append(money(citedVal)).append(" ")
                                .append(pLabel).append(" (")
                                .append(Math.round(citedVal * 100.0 / Math.max(1, totalOut)))
                                .append("% dos gastos), ").append(pos).append("ª categoria. ")
                                .append("Quem mais pesa é ").append(top.getKey()).append(", com ")
                                .append(money(top.getValue())).append(".");
                    }
                } else {
                    sb.append("A categoria que mais pesa ").append(pLabel).append(" é ")
                            .append(top.getKey()).append(", com ").append(money(top.getValue()))
                            .append(" (").append(Math.round(top.getValue() * 100.0 / Math.max(1, totalOut)))
                            .append("% dos gastos).");
                }
                if (ranking.size() > 1) {
                    int shown = Math.min(5, ranking.size());
                    for (int i = 0; i < shown; i++) {
                        sb.append("\n- **").append(ranking.get(i).getKey())
                          .append("** — ").append(money(ranking.get(i).getValue()))
                          .append(" (").append(Math.round(
                                  ranking.get(i).getValue() * 100.0
                                          / Math.max(1, totalOut)))
                          .append("%)");
                    }
                }
                return sb.toString();
            }
            String c1 = e.categories.get(0), c2 = e.categories.get(1);
            long v1 = sumFiltered(false, from, to, c1, null);
            long v2 = sumFiltered(false, from, to, c2, null);
            String bigger = v1 >= v2 ? c1 : c2;
            return c1 + ": " + money(v1) + ". " + c2 + ": " + money(v2) + " " + pLabel
                    + ". Pesa mais " + bigger + ", por " + money(Math.abs(v1 - v2)) + ".";
        }
        if (intent == IntentKind.META) {
            long goal = prefs.getLong("goal_cents", 0);
            if (goal <= 0) return "Você ainda não definiu uma meta mensal. Dá pra definir na aba Perfil.";
            long saved = in - out;
            int pct = (int) Math.max(0, Math.min(100, saved * 100 / goal));
            return "Tua meta é guardar " + money(goal) + " no mês e até agora "
                    + "sobraram " + money(saved) + " — **" + pct + "%** do caminho."
                    + (saved >= goal ? "\n\nMeta batida, comemora comigo!"
                                     : "\n\nFaltam " + money(goal - saved) + " pra fechar.");
        }
        if (intent == IntentKind.CAIXINHA_STATUS || intent == IntentKind.CAIXINHA_SIMULACAO) {
            if (boxes.isEmpty()) return "Você ainda não tem caixinhas. Crie uma na tela inicial, por exemplo Viagem, e guarde de pouquinho.";
            Box bx = boxByName(e.box);
            if (bx == null && boxes.size() == 1) bx = boxes.get(0);
            if (intent == IntentKind.CAIXINHA_SIMULACAO) {
                if (bx == null) return "De qual caixinha? Você tem: " + boxNamesList() + ".";
                long saved = boxSaved(bx);
                long missing = Math.max(0, bx.target - saved);
                if (missing == 0) return bx.name + " já bateu o objetivo de " + money(bx.target) + ".";
                if (e.moneyCents > 0) {
                    long months = (missing + e.moneyCents - 1) / e.moneyCents;
                    Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
                    cal.add(Calendar.MONTH, (int) months);
                    String when = new SimpleDateFormat("MMMM 'de' yyyy", new Locale("pt", "BR"))
                            .format(cal.getTime());
                    return "Faltam " + money(missing) + " para " + bx.name + ". Guardando "
                            + money(e.moneyCents) + " por mês, você chega lá em " + months
                            + (months == 1 ? " mês" : " meses") + " (" + when + ").";
                }
                long months = bx.deadlineTs > System.currentTimeMillis()
                        ? Math.max(1, Math.round((bx.deadlineTs - System.currentTimeMillis()) / (30.0 * 24 * 3600 * 1000)))
                        : 6;
                return "Faltam " + money(missing) + " para " + bx.name + ". Em " + months
                        + " meses, são " + money(missing / months) + " por mês. "
                        + "Me fala um valor, tipo “guardando 200 por mês”, que eu simulo o prazo.";
            }
            if (bx != null) {
                long saved = boxSaved(bx);
                int pct = bx.target > 0 ? (int) Math.min(100, saved * 100 / bx.target) : 0;
                return bx.name + ": " + money(saved) + " de " + money(bx.target) + " (" + pct + "%)."
                        + (saved >= bx.target ? " Objetivo batido!" : " Faltam " + money(bx.target - saved) + ".");
            }
            StringBuilder sb = new StringBuilder("Tuas caixinhas estão assim:");
            for (Box b2 : boxes) {
                long sv = boxSaved(b2);
                int pct = b2.target > 0 ? (int) Math.min(100, sv * 100 / b2.target) : 0;
                sb.append("\n- **").append(b2.name).append("** — ").append(money(sv))
                  .append(" de ").append(money(b2.target))
                  .append(" (").append(pct).append("%)");
            }
            return sb.toString();
        }
        if (intent == IntentKind.FIXOS_STATUS || intent == IntentKind.FIXOS_VENCIMENTO) {
            if (fixedCosts.isEmpty()) return "Você ainda não cadastrou custos fixos. Dá pra cadastrar aluguel, água e luz no atalho Fixos da tela inicial.";
            List<FixedCost> pend = pendingFixedThisMonth();
            StringBuilder sb = new StringBuilder();
            sb.append("Custos fixos somam ").append(money(fixedMonthlyTotal())).append(" por mês.");
            if (pend.isEmpty()) {
                sb.append(" Neste mês está tudo pago.");
            } else {
                sb.append("\n\nAinda faltam ").append(money(pendingFixedTotal()))
                  .append(" pra pagar:");
                for (int i = 0; i < pend.size(); i++) {
                    sb.append("\n- **").append(pend.get(i).name).append("** — ")
                      .append(money(pend.get(i).cents))
                      .append(", dia ").append(pend.get(i).day);
                }
            }
            return sb.toString();
        }
        if (intent == IntentKind.POSSO_GASTAR) {
            if (e.moneyCents < 0) return "Quanto você quer gastar? Me fala o valor, tipo “posso gastar 200 reais?”.";
            long bal = balance();
            long pend = pendingFixedTotal();
            long after = bal - e.moneyCents;
            long afterFixed = after - pend;
            StringBuilder sb = new StringBuilder();
            if (after < 0) {
                sb.append("Não cabe: seu saldo é ").append(money(bal))
                        .append(" e faltariam ").append(money(-after)).append(".");
            } else if (afterFixed < 0) {
                sb.append("Cabe no saldo (sobrariam ").append(money(after))
                        .append("), mas apertaria: ainda faltam ").append(money(pend))
                        .append(" de custos fixos neste mês.");
            } else {
                sb.append(pick("Cabe sim. ", "Dá pra gastar. "))
                        .append("Depois de ").append(money(e.moneyCents))
                        .append(", sobram ").append(money(after)).append(" no saldo");
                if (pend > 0) sb.append(", já contando os ").append(money(pend))
                        .append(" de fixos pendentes, restariam ").append(money(afterFixed));
                sb.append(".");
            }
            return sb.toString();
        }
        if (intent == IntentKind.RESUMO) return assistantSummary();
        if (intent == IntentKind.ECONOMIZAR) {
            List<String> insights = buildInsights(monthOutByCat(), in, out);
            if (insights.isEmpty()) return "Ainda há poucos dados neste mês para apontar onde economizar. Lance os gastos por categoria que eu analiso.";
            StringBuilder sb = new StringBuilder();
            for (String ins : insights) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(ins);
            }
            return sb.toString();
        }
        if (intent == IntentKind.PROJECAO) {
            Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
            int day = cal.get(Calendar.DAY_OF_MONTH);
            int daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
            long avgDay = day == 0 ? 0 : out / day;
            long projected = avgDay * daysInMonth;
            long projectedLeft = in - projected;
            return "No teu ritmo de " + money(avgDay) + " por dia, os gastos do "
                    + "mês fecham perto de " + money(projected) + ".\n\n"
                    + "Com as entradas de " + money(in) + " até aqui, "
                    + (projectedLeft >= 0
                    ? "sobrariam cerca de " + money(projectedLeft) + ". Respira, tá no caminho."
                    : "faltariam cerca de " + money(-projectedLeft) + ". *Vale segurar um pouco daqui pra frente.*");
        }
        if (intent == IntentKind.MEDIA) {
            int day = Calendar.getInstance(PluggyImport.TZ_BR).get(Calendar.DAY_OF_MONTH);
            long avgDay = day == 0 ? 0 : out / day;
            return "Tua média está em " + money(avgDay) + " de gasto por dia "
                    + "neste mês — " + money(out) + " em " + day + " dias.";
        }
        if (intent == IntentKind.ULTIMOS) {
            if (txs.isEmpty()) return "Ainda não há lançamentos.";
            StringBuilder sb = new StringBuilder("Os últimos movimentos foram estes:");
            int n = Math.min(5, txs.size());
            for (int i = 0; i < n; i++) {
                Tx t = txs.get(i);
                sb.append("\n- **").append(t.desc).append("** — ")
                  .append(t.income ? "+" : "−").append(money(t.cents))
                  .append(" *(").append(authorName(t)).append(")*");
            }
            return sb.toString();
        }
        return assistantSummary();
    }


    String fixedNamesList() {
        StringBuilder sb = new StringBuilder();
        for (FixedCost f : fixedCosts) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(f.name);
        }
        return sb.toString();
    }

    /** Descrição curta a partir da frase: "gastei 50 no mercado" -> "Mercado". */
    String descFromChat(String q, String cat, boolean income) {
        String norm = AssistantBrain.normalize(q);
        if (norm.contains("freela")) return "Freela";
        if (norm.contains("salario")) return "Salário";
        if (norm.contains("gasolina") || norm.contains("combustivel")) return "Gasolina";
        if (norm.contains("uber")) return "Uber";
        if (norm.contains("farmacia") || norm.contains("remedio")) return "Farmácia";
        if (norm.contains("mercado")) return "Mercado";
        if (norm.contains("padaria")) return "Padaria";
        if (norm.contains("cinema")) return "Cinema";
        if (norm.contains("luz")) return "Conta de luz";
        if (norm.contains("agua")) return "Conta de água";
        if (norm.contains("internet")) return "Internet";
        if (norm.contains("aluguel")) return "Aluguel";
        return income ? "Entrada pelo Bibo" : cat;
    }

    /** Sheet de confirmação da ação proposta na conversa. Só salva após confirmar. */
    void showPendingActionSheet() {
        if (pendingActionType == null) return;
        final ActionType type = pendingActionType;
        final long cents = pendingCents;
        final String useCat = pendingCat;
        final String desc = pendingDesc;
        final long ts = pendingTs;
        final String ref = pendingRef;
        clearPendingAction();
        final boolean income = type == ActionType.INCOME
                || type == ActionType.BOX_WITHDRAW;
        if (type == ActionType.PLAN_BOX || type == ActionType.MEMORY_DELETE) {
            final MemoryItem mi = memoryById(ref);
            if (mi == null) return;
            if (type == ActionType.MEMORY_DELETE) {
                confirmSheet(R.drawable.ic_trash, "Apagar da memória?",
                        mi.title + " sai da memória do Bibo. Caixinha e lançamentos ficam.",
                        "Apagar", true, new Runnable() {
                            public void run() {
                                memories.remove(mi);
                                save();
                                snack("Memória apagada");
                            }
                        });
                return;
            }
            String monthly = mi.dateTs > 0
                    ? "\nGuardando uns " + money(monthlyForPlan(mi)) + " por mês, você chega lá."
                    : "";
            confirmSheet(R.drawable.ic_target, "Criar a caixinha " + mi.title + "?",
                    "Alvo de " + money(mi.budgetCents)
                            + (mi.dateTs > 0 ? " até " + dateStr(mi.dateTs) : "")
                            + ", ligada ao plano que guardei na memória." + monthly,
                    "Criar caixinha", false, new Runnable() {
                        public void run() {
                            Box b = new Box();
                            b.id = "b" + System.currentTimeMillis();
                            b.name = mi.title;
                            b.target = mi.budgetCents;
                            b.colorIdx = 1;
                            b.icon = mi.type == MemoryType.TRIP ? BoxIcon.PLANE
                                    : mi.type == MemoryType.PURCHASE ? BoxIcon.CART
                                    : mi.type == MemoryType.EVENT ? BoxIcon.PLAY
                                    : BoxIcon.SPARK;
                            b.iconRaw = "";
                            b.deadlineTs = mi.dateTs;
                            boxes.add(b);
                            mi.boxId = b.id;
                            mi.state = MemoryState.SAVING; mi.stateRaw = "";
                            dialogueStage = DialogueStage.NONE;
                            dialogueMemoryId = "";
                            touchMemory(mi);
                            save();
                            onDataChanged();
                            snack("Caixinha " + mi.title + " criada");
                            if (chatContainer != null) {
                                View bubble = chatBubble("Pronto! Caixinha " + mi.title + " criada e ligada ao plano. "
                                        + "Pra guardar, é só falar “guarda 100 na caixinha” aqui comigo. "
                                        + (remindersOn ? "Eu te lembro de vez em quando de como tá o planejamento."
                                        : "Se quiser, ligo os lembretes no Perfil pra eu te chamar de vez em quando."), false);
                                chatContainer.addView(bubble);
                                bubbleEnterAnim(bubble, false);
                                scrollChatToBottom();
                            }
                            nextQueuedAction().run();
                        }
                    }, nextQueuedAction());
            return;
        }
        String title;
        String detail;
        int iconRes;
        if (type == ActionType.FIXED) {
            title = "Marcar como pago?";
            iconRes = R.drawable.ic_receipt;
            detail = desc + " • " + money(cents) + " • " + useCat
                    + "\nEntra no extrato como gasto de custo fixo.";
        } else if (type == ActionType.BOX_SAVE
                || type == ActionType.BOX_WITHDRAW) {
            title = type == ActionType.BOX_SAVE
                    ? "Guardar na caixinha?" : "Retirar da caixinha?";
            iconRes = R.drawable.ic_target;
            detail = desc + "\n" + money(cents)
                    + (type == ActionType.BOX_SAVE
                    ? " sai do saldo principal e fica separado."
                    : " volta para o saldo principal.");
        } else {
            title = income ? "Lançar essa entrada?" : "Lançar esse gasto?";
            iconRes = income ? R.drawable.ic_arrow_up : R.drawable.ic_arrow_down;
            detail = desc + " • " + (income ? "+ " : "− ") + money(cents) + " • " + useCat
                    + "\n" + dateStr(ts) + ", no nome de " + activeProfile().name + ".";
        }
        confirmSheet(iconRes, title, detail, "Confirmar", false, new Runnable() {
            public void run() {
                if (type == ActionType.FIXED) {
                    for (FixedCost fc : fixedCosts) {
                        if (fc.id.equals(ref)) { payFixed(fc); break; }
                    }
                    nextQueuedAction().run();
                    return;
                }
                final Tx t;
                if (type == ActionType.BOX_SAVE
                        || type == ActionType.BOX_WITHDRAW) {
                    t = addTx(income, cents, desc, "Caixinha", ts,
                            activeProfile(), TxKind.BOX, ref);
                } else {
                    t = addTx(income, cents, desc, useCat, ts);
                }
                onDataChanged();
                if (overlayOpen) fillBoxList();
                boolean boxAction = type == ActionType.BOX_SAVE
                        || type == ActionType.BOX_WITHDRAW;
                reactAction(boxAction
                        ? (type == ActionType.BOX_SAVE
                        ? ReactionKind.CAIXINHA : ReactionKind.RETIRADA)
                        : income ? ReactionKind.ENTRADA : ReactionKind.GASTO);
                snack(income && !boxAction ? "Entrada lançada"
                        : boxAction ? "Feito na caixinha" : "Gasto lançado",
                        "Desfazer", new Runnable() {
                            public void run() {
                                txs.remove(t);
                                save();
                                onDataChanged();
                                if (overlayOpen) fillBoxList();
                            }
                        });
                nextQueuedAction().run();
            }
        }, nextQueuedAction());
    }

    // ---------- análises de tempo (dia da semana, mês, sequência) ----------
    static final String[] WEEKDAY_NAMES = {"segunda-feira", "terça-feira", "quarta-feira",
            "quinta-feira", "sexta-feira", "sábado", "domingo"};
    static final String[] WEEKDAY_SHORT = {"seg", "ter", "qua", "qui", "sex", "sáb", "dom"};

    /** [totais seg..dom, ocorrências de cada dia no período, nº de lançamentos] */
    long[][] weekdayStats(String onlyCat, long sinceTs) {
        long[] totals = new long[7];
        long[] counts = new long[7];
        long earliest = System.currentTimeMillis();
        for (Tx t : txs) {
            if (t.income || !countable(t)) continue;
            if (onlyCat != null && !onlyCat.equals(t.cat)) continue;
            if (t.ts < sinceTs) continue;
            Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
            c.setTimeInMillis(t.ts);
            int idx = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7; // seg=0
            totals[idx] += t.cents;
            counts[idx]++;
            earliest = Math.min(earliest, t.ts);
        }
        long[] occurrences = new long[7];
        Calendar day = Calendar.getInstance(PluggyImport.TZ_BR);
        day.setTimeInMillis(Math.max(sinceTs, earliest));
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        Calendar today = Calendar.getInstance(PluggyImport.TZ_BR);
        today.set(Calendar.HOUR_OF_DAY, 23);
        while (day.getTimeInMillis() <= today.getTimeInMillis()) {
            occurrences[(day.get(Calendar.DAY_OF_WEEK) + 5) % 7]++;
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        for (int i = 0; i < 7; i++) if (occurrences[i] == 0) occurrences[i] = 1;
        return new long[][]{totals, occurrences, counts};
    }

    long weekdayAvg(long[][] st, int i) {
        return st[0][i] / Math.max(1, st[1][i]);
    }

    String weekdayAnswer() {
        return weekdayAnswer(ComparativeBrain.NONE);
    }

    String weekdayAnswer(int dir) {
        long since = System.currentTimeMillis() - 90L * 24 * 3600 * 1000;
        long[][] st = weekdayStats(null, since);
        long total = 0;
        for (long v : st[0]) total += v;
        if (total == 0) return "Ainda não há gastos lançados nos últimos 90 dias pra eu ver o padrão por dia da semana. Lança uns gastos que eu descubro seu dia mais caro.";
        List<ComparativeBrain.Item> items = new ArrayList<ComparativeBrain.Item>();
        for (int i = 0; i < 7; i++) {
            items.add(new ComparativeBrain.Item(WEEKDAY_NAMES[i], weekdayAvg(st, i)));
        }
        if (dir == ComparativeBrain.LESS) {
            return "Nos últimos 90 dias, " + ComparativeBrain.rankingAnswer(
                    "Dia da semana", items, dir, false,
                    "seu dia mais caro", "seu dia mais econômico")
                    + " (média por dia).";
        }
        if (dir == ComparativeBrain.MORE) {
            return "Nos últimos 90 dias, " + ComparativeBrain.rankingAnswer(
                    "Dia da semana", items, dir, false,
                    "seu dia mais caro", "seu dia mais econômico")
                    + " (média por dia).";
        }
        int maxI = ComparativeBrain.extremeIndex(items, ComparativeBrain.MORE);
        int minI = ComparativeBrain.extremeIndex(items, ComparativeBrain.LESS);
        return "Nos últimos 90 dias, seu dia mais caro é " + WEEKDAY_NAMES[maxI]
                + ": média de " + money(weekdayAvg(st, maxI)) + " por " + WEEKDAY_SHORT[maxI]
                + " (" + money(st[0][maxI]) + " no total). O mais econômico é "
                + WEEKDAY_NAMES[minI] + ", média de " + money(weekdayAvg(st, minI))
                + ". Dá pra ver o gráfico completo em Estatísticas, tocando nas barras.";
    }

    /** Mapa "ano*12+mês" -> [entradas, gastos], ordenado. */
    java.util.TreeMap<Integer, long[]> monthHistory() {
        java.util.TreeMap<Integer, long[]> map = new java.util.TreeMap<Integer, long[]>();
        Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
        for (Tx t : txs) {
            if (!countable(t)) continue;
            c.setTimeInMillis(t.ts);
            int key = c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH);
            long[] v = map.get(key);
            if (v == null) { v = new long[2]; map.put(key, v); }
            if (t.income) v[0] += t.cents; else v[1] += t.cents;
        }
        return map;
    }

    String monthLabelOfKey(int key) {
        String[] names = {"janeiro", "fevereiro", "março", "abril", "maio", "junho",
                "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};
        return names[key % 12] + " de " + (key / 12);
    }

    String monthRecordAnswer() {
        return monthRecordAnswer(ComparativeBrain.NONE, false);
    }

    String monthRecordAnswer(int dir, boolean leftover) {
        java.util.TreeMap<Integer, long[]> hist = monthHistory();
        if (hist.isEmpty()) return "Ainda não há lançamentos pra comparar meses. Conforme você lança, eu guardo o histórico e te conto qual foi o mês mais caro.";
        List<ComparativeBrain.Item> items = new ArrayList<ComparativeBrain.Item>();
        for (Map.Entry<Integer, long[]> e : hist.entrySet()) {
            long v = leftover ? e.getValue()[0] - e.getValue()[1] : e.getValue()[1];
            items.add(new ComparativeBrain.Item(monthLabelOfKey(e.getKey()), v));
        }
        if (dir != ComparativeBrain.NONE) {
            String ans = ComparativeBrain.rankingAnswer("Mês", items, dir, false,
                    leftover ? "o mês em que mais sobrou" : "seu mês mais caro",
                    leftover ? "o mês em que menos sobrou" : "seu mês menos caro");
            if (hist.size() == 1) ans += " Por enquanto só tenho esse mês de histórico.";
            return ans;
        }
        int worstKey = -1, bestKey = -1;
        long worst = -1, bestLeft = Long.MIN_VALUE;
        for (Map.Entry<Integer, long[]> e : hist.entrySet()) {
            if (e.getValue()[1] > worst) { worst = e.getValue()[1]; worstKey = e.getKey(); }
            long left = e.getValue()[0] - e.getValue()[1];
            if (left > bestLeft) { bestLeft = left; bestKey = e.getKey(); }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Seu mês mais caro foi ").append(monthLabelOfKey(worstKey))
                .append(", com ").append(money(worst)).append(" de gastos.");
        if (bestKey != worstKey) {
            sb.append(" Já o mês em que mais sobrou foi ").append(monthLabelOfKey(bestKey))
                    .append(" (").append(money(bestLeft)).append(").");
        }
        if (hist.size() == 1) sb.append(" Por enquanto só tenho esse mês de histórico, então ele ganha em tudo.");
        return sb.toString();
    }

    /** [sequência atual sem gastar, recorde, dias sem gastar no mês] */
    int[] noSpendStreaks() {
        java.util.Set<String> spendDays = new HashSet<String>();
        long earliest = System.currentTimeMillis();
        for (Tx t : txs) {
            if (t.income || !countable(t)) continue;
            spendDays.add(dateStr(t.ts));
            earliest = Math.min(earliest, t.ts);
        }
        Calendar day = Calendar.getInstance(PluggyImport.TZ_BR);
        day.setTimeInMillis(earliest);
        day.set(Calendar.HOUR_OF_DAY, 12);
        Calendar today = Calendar.getInstance(PluggyImport.TZ_BR);
        today.set(Calendar.HOUR_OF_DAY, 12);
        int record = 0, run = 0, monthFree = 0;
        int curMonth = today.get(Calendar.MONTH), curYear = today.get(Calendar.YEAR);
        while (day.getTimeInMillis() <= today.getTimeInMillis()) {
            boolean spent = spendDays.contains(dateStr(day.getTimeInMillis()));
            if (spent) run = 0;
            else {
                run++;
                record = Math.max(record, run);
                if (day.get(Calendar.MONTH) == curMonth && day.get(Calendar.YEAR) == curYear) monthFree++;
            }
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        return new int[]{run, record, monthFree};
    }

    String noSpendAnswer() {
        boolean anySpend = false;
        for (Tx t : txs) if (!t.income && countable(t)) { anySpend = true; break; }
        if (!anySpend) return "Você ainda não lançou gastos, então tecnicamente está invicto. Lança os gastos que eu conto a sequência de dias sem gastar de verdade.";
        int[] st = noSpendStreaks();
        if (st[0] == 0) return "Hoje já teve gasto lançado, então a sequência zerou. Seu recorde é de "
                + st[1] + (st[1] == 1 ? " dia" : " dias") + " sem gastar, e neste mês foram "
                + st[2] + " dias sem gastar nada.";
        return "Você está há " + st[0] + (st[0] == 1 ? " dia" : " dias")
                + " sem gastar. Seu recorde é de " + st[1] + " dias, e neste mês já foram "
                + st[2] + " dias sem gastar nada. Segura firme!";
    }

    String bestShoppingAnswer() {
        long since = System.currentTimeMillis() - 180L * 24 * 3600 * 1000;
        long[][] st = weekdayStats("Mercado", since);
        long txCount = 0;
        for (long v : st[2]) txCount += v;
        if (txCount < 4) {
            return "Ainda tenho poucos lançamentos de mercado (" + txCount
                    + ") pra apontar seu melhor dia com confiança. Lança as compras por algumas semanas que eu leio o padrão dos seus dias.";
        }
        int bestI = -1;
        long bestAvg = Long.MAX_VALUE;
        int worstI = -1;
        long worstAvg = -1;
        for (int i = 0; i < 7; i++) {
            if (st[2][i] == 0) continue;
            long avgPerBuy = st[0][i] / st[2][i];
            if (avgPerBuy < bestAvg) { bestAvg = avgPerBuy; bestI = i; }
            if (avgPerBuy > worstAvg) { worstAvg = avgPerBuy; worstI = i; }
        }
        return "Pelos seus lançamentos de mercado, " + WEEKDAY_NAMES[bestI]
                + " é quando suas compras saem mais baratas: média de " + money(bestAvg)
                + " por compra. O dia mais caro é " + WEEKDAY_NAMES[worstI] + " ("
                + money(worstAvg) + " por compra). Isso é leitura do seu padrão, não regra do mercado — "
                + "mas vale testar concentrar a compra grande na " + WEEKDAY_SHORT[bestI] + ".";
    }

    String weekOfMonthAnswer() {
        long[] weeks = new long[5];
        Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
        int curM = c.get(Calendar.MONTH), curY = c.get(Calendar.YEAR);
        for (Tx t : txs) {
            if (t.income || !countable(t)) continue;
            c.setTimeInMillis(t.ts);
            if (c.get(Calendar.MONTH) != curM || c.get(Calendar.YEAR) != curY) continue;
            int w = Math.min(4, (c.get(Calendar.DAY_OF_MONTH) - 1) / 7);
            weeks[w] += t.cents;
        }
        long total = 0;
        int maxW = 0;
        for (int i = 0; i < 5; i++) {
            total += weeks[i];
            if (weeks[i] > weeks[maxW]) maxW = i;
        }
        if (total == 0) return "Sem gastos neste mês ainda pra ver o ritmo por semana.";
        StringBuilder sb = new StringBuilder("Neste mês, por semana: ");
        for (int i = 0; i < 5; i++) {
            if (weeks[i] == 0 && i > 0) continue;
            if (i > 0) sb.append(", ");
            sb.append(i + 1).append("ª ").append(money(weeks[i]));
        }
        sb.append(". A semana mais pesada foi a ").append(maxW + 1).append("ª.");
        return sb.toString();
    }

    String boxNamesList() {
        StringBuilder sb = new StringBuilder();
        for (Box b : boxes) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(b.name);
        }
        return sb.toString();
    }

    String assistantSummary() {
        long in = monthIn();
        long out = monthOut();
        if (txs.isEmpty()) {
            return "Oi, " + activeProfile().name + "! Sou o Bibo, seu urso das finanças. Ainda não há lançamentos por aqui: define quanto você tem hoje na tela inicial, lança seus gastos e eu fico de olho em tudo pra você.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Oi! Sou o Bibo, teu urso das finanças. Olhei o mês pra ti:")
                .append("\n\n- Entraram ").append(money(in))
                .append("\n- Saíram ").append(money(out))
                .append("\n- ").append(in - out >= 0
                        ? "Sobraram " + money(in - out)
                        : "Faltaram " + money(out - in))
                .append(", e teu saldo está em ").append(money(balance()));
        Map<String, Long> byCat = monthOutByCat();
        if (!byCat.isEmpty()) {
            Map.Entry<String, Long> top = byCat.entrySet().iterator().next();
            sb.append("\n\nQuem mais pesou foi **").append(top.getKey())
                    .append("**, com ").append(money(top.getValue())).append(".");
        }
        if (profiles.size() > 1 && out > 0) {
            Profile topP = null;
            long topV = -1;
            for (Profile pr : profiles) {
                long v = monthOutOf(pr.id);
                if (v > topV) { topV = v; topP = pr; }
            }
            if (topP != null && topV > 0) {
                sb.append(" Quem mais gastou foi **").append(topP.name)
                        .append("**, com ").append(money(topV)).append(".");
            }
        }
        if (out > in && in > 0) {
            sb.append("\n\n*Atenção, e falo como teu urso de guarda: neste mês saiu mais do que entrou.*");
        } else if (in > out) {
            sb.append("\n\nBoa! Tu está no positivo neste mês, e eu tô comemorando daqui.");
        }
        return sb.toString();
    }

    /**
     * 1.7.0: texto rico da bolha do Bibo. O parser puro
     * (BiboRichText) entrega segmentos; aqui viram spans do Android:
     * negrito na Sora Bold, itálico, monospace discreto, valor em
     * reais em negrito na cor da marca, item de lista com recuo
     * pendurado e separador fino. Só a bolha do Bibo passa por aqui;
     * texto do usuário é sempre puro, sem formatação injetada.
     */
    CharSequence richBiboText(String text) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int bulletStart = -1;
        for (BiboRichText.Segment seg : BiboRichText.parse(text)) {
            if (seg.separator) {
                if (bulletStart >= 0) {
                    sb.setSpan(new LeadingMarginSpan.Standard(0, dp(14)),
                            bulletStart, sb.length(),
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    bulletStart = -1;
                }
                int start = sb.length();
                sb.append("\n────────────────\n");
                sb.setSpan(new ForegroundColorSpan(LINE), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(0.65f), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            boolean isBreak = seg.text.equals("\n") || seg.text.equals("\n\n");
            if (isBreak && bulletStart >= 0) {
                sb.setSpan(new LeadingMarginSpan.Standard(0, dp(14)),
                        bulletStart, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                bulletStart = -1;
            }
            int start = sb.length();
            sb.append(seg.text);
            int end = sb.length();
            if (seg.bullet && bulletStart < 0) bulletStart = start;
            if (end <= start) continue;
            if (seg.bold || seg.money) {
                sb.setSpan(new SoraSpan(fontBold), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (seg.italic) {
                sb.setSpan(new StyleSpan(Typeface.ITALIC), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (seg.mono) {
                sb.setSpan(new SoraSpan(Typeface.MONOSPACE), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new BackgroundColorSpan(TONAL_SOFT), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(0.92f), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (seg.money) {
                sb.setSpan(new ForegroundColorSpan(PRIMARY), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (bulletStart >= 0) {
            sb.setSpan(new LeadingMarginSpan.Standard(0, dp(14)),
                    bulletStart, sb.length(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb.length() == 0 ? text : sb;
    }

    /** Span de fonte própria: negrito continua Sora, não a do sistema. */
    static class SoraSpan extends MetricAffectingSpan {
        final Typeface typeface;
        SoraSpan(Typeface typeface) { this.typeface = typeface; }
        public void updateDrawState(TextPaint ds) { ds.setTypeface(typeface); }
        public void updateMeasureState(TextPaint ds) { ds.setTypeface(typeface); }
    }

    GradientDrawable bubbleBg(boolean user) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(user ? PRIMARY : CARD);
        float r = dp(20), small = dp(6);
        // cantos assimétricos sutis: o canto do "rabicho" é menor
        if (user) g.setCornerRadii(new float[]{r, r, r, r, small, small, r, r});
        else g.setCornerRadii(new float[]{r, r, r, r, r, r, small, small});
        return g;
    }

    String timeStr(long ts) {
        return new SimpleDateFormat("HH:mm", new Locale("pt", "BR")).format(new Date(ts));
    }

    /**
     * Bolha de conversa: assistente à esquerda (avatar só na 1ª da sequência),
     * usuário à direita, largura máxima ~78% e horário discreto.
     */
    View chatBubble(String text, boolean user) {
        return chatBubble(text, user, System.currentTimeMillis(),
                !user && lastChatFromUser);
    }

    View chatBubble(String text, boolean user, long ts, boolean showAvatar) {
        lastChatFromUser = user;
        LinearLayout wrap = row();
        wrap.setGravity(user ? Gravity.END : Gravity.START);
        wrap.setPadding(0, dp(2), 0, dp(2));
        if (!user) {
            if (showAvatar) {
                MascotView bibo = mascot(36, MascotView.HAPPY);
                LinearLayout.LayoutParams lpLogo = lp(dp(36), dp(36));
                lpLogo.setMargins(0, 0, dp(6), 0);
                wrap.addView(bibo, lpLogo);
            } else {
                wrap.addView(new View(this), lp(dp(42), dp(1))); // alinha a sequência
            }
        }
        LinearLayout bubble = col();
        bubble.setElevation(0f); // bolha plana, sem sombra
        bubble.setBackground(bubbleBg(user));
        bubble.setPadding(dp(14), dp(10), dp(14), dp(7));
        TextView body = tvW(text, 14.5f, user ? Color.WHITE : INK, 500);
        if (!user) body.setText(richBiboText(text));
        body.setLineSpacing(dp(4), 1f);
        bubble.addView(body);
        TextView time = tvW(timeStr(ts > 0 ? ts : System.currentTimeMillis()), 10,
                user ? Color.rgb(170, 205, 195) : MUTED, 500);
        time.setGravity(Gravity.END);
        LinearLayout.LayoutParams tp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.setMargins(dp(24), dp(3), 0, 0);
        bubble.addView(time, tp);
        int maxW = (int) (getResources().getDisplayMetrics().widthPixels * 0.74f);
        bubble.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.setMaxWidth(maxW);
        wrap.addView(bubble);
        return wrap;
    }

    /** Separador de dia na conversa única (hoje, ontem ou data). */
    View chatDaySeparator(long ts) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        java.util.Calendar m = java.util.Calendar.getInstance();
        m.setTimeInMillis(ts);
        String label;
        if (c.get(java.util.Calendar.YEAR) == m.get(java.util.Calendar.YEAR)
                && c.get(java.util.Calendar.DAY_OF_YEAR)
                        == m.get(java.util.Calendar.DAY_OF_YEAR)) {
            label = "Hoje";
        } else {
            c.add(java.util.Calendar.DAY_OF_YEAR, -1);
            if (c.get(java.util.Calendar.YEAR) == m.get(java.util.Calendar.YEAR)
                    && c.get(java.util.Calendar.DAY_OF_YEAR)
                            == m.get(java.util.Calendar.DAY_OF_YEAR)) {
                label = "Ontem";
            } else {
                label = new SimpleDateFormat("d 'de' MMMM 'de' yyyy",
                        new Locale("pt", "BR")).format(new Date(ts));
            }
        }
        TextView t = tvW(label, 11.5f, MUTED, 700);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(TONAL, 999));
        t.setPadding(dp(12), dp(5), dp(12), dp(5));
        LinearLayout wrap = row();
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(0, dp(12), 0, dp(8));
        wrap.addView(t);
        return wrap;
    }

    static boolean sameChatDay(long a, long b) {
        java.util.Calendar ca = java.util.Calendar.getInstance();
        java.util.Calendar cb = java.util.Calendar.getInstance();
        ca.setTimeInMillis(a); cb.setTimeInMillis(b);
        return ca.get(java.util.Calendar.YEAR) == cb.get(java.util.Calendar.YEAR)
                && ca.get(java.util.Calendar.DAY_OF_YEAR)
                        == cb.get(java.util.Calendar.DAY_OF_YEAR);
    }

    /**
     * Renderiza um chunk da conversa única (de {@code from} até
     * {@code to}, exclusivo) no início do contêiner, com separadores
     * de dia. Avatar só na primeira bolha de cada sequência do Bibo.
     */
    void renderChatChunk(int from, int to) {
        int insertAt = 0;
        long prevTs = from > 0 ? parseLongSafe(chatLog.get(from - 1)[2]) : 0;
        boolean prevUser = from > 0 && "1".equals(chatLog.get(from - 1)[1]);
        for (int i = from; i < to; i++) {
            String[] e = chatLog.get(i);
            long ts = parseLongSafe(e[2]);
            boolean user = "1".equals(e[1]);
            if (ts > 0 && (prevTs == 0 || !sameChatDay(prevTs, ts))) {
                chatContainer.addView(chatDaySeparator(ts), insertAt++);
                prevUser = true;
            }
            boolean avatar = !user && prevUser;
            chatContainer.addView(chatBubble(e[0], user, ts, avatar), insertAt++);
            prevTs = ts;
            prevUser = user;
        }
        lastChatFromUser = chatLog.isEmpty()
                || "1".equals(chatLog.get(chatLog.size() - 1)[1]);
    }

    static long parseLongSafe(String v) {
        try { return Long.parseLong(v); } catch (Exception e) { return 0; }
    }

    /** Rolar para cima perto do topo carrega o chunk anterior. */
    void maybeLoadOlderChat() {
        if (chatLoadingOlder || chatRenderedFrom <= 0
                || assistantScroll == null || chatContainer == null) return;
        if (assistantScroll.getScrollY() > dp(240)) return;
        chatLoadingOlder = true;
        final int to = chatRenderedFrom;
        final int from = Math.max(0, to - 40);
        final int oldHeight = chatContainer.getHeight();
        final int oldScroll = assistantScroll.getScrollY();
        renderChatChunk(from, to);
        chatRenderedFrom = from;
        chatContainer.post(new Runnable() {
            public void run() {
                int delta = chatContainer.getHeight() - oldHeight;
                assistantScroll.scrollTo(0, oldScroll + delta);
                chatLoadingOlder = false;
            }
        });
    }

    /**
     * Entrada da bolha nova: desliza do lado de quem fala + fade + scale
     * sutil (0.96 -> 1), ~260ms. Bolhas antigas não reanimam.
     */
    void bubbleEnterAnim(final View wrap, boolean user) {
        wrap.setAlpha(0f);
        wrap.setTranslationX(user ? dp(26) : -dp(26));
        wrap.setTranslationY(dp(10));
        wrap.setScaleX(0.96f);
        wrap.setScaleY(0.96f);
        wrap.setPivotX(user ? wrap.getWidth() : 0f);
        wrap.animate().alpha(1f).translationX(0f).translationY(0f)
                .scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new DecelerateInterpolator()).start();
        scrollChatToBottom();
        handler.postDelayed(new Runnable() {
            public void run() { scrollChatToBottom(); }
        }, 280);
    }

    void scrollChatToBottom() {
        if (assistantScroll == null) return;
        assistantScroll.post(new Runnable() {
            public void run() { assistantScroll.fullScroll(View.FOCUS_DOWN); }
        });
    }

    /** Créditos e licenças das bases públicas usadas no treino (v13). */
    void openModelCreditsSheet() {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(tvW("Sobre o modelo", 20, INK, 800));
                addSpace(sheet, 8);
                TextView d = tvW("Eu, o Bibo, rodo 100% neste aparelho: um classificador "
                        + "de intenções com tokenizer BPE e mapa semântico, mais um mini "
                        + "modelo de linguagem neural (GRU) que compõe parte das respostas. "
                        + "Números e fatos vêm sempre dos seus lançamentos, nunca do modelo "
                        + "generativo.\n\n"
                        + "O treino usou corpus próprio de finanças pessoais (1,2 milhão "
                        + "de exemplos sintéticos, 65 intenções) e bases públicas em "
                        + "português em escala: 306 mil conversas e 67 mil textos "
                        + "mantidos após filtro, 33 milhões de tokens, derivados "
                        + "(estatísticas e pesos, sem texto verbatim no app):\n\n"
                        + "• Polygl0t/gigaverbo-v2-sft — Apache-2.0\n"
                        + "• nicholasKluge/instruct-aira-dataset-v3 — Apache-2.0\n"
                        + "• rhaymison/orca-math-portuguese-64k — Apache-2.0\n"
                        + "• Antonio23AI/Wiki-Chat-PT — CC-BY-SA-4.0 (crédito e alterações: "
                        + "seleção, filtro e truncamento)\n"
                        + "• Wikipédia em português, via wikimedia/wikipedia — "
                        + "CC-BY-SA-3.0/GFDL (seleção de parágrafos e truncamento)\n\n"
                        + "Fonte Sora sob licença OFL. Seus dados e o aprendizado pessoal "
                        + "ficam só neste aparelho.", 14, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 18);
                Button ok = bigButton("Entendi", 1);
                ok.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { closeSheet(null); }
                });
                sheet.addView(ok);
            }
        });
    }

    /** Chips tocáveis com as interpretações prováveis (clarificação v13). */
    void addClarifyChips() {
        if (chatContainer == null || pendingClarifyIntents == null) return;
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout rowChips = row();
        rowChips.setPadding(dp(38), dp(6), dp(4), dp(8));
        List<IntentKind> options = new ArrayList<IntentKind>(pendingClarifyIntents);
        for (int i = 0; i < options.size(); i++) {
            final int idx = i;
            Button b = chip((i + 1) + ") " + intentLabel(options.get(i)), false, 0);
            b.setTextSize(13);
            b.setMinHeight(dp(38));
            b.setBackground(rounded(MINT_SOFT, 999));
            b.setTextColor(PRIMARY);
            b.setTypeface(fontSemi);
            LinearLayout.LayoutParams bp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            bp.setMargins(0, 0, dp(8), 0);
            b.setLayoutParams(bp);
            pressEffect(b);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { askAssistant(String.valueOf(idx + 1)); }
            });
            rowChips.addView(b);
        }
        scroll.addView(rowChips);
        chatContainer.addView(scroll);
    }

    void askAssistant(final String q) {
        long nowTs = System.currentTimeMillis();
        if (!chatLog.isEmpty()) {
            long prevTs = parseLongSafe(chatLog.get(chatLog.size() - 1)[2]);
            if (prevTs > 0 && !sameChatDay(prevTs, nowTs)
                    && chatContainer != null) {
                chatContainer.addView(chatDaySeparator(nowTs));
            }
        }
        chatLog.add(new String[]{q, "1", String.valueOf(nowTs)});
        saveChat();
        View userBubble = chatBubble(q, true);
        chatContainer.addView(userBubble);
        bubbleEnterAnim(userBubble, true);

        // "digitando" dentro de bolha do assistente, depois a resposta entra no lugar
        lastChatFromUser = false; // a resposta faz parte desta sequência
        LinearLayout wrap = row();
        wrap.setGravity(Gravity.START);
        wrap.setPadding(0, dp(2), 0, dp(2));
        MascotView bibo = mascot(36, MascotView.THINKING);
        LinearLayout.LayoutParams lpLogo = lp(dp(36), dp(36));
        lpLogo.setMargins(0, 0, dp(6), 0);
        wrap.addView(bibo, lpLogo);
        if (assistantMascot != null) assistantMascot.react(MascotView.THINKING, 1400);
        LinearLayout dots = row();
        dots.setElevation(0f); // bolha plana, sem sombra
        dots.setBackground(bubbleBg(false));
        dots.setPadding(dp(16), dp(15), dp(16), dp(15));
        final View[] dotViews = new View[3];
        for (int i = 0; i < 3; i++) {
            View d = new View(this);
            d.setBackground(rounded(PRIMARY, 999));
            LinearLayout.LayoutParams dpLp = lp(dp(7), dp(7));
            dpLp.setMargins(i == 0 ? 0 : dp(5), 0, 0, 0);
            dots.addView(d, dpLp);
            dotViews[i] = d;
        }
        wrap.addView(dots);
        typingView = wrap;
        chatContainer.addView(wrap);
        bubbleEnterAnim(wrap, false);
        final ValueAnimator pulse = ValueAnimator.ofFloat(0f, 3f);
        pulse.setDuration(900);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator anim) {
                float f = (Float) anim.getAnimatedValue();
                for (int i = 0; i < 3; i++) {
                    float ph = Math.abs(((f - i) % 3f + 3f) % 3f - 1f);
                    dotViews[i].setAlpha(0.3f + 0.7f * Math.max(0f, 1f - ph));
                    float sc = 0.8f + 0.35f * Math.max(0f, 1f - ph);
                    dotViews[i].setScaleX(sc);
                    dotViews[i].setScaleY(sc);
                    dotViews[i].setTranslationY(-dp(3) * Math.max(0f, 1f - ph));
                }
            }
        });
        running.add(pulse);
        pulse.start();
        scrollChatToBottom();

        handler.postDelayed(new Runnable() {
            public void run() {
                pulse.cancel();
                running.remove(pulse);
                if (typingView != null && typingView.getParent() == chatContainer) {
                    chatContainer.removeView(typingView);
                }
                typingView = null;
                String answer = assistantAnswer(q);
                if (assistantMascot != null) {
                    assistantMascot.setListening(false);
                    String low = answer.toLowerCase();
                    if (low.contains("atenção") || low.contains("gastou mais")
                            || low.contains("vencid") || low.contains("pendente")) {
                        assistantMascot.react(MascotView.WORRIED, 2200);
                    } else if (low.contains("positivo") || low.contains("parabéns")
                            || low.contains("meta atingida") || low.contains("comemorando")) {
                        assistantMascot.react(MascotView.CELEBRATE, 2200);
                    } else {
                        assistantMascot.react(MascotView.HAPPY, 1600);
                    }
                }
                chatLog.add(new String[]{answer, "0", String.valueOf(System.currentTimeMillis())});
                saveChat();
                View botBubble = chatBubble(answer, false);
                chatContainer.addView(botBubble);
                bubbleEnterAnim(botBubble, false);
                if (pendingClarifyIntents != null && !pendingClarifyIntents.isEmpty()) {
                    addClarifyChips();
                }
                scrollChatToBottom();
                if (pendingActionType != null) {
                    handler.postDelayed(new Runnable() {
                        public void run() { showPendingActionSheet(); }
                    }, 420);
                }
            }
        }, 750);
    }

    /**
     * Assistente = chat de verdade: cabeçalho fixo, área de mensagens
     * rolável flexível, perguntas rápidas em chips horizontais e composer
     * fixo embaixo (acima da navegação, sem ser coberto pelo teclado).
     */
    View buildAssistantPage() {
        LinearLayout root = col();
        root.setBackgroundColor(BG);

        // cabeçalho fixo
        LinearLayout head = row();
        head.setPadding(dp(24), dp(16), dp(24), dp(14));
        assistantMascot = mascot(52, MascotView.NEUTRAL);
        head.addView(assistantMascot);
        LinearLayout titles = col();
        titles.setPadding(dp(10), 0, 0, 0);
        titles.addView(tvW("Bibo", 17.5f, INK, 800));
        addSpace(titles, 3);
        LinearLayout status = row();
        View dot = new View(this);
        dot.setBackground(rounded(GREEN, 999));
        status.addView(dot, lp(dp(8), dp(8)));
        TextView st = tvW("seu urso das finanças • modelo local, sem internet", 12, MUTED, 500);
        st.setPadding(dp(6), 0, 0, 0);
        status.addView(st);
        titles.addView(status);
        head.addView(titles, weightLp());
        root.addView(head);
        root.addView(divider());

        // mensagens (rolável, ocupa o espaço flexível)
        assistantScroll = new ScrollView(this);
        assistantScroll.setVerticalScrollBarEnabled(false);
        assistantScroll.setFillViewport(true);
        chatContainer = col();
        chatContainer.setPadding(dp(20), dp(16), dp(20), dp(10));
        assistantScroll.addView(chatContainer);
        root.addView(assistantScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // Conversa única e contínua: abre nas mensagens recentes e o
        // histórico antigo carrega em chunks ao rolar para cima, sem
        // travar nem perder a posição. Sem chat temporário por dia.
        if (chatLog.isEmpty()) {
            lastChatFromUser = true;
            chatContainer.addView(chatBubble(assistantSummary(), false));
            chatRenderedFrom = 0;
        } else {
            chatRenderedFrom = Math.max(0, chatLog.size() - 40);
            renderChatChunk(chatRenderedFrom, chatLog.size());
        }
        assistantScroll.setOnScrollChangeListener(
                new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                if (y < oy) maybeLoadOlderChat();
            }
        });
        scrollChatToBottom();

        // perguntas rápidas: chips pequenos em uma linha rolável lateral
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.setHorizontalFadingEdgeEnabled(true);
        chipsScroll.setFadingEdgeLength(dp(28));
        chipsScroll.setClipToPadding(false);
        chipsScroll.setPadding(0, 0, 0, 0);
        LinearLayout chipsRow = row();
        chipsRow.setPadding(dp(20), dp(10), dp(20), dp(6));
        List<String> quickList = new ArrayList<String>();
        quickList.add("Quanto gastei esse mês?");
        if (profiles.size() > 1) quickList.add("Quem gastou mais?");
        quickList.add("Qual meu maior gasto?");
        quickList.add("Como tá meu saldo?");
        if (!fixedCosts.isEmpty()) quickList.add("E os custos fixos?");
        if (!boxes.isEmpty()) quickList.add("Como estão as caixinhas?");
        quickList.add("Posso gastar 200 reais?");
        quickList.add("Qual dia eu mais gasto?");
        quickList.add("Quantos dias sem gastar?");
        quickList.add("Como tá minha meta?");
        quickList.add("O que tu lembra de mim?");
        quickList.add("Quero planejar uma viagem");
        String[] quick = quickList.toArray(new String[0]);
        int chipIdx = 0;
        for (final String q : quick) {
            Button b = chip(q, false, 0);
            b.setTextSize(13);
            b.setMinHeight(dp(38));
            b.setBackground(rounded(MINT_SOFT, 999));
            b.setTextColor(PRIMARY);
            b.setTypeface(fontSemi);
            LinearLayout.LayoutParams bp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            bp.setMargins(0, 0, dp(8), 0);
            b.setLayoutParams(bp);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { askAssistant(q); }
            });
            chipsRow.addView(b);
            enterAnim(b, 120 + chipIdx * 70L); // escalonado só na 1ª construção
            chipIdx++;
        }
        chipsScroll.addView(chipsRow);
        chipsScroll.post(new Runnable() {
            public void run() { chipsScroll.scrollTo(0, 0); } // primeiro chip inteiro visível
        });
        root.addView(chipsScroll);

        // composer fixo: campo que cresce + enviar circular
        root.addView(divider());
        LinearLayout composer = row();
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(CARD);
        composer.setPadding(dp(16), dp(10), dp(16), dp(12));
        final EditText msg = new EditText(this);
        styleEditText(msg);
        msg.setHint("Fala com o Bibo…");
        msg.setTextSize(15);
        msg.setTypeface(fontMedium);
        msg.setTextColor(INK);
        msg.setHintTextColor(MUTED);
        msg.setBackground(rounded(TONAL, 24));
        msg.setPadding(dp(16), dp(13), dp(16), dp(13));
        msg.setMinHeight(dp(50));
        msg.setMaxLines(4);
        msg.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        composer.addView(msg, weightLp());

        final FrameLayout send = new FrameLayout(this);
        send.setBackground(rounded(ACCENT, 999));
        ImageView sendIcon = icon(R.drawable.ic_send, 22, ON_ACCENT);
        FrameLayout.LayoutParams sip = new FrameLayout.LayoutParams(dp(22), dp(22));
        sip.gravity = Gravity.CENTER;
        send.addView(sendIcon, sip);
        LinearLayout.LayoutParams sendLp = lp(dp(50), dp(50));
        sendLp.setMargins(dp(10), 0, 0, 0);
        send.setLayoutParams(sendLp);
        send.setAlpha(0.45f); // esmaecido enquanto vazio
        send.setEnabled(false);
        pressEffect(send);
        composer.addView(send);
        root.addView(composer);

        msg.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                boolean has = s.toString().trim().length() > 0;
                send.setEnabled(has);
                // O Bibo presta atenção enquanto a pessoa digita.
                if (assistantMascot != null) assistantMascot.setListening(has);
                send.animate().alpha(has ? 1f : 0.45f).setDuration(150).start();
            }
            public void afterTextChanged(Editable e) { }
        });
        msg.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) scrollChatToBottom(); // teclado não cobre a conversa
            }
        });
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String q = msg.getText().toString().trim();
                if (q.isEmpty()) return;
                msg.setText("");
                askAssistant(q);
            }
        });
        return root;
    }

    // ---------- Perfil (seções claras, uma coisa por linha) ----------
    void buildProfile(LinearLayout c) {
        header(c, "Perfil", null);
        profileDynamic = col();
        c.addView(profileDynamic);
        fillProfile();
        dirty.remove(TabKind.PROFILE);
    }

    void refreshProfile() {
        dirty.remove(TabKind.PROFILE);
        if (profileDynamic == null) return;
        fillProfile();
    }

    TextView sectionTitle(String text) {
        TextView t = eyebrow(text, MUTED);
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(2), dp(28), 0, dp(10));
        t.setLayoutParams(p);
        return t;
    }

    LinearLayout sectionCard() {
        LinearLayout c = col();
        c.setBackground(rounded(CARD, 20));
        c.setPadding(dp(6), dp(4), dp(6), dp(4));
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        c.setLayoutParams(p);
        return c;
    }

    /** Linha de lista: ícone + título/descrição + acessório (switch/chevron/valor). */
    LinearLayout listRow(int iconRes, String title, String sub, int tint) {
        LinearLayout r = row();
        r.setLayoutParams(rowLp());
        r.setPadding(dp(12), dp(13), dp(12), dp(13));
        r.addView(iconBadge(iconRes, MINT_SOFT, tint, 42, 21));
        LinearLayout mid = col();
        mid.setPadding(dp(12), 0, dp(8), 0);
        mid.addView(oneLine(tvW(title, 15.5f, INK, 600)));
        if (sub != null) {
            addSpace(mid, 2);
            TextView s = tvW(sub, 12.5f, MUTED, 500);
            s.setLineSpacing(dp(2), 1f);
            mid.addView(s);
        }
        r.addView(mid, weightLp());
        return r;
    }

    /** Indicativo visível da versão instalada, direto do pacote. */
    String appVersionName() {
        try {
            String v = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
            if (v != null && !v.isEmpty()) return v;
        } catch (Exception ignored) { }
        return "1.3.4";
    }

    void fillProfile() {
        profileDynamic.removeAllViews();

        // cabeçalho
        LinearLayout prof = col();
        prof.setBackground(gradientPrimary(24));
        prof.setPadding(dp(20), dp(20), dp(20), dp(20));
        LinearLayout r = row();
        Profile ap = activeProfile();
        TextView avatar = tvW(ap.name.trim().isEmpty() ? "?" : ap.name.trim().substring(0, 1).toUpperCase(new Locale("pt", "BR")), 24, Color.WHITE, 800);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(glass(999)); // mesmo vidro fosco do ocultar saldo
        r.addView(avatar, lp(dp(62), dp(62)));
        LinearLayout mid = col();
        mid.setPadding(dp(14), 0, 0, 0);
        mid.addView(tvW(ap.name, 20, Color.WHITE, 800));
        addSpace(mid, 3);
        mid.addView(tvW(profiles.size() > 1 ? "Casa em conjunto • " + profiles.size() + " perfis" : "Controle de gastos pessoal", 13.5f, Color.rgb(190, 220, 210), 500));
        addSpace(mid, 2);
        mid.addView(num(tvW("Saldo: " + money(balance()) + " • " + txs.size()
                + (txs.size() == 1 ? " lançamento" : " lançamentos"),
                12.5f, Color.rgb(190, 220, 210), 500)));
        r.addView(mid, weightLp());
        prof.addView(r);
        addSpace(prof, 10);
        TextView versionTag = tvW("Meu Bolso " + appVersionName(),
                12.5f, Color.rgb(190, 220, 210), 700);
        versionTag.setBackground(glass(999));
        versionTag.setPadding(dp(12), dp(5), dp(12), dp(5));
        LinearLayout.LayoutParams vtLp = lp(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        versionTag.setLayoutParams(vtLp);
        prof.addView(versionTag);
        profileDynamic.addView(prof);

        // seção Aparência (tema claro/escuro/sistema)
        profileDynamic.addView(sectionTitle("Aparência"));
        LinearLayout themeCard = sectionCard();
        LinearLayout themeRow = listRow(R.drawable.ic_spark, "Tema do app",
                "Claro, escuro ou o do aparelho", PRIMARY);
        themeCard.addView(themeRow);
        LinearLayout themeSegWrap = col();
        themeSegWrap.setPadding(dp(12), dp(2), dp(12), dp(14));
        LinearLayout themeSeg = row();
        themeSeg.setBackground(rounded(TONAL, 999));
        themeSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
        final Object[][] themeOpts = {{"Claro", ThemeMode.LIGHT},
                {"Escuro", ThemeMode.DARK}, {"Sistema", ThemeMode.SYSTEM}};
        for (final Object[] opt : themeOpts) {
            Button b = new Button(this);
            flatButton(b);
            b.setText((String) opt[0]);
            b.setAllCaps(false);
            b.setTextSize(14);
            styleSegment(b, opt[1] == themeMode);
            pressEffect(b);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (opt[1] != themeMode) {
                        setThemeMode((ThemeMode) opt[1]);
                        selectTab(TabKind.PROFILE);
                    }
                }
            });
            themeSeg.addView(b, new LinearLayout.LayoutParams(0, dp(46), 1f));
        }
        themeSegWrap.addView(themeSeg);
        themeCard.addView(themeSegWrap);
        profileDynamic.addView(themeCard);

        // seção Perfis da casa
        profileDynamic.addView(sectionTitle("Perfis da casa"));
        LinearLayout profilesCard = sectionCard();
        boolean firstPr = true;
        for (final Profile pr : profiles) {
            if (!firstPr) {
                View d = divider();
                LinearLayout.LayoutParams dpLp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                dpLp.setMargins(dp(66), 0, dp(12), 0);
                d.setLayoutParams(dpLp);
                profilesCard.addView(d);
            }
            firstPr = false;
            LinearLayout prRow = row();
            prRow.setPadding(dp(12), dp(12), dp(12), dp(12));
            prRow.addView(avatarView(pr, 44));
            LinearLayout pmid = col();
            pmid.setPadding(dp(12), 0, dp(8), 0);
            pmid.addView(tvW(pr.name, 15.5f, INK, 600));
            addSpace(pmid, 2);
            pmid.addView(tvW(pr.id.equals(activeProfileId)
                    ? "Perfil ativo • gastou " + money(monthOutOf(pr.id)) + " no mês"
                    : "Gastou " + money(monthOutOf(pr.id)) + " no mês", 12.5f, MUTED, 500));
            prRow.addView(pmid, weightLp());
            if (pr.id.equals(activeProfileId)) prRow.addView(icon(R.drawable.ic_check, 21, PRIMARY));
            prRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
            pressEffect(prRow);
            prRow.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openProfileSheet(pr); }
            });
            profilesCard.addView(prRow);
        }
        View divProf = divider();
        LinearLayout.LayoutParams divPLp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divPLp.setMargins(dp(66), 0, dp(12), 0);
        divProf.setLayoutParams(divPLp);
        profilesCard.addView(divProf);
        LinearLayout addRow = listRow(R.drawable.ic_plus, "Adicionar pessoa",
                "Para usar em conjunto, ex.: casal", PRIMARY);
        addRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        pressEffect(addRow);
        addRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openProfileSheet(null); }
        });
        profilesCard.addView(addRow);
        profileDynamic.addView(profilesCard);

        // seção Meta
        profileDynamic.addView(sectionTitle("Meta"));
        LinearLayout metaCard = sectionCard();
        long goal = prefs.getLong("goal_cents", 0);
        long saved = monthIn() - monthOut();
        int pct = goal > 0 ? (int) Math.max(0, Math.min(100, saved * 100 / goal)) : 0;
        LinearLayout metaRow = listRow(R.drawable.ic_target, "Meta mensal de economia",
                goal > 0
                        ? money(Math.max(0, saved)) + " de " + money(goal) + " (" + pct + "%)"
                        : "Nenhuma meta definida ainda",
                PRIMARY);
        TextView edit = tvW(goal > 0 ? "Editar" : "Definir", 14, PRIMARY, 700);
        edit.setPadding(dp(6), dp(6), dp(2), dp(6));
        metaRow.addView(edit);
        metaRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        pressEffect(metaRow);
        metaRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openGoalSheet(); }
        });
        metaCard.addView(metaRow);
        if (goal > 0) {
            LinearLayout barWrap = col();
            barWrap.setPadding(dp(66), 0, dp(16), dp(14));
            LinearLayout barBg = row();
            barBg.setBackground(rounded(MINT_SOFT, 999));
            View fill = new View(this);
            fill.setBackground(rounded(ACCENT, 999));
            float f = barFrac(pct / 100f);
            barBg.addView(fill, new LinearLayout.LayoutParams(0, dp(7), f));
            barBg.addView(new View(this),
                    new LinearLayout.LayoutParams(0, dp(7), 1f - f));
            barWrap.addView(barBg);
            metaCard.addView(barWrap);
        }
        profileDynamic.addView(metaCard);

        // seção Preferências
        profileDynamic.addView(sectionTitle("Preferências"));
        LinearLayout prefCard = sectionCard();
        LinearLayout swRow = listRow(R.drawable.ic_eye_off, "Saldo oculto ao abrir",
                "O app abre com o saldo escondido na tela inicial.", PRIMARY);
        final BolsoToggle toggle = new BolsoToggle(this, prefs.getBoolean("hide_on_open", false));
        toggle.listener = new OnToggleListener() {
            public void onToggle(boolean checked) {
                prefs.edit().putBoolean("hide_on_open", checked).apply();
                snack(checked ? "Saldo oculto ao abrir" : "Saldo visível ao abrir");
            }
        };
        swRow.addView(toggle);
        swRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggle.setChecked(!toggle.checked, true); }
        });
        prefCard.addView(swRow);
        profileDynamic.addView(prefCard);

        // seção Movimentações de dinheiro (igual à folha do Mercado
        // Pago): desligado por padrão; ligado, entra nos indicadores.
        profileDynamic.addView(sectionTitle("Movimentações de dinheiro"));
        LinearLayout flowCard = sectionCard();
        LinearLayout ownRow = listRow(R.drawable.ic_layers,
                "Incluir transferências para contas próprias",
                includeOwnTransfers
                        ? "Contando nas entradas e gastos do mês"
                        : "Fora das entradas e gastos do mês", PRIMARY);
        final BolsoToggle ownToggle = new BolsoToggle(this, includeOwnTransfers);
        ownToggle.listener = new OnToggleListener() {
            public void onToggle(boolean checked) {
                includeOwnTransfers = checked;
                prefs.edit().putBoolean("flow_include_own", checked).apply();
                snack(checked
                        ? "Contas próprias incluídas nos indicadores"
                        : "Contas próprias fora dos indicadores");
                onDataChanged();
                refreshVisible();
            }
        };
        ownRow.addView(ownToggle);
        ownRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ownToggle.setChecked(!ownToggle.checked, true);
            }
        });
        flowCard.addView(ownRow);
        View divFlow = divider();
        LinearLayout.LayoutParams divFlowLp = lp(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divFlowLp.setMargins(dp(66), 0, dp(12), 0);
        divFlow.setLayoutParams(divFlowLp);
        flowCard.addView(divFlow);
        LinearLayout wdRow = listRow(R.drawable.ic_receipt, "Incluir saques",
                includeWithdrawals
                        ? "Contando nos gastos do mês"
                        : "Fora dos gastos: gasto é ao usar o dinheiro vivo",
                PRIMARY);
        final BolsoToggle wdToggle = new BolsoToggle(this, includeWithdrawals);
        wdToggle.listener = new OnToggleListener() {
            public void onToggle(boolean checked) {
                includeWithdrawals = checked;
                prefs.edit().putBoolean("flow_include_withdrawals", checked)
                        .apply();
                snack(checked ? "Saques incluídos nos gastos"
                        : "Saques fora dos gastos");
                onDataChanged();
                refreshVisible();
            }
        };
        wdRow.addView(wdToggle);
        wdRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                wdToggle.setChecked(!wdToggle.checked, true);
            }
        });
        flowCard.addView(wdRow);
        profileDynamic.addView(flowCard);

        // seção Assistente (memória + lembretes consentidos)
        profileDynamic.addView(sectionTitle("Bibo"));
        LinearLayout assistCard = sectionCard();
        int memCount = activeMemories().size();
        LinearLayout memRow = listRow(R.drawable.ic_spark, "Memória do Bibo",
                memCount == 0 ? "Planos e fatos que eu guardo conversando"
                        : memCount + (memCount == 1 ? " plano guardado" : " planos guardados")
                        + " • toque para ver, editar ou apagar",
                PRIMARY);
        memRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        pressEffect(memRow);
        memRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openMemoryScreen(); }
        });
        assistCard.addView(memRow);
        View divA = divider();
        LinearLayout.LayoutParams divALp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divALp.setMargins(dp(66), 0, dp(12), 0);
        divA.setLayoutParams(divALp);
        assistCard.addView(divA);
        LinearLayout remRow = listRow(R.drawable.ic_bell, "Lembretes do Bibo",
                remindersOn
                        ? "Check-ins sobre planos, caixinhas e vencimentos, no fim da tarde"
                        : "Desligado. Eu só chamo se você deixar, sem spam",
                PRIMARY);
        final BolsoToggle remToggle = new BolsoToggle(this, remindersOn);
        remToggle.listener = new OnToggleListener() {
            public void onToggle(boolean checked) {
                if (checked) {
                    remToggle.setChecked(false, false);
                    requestRemindersConsent();
                } else {
                    remindersOn = false;
                    prefs.edit().putBoolean("reminders_on", false).apply();
                    scheduleReminders();
                    snack("Lembretes desligados");
                    dirty.add(TabKind.PROFILE);
                    refreshVisible();
                }
            }
        };
        remRow.addView(remToggle);
        remRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { remToggle.setChecked(!remToggle.checked, true); }
        });
        assistCard.addView(remRow);
        View divB = divider();
        LinearLayout.LayoutParams divBLp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divBLp.setMargins(dp(66), 0, dp(12), 0);
        divB.setLayoutParams(divBLp);
        assistCard.addView(divB);
        LinearLayout soundRow = listRow(R.drawable.ic_bell, "Sons do Bibo",
                "Moedas na entrada, pop ao tocar, comemoração na meta. "
                        + "Discreto e quieto no modo silencioso",
                PRIMARY);
        final BolsoToggle soundToggle = new BolsoToggle(this,
                prefs.getBoolean("bibo_sound", true));
        soundToggle.listener = new OnToggleListener() {
            public void onToggle(boolean checked) {
                prefs.edit().putBoolean("bibo_sound", checked).apply();
                if (checked) {
                    BiboSounds.play(MainActivity.this, prefs, BiboSounds.COIN);
                    snack("Sons do Bibo ligados");
                } else {
                    snack("Sons do Bibo desligados");
                }
            }
        };
        soundRow.addView(soundToggle);
        soundRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                soundToggle.setChecked(!soundToggle.checked, true);
            }
        });
        assistCard.addView(soundRow);
        if (remindersOn) {
            LinearLayout freqWrap = col();
            freqWrap.setPadding(dp(12), dp(2), dp(12), dp(14));
            LinearLayout freqSeg = row();
            freqSeg.setBackground(rounded(TONAL, 999));
            freqSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
            final Object[][] freqOpts = {{"2x/semana", ReminderFreq.TWICE_WEEK},
                    {"Semanal", ReminderFreq.WEEKLY},
                    {"Diário", ReminderFreq.DAILY}};
            for (final Object[] opt : freqOpts) {
                Button b = new Button(this);
                flatButton(b);
                b.setText((String) opt[0]);
                b.setAllCaps(false);
                b.setTextSize(13.5f);
                styleSegment(b, opt[1] == reminderFreq);
                pressEffect(b);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        reminderFreq = (ReminderFreq) opt[1];
                        reminderFreqRaw = "";
                        prefs.edit().putString("reminder_freq",
                                reminderFreq.key).apply();
                        scheduleReminders();
                        dirty.add(TabKind.PROFILE);
                        refreshVisible();
                    }
                });
                freqSeg.addView(b, new LinearLayout.LayoutParams(0, dp(44), 1f));
            }
            freqWrap.addView(freqSeg);
            assistCard.addView(freqWrap);
        }
        // v13: aprendizado pessoal + créditos do modelo
        View divLearn = divider();
        LinearLayout.LayoutParams divLearnLp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divLearnLp.setMargins(dp(66), 0, dp(12), 0);
        divLearn.setLayoutParams(divLearnLp);
        assistCard.addView(divLearn);
        int learned = brain().personalExampleCount();
        LinearLayout learnRow = listRow(R.drawable.ic_spark, "Aprendizado pessoal",
                learned == 0
                        ? "Quando você me corrige, eu aprendo aqui no aparelho"
                        : learned + (learned == 1 ? " correção aprendida" : " correções aprendidas")
                        + " neste aparelho • toque para resetar",
                PRIMARY);
        learnRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        pressEffect(learnRow);
        learnRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmSheet(R.drawable.ic_spark, "Resetar aprendizado pessoal?",
                        "As correções que eu aprendi com você neste aparelho serão apagadas. "
                                + "O modelo base, suas memórias e lançamentos ficam.",
                        "Resetar", false, new Runnable() {
                            public void run() {
                                brain().resetPersonal();
                                savePersonalLearning();
                                prototypes().clear();
                                prefs.edit().remove("bibo_prototypes_"
                                        + activeProfile().id).apply();
                                snack("Aprendizado pessoal resetado");
                                dirty.add(TabKind.PROFILE);
                                refreshVisible();
                            }
                        });
            }
        });
        assistCard.addView(learnRow);
        View divModel = divider();
        LinearLayout.LayoutParams divModelLp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divModelLp.setMargins(dp(66), 0, dp(12), 0);
        divModel.setLayoutParams(divModelLp);
        assistCard.addView(divModel);
        LinearLayout modelRow = listRow(R.drawable.ic_layers, "Sobre o modelo",
                "Mini modelo local treinado com dados públicos em português",
                PRIMARY);
        modelRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        pressEffect(modelRow);
        modelRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openModelCreditsSheet(); }
        });
        assistCard.addView(modelRow);
        profileDynamic.addView(assistCard);

        // v14: contas, cartões, orçamentos, ferramentas, PIN
        View featSection = features().profileSection();
        if (featSection != null) profileDynamic.addView(featSection);

        // seção Dados
        profileDynamic.addView(sectionTitle("Dados"));
        LinearLayout dataCard = sectionCard();
        LinearLayout exRow = listRow(R.drawable.ic_layers, "Lançamentos de exemplo",
                "Adiciona exemplos para explorar o app", PRIMARY);
        exRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        pressEffect(exRow);
        exRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmSheet(R.drawable.ic_layers, "Carregar exemplos?",
                        "Seis lançamentos de exemplo serão adicionados ao seu extrato. Você pode excluí-los depois, um a um.",
                        "Carregar exemplos", false, new Runnable() {
                            public void run() {
                                loadExamples();
                                onDataChanged();
                                selectTab(TabKind.HOME);
                                snack("Exemplos carregados");
                            }
                        });
            }
        });
        dataCard.addView(exRow);
        View div = divider();
        LinearLayout.LayoutParams divP = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divP.setMargins(dp(66), 0, dp(12), 0);
        div.setLayoutParams(divP);
        dataCard.addView(div);
        LinearLayout wipeRow = listRow(R.drawable.ic_trash, "Apagar todos os dados",
                "Remove lançamentos, fixos e caixinhas", RED);
        // título destrutivo em terracota
        LinearLayout wipeMid = (LinearLayout) wipeRow.getChildAt(1);
        ((TextView) wipeMid.getChildAt(0)).setTextColor(RED);
        wipeRow.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        pressEffect(wipeRow);
        wipeRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmSheet(R.drawable.ic_trash, "Apagar todos os dados?",
                        "Lançamentos, meta, custos fixos, caixinhas, contas, cartões, orçamentos, a memória do Bibo e as credenciais do Open Finance serão apagados deste aparelho. Perfis, tema e PIN ficam. Não dá pra desfazer.",
                        "Apagar tudo", true, new Runnable() {
                            public void run() {
                                txs.clear();
                                features().wipeAll();
                                fixedCosts.clear();
                                boxes.clear();
                                memories.clear();
                                dialogueStage = DialogueStage.NONE;
                                dialogueMemoryId = "";
                                chatLog.clear();
                                chatRenderedFrom = 0;
                                prefs.edit().remove("bibo_chat").apply();
                                prefs.edit().remove("txs").remove("goal_cents")
                                        .remove("fixed_costs").remove("boxes").remove("assistant_memories").remove("dialogue_state").apply();
                                if (chatContainer != null) {
                                    chatContainer.removeAllViews();
                                    lastChatFromUser = true;
                                    chatContainer.addView(chatBubble(assistantSummary(), false));
                                }
                                onDataChanged();
                                selectTab(TabKind.HOME);
                                snack("Dados apagados");
                            }
                        });
            }
        });
        dataCard.addView(wipeRow);
        profileDynamic.addView(dataCard);

        // seção Sobre
        profileDynamic.addView(sectionTitle("Sobre"));
        LinearLayout aboutCard = sectionCard();
        LinearLayout aboutRow = row();
        aboutRow.setPadding(dp(12), dp(13), dp(12), dp(13));
        LogoView logo = new LogoView(this, true);
        aboutRow.addView(logo, lp(dp(44), dp(44)));
        LinearLayout aboutMid = col();
        aboutMid.setPadding(dp(12), 0, dp(8), 0);
        aboutMid.addView(wordmark(18, INK));
        addSpace(aboutMid, 2);
        aboutMid.addView(tvW("Meu Bolso " + appVersionName(), 12.5f, MUTED, 500));
        aboutRow.addView(aboutMid, weightLp());
        aboutCard.addView(aboutRow);
        View div2 = divider();
        LinearLayout.LayoutParams div2P = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        div2P.setMargins(dp(68), 0, dp(12), 0);
        div2.setLayoutParams(div2P);
        aboutCard.addView(div2);
        LinearLayout lockRow = listRow(R.drawable.ic_lock, "Seus dados ficam neste aparelho",
                "Internet só para sincronizar o Open Finance, se você configurar. "
                        + "Notificação só se você ligar os lembretes", PRIMARY);
        aboutCard.addView(lockRow);
        profileDynamic.addView(aboutCard);
        addSpace(profileDynamic, 8);
    }

    // ---------- perfis da casa ----------
    void invalidateAssistantPage() {
        View page = pages.remove(TabKind.ASSISTANT);
        if (page != null && pageHost != null) pageHost.removeView(page);
        View hist = pages.remove(TabKind.HISTORY);
        if (hist != null && pageHost != null) pageHost.removeView(hist);
        historyList = null;
    }

    void openProfileSheet(final Profile existing) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(tvW(existing == null ? "Adicionar pessoa" : existing.name, 20, INK, 800));
                addSpace(sheet, 6);
                TextView d = tvW(existing == null
                        ? "A pessoa entra na casa e os lançamentos dela ficam no nome dela. O saldo continua em conjunto."
                        : "Renomeie, troque a cor ou ative este perfil.", 14, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 16);
                final EditText name = input("Nome, ex.: Maria", false);
                if (existing != null) name.setText(existing.name);
                sheet.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 16);
                sheet.addView(eyebrow("Cor do avatar", MUTED));
                addSpace(sheet, 10);
                final int[] selColor = {existing != null ? existing.colorIdx : profiles.size() % PROFILE_COLORS.length};
                final LinearLayout colorRow = row();
                final List<View> colorDots = new ArrayList<View>();
                for (int i = 0; i < PROFILE_COLORS.length; i++) {
                    final int idx = i;
                    final FrameLayout dot = new FrameLayout(MainActivity.this);
                    View inner = new View(MainActivity.this);
                    inner.setBackground(rounded(PROFILE_COLORS[i], 999));
                    FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(34), dp(34));
                    ip.gravity = Gravity.CENTER;
                    dot.addView(inner, ip);
                    dot.setLayoutParams(lp(dp(44), dp(44)));
                    dot.setContentDescription(PROFILE_COLOR_NAMES[i]);
                    if (idx == selColor[0]) dot.setBackground(rounded(MINT_SOFT, 999));
                    pressEffect(dot);
                    dot.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            selColor[0] = idx;
                            for (int j = 0; j < colorDots.size(); j++) {
                                colorDots.get(j).setBackground(j == idx ? rounded(MINT_SOFT, 999) : null);
                            }
                        }
                    });
                    colorDots.add(dot);
                    colorRow.addView(dot);
                }
                sheet.addView(colorRow);
                if (existing != null) {
                    addSpace(sheet, 20);
                    sheet.addView(eyebrow("Foto de perfil", MUTED));
                    addSpace(sheet, 10);
                    LinearLayout photoRow = row();
                    photoRow.addView(avatarView(existing, 56));
                    LinearLayout photoMid = col();
                    photoMid.setPadding(dp(14), 0, 0, 0);
                    boolean hasPhoto = avatarBitmap(existing) != null;
                    photoMid.addView(tvW(hasPhoto ? "Foto atual" : "Sem foto ainda",
                            14.5f, INK, 600));
                    addSpace(photoMid, 4);
                    LinearLayout photoActions = row();
                    TextView change = tvW(hasPhoto ? "Trocar foto" : "Escolher foto",
                            14, PRIMARY, 700);
                    change.setPadding(0, dp(6), dp(18), dp(6));
                    pressEffect(change);
                    change.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            closeSheet(new Runnable() {
                                public void run() { pickProfilePhoto(existing); }
                            });
                        }
                    });
                    photoActions.addView(change);
                    if (hasPhoto) {
                        TextView remove = tvW("Remover", 14, RED, 700);
                        remove.setPadding(0, dp(6), 0, dp(6));
                        pressEffect(remove);
                        remove.setOnClickListener(new View.OnClickListener() {
                            public void onClick(View v) {
                                closeSheet(new Runnable() {
                                    public void run() { removeProfilePhoto(existing); }
                                });
                            }
                        });
                        photoActions.addView(remove);
                    }
                    photoMid.addView(photoActions);
                    photoRow.addView(photoMid, weightLp());
                    sheet.addView(photoRow);
                }
                addSpace(sheet, 20);
                Button saveBtn = bigButton(existing == null ? "Adicionar pessoa" : "Salvar alterações", 1);
                saveBtn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String nm = name.getText().toString().trim();
                        if (nm.isEmpty()) { shake(name); return; }
                        if (existing == null) {
                            Profile pr = new Profile();
                            pr.id = "p" + System.currentTimeMillis();
                            pr.name = nm;
                            pr.colorIdx = selColor[0];
                            profiles.add(pr);
                            save();
                            invalidateAssistantPage();
                            onDataChanged();
                            closeSheet(new Runnable() {
                                public void run() { snack(nm + " entrou na casa"); }
                            });
                        } else {
                            existing.name = nm;
                            existing.colorIdx = selColor[0];
                            save();
                            onDataChanged();
                            closeSheet(new Runnable() {
                                public void run() { snack("Perfil salvo"); }
                            });
                        }
                    }
                });
                sheet.addView(saveBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (existing != null && !existing.id.equals(activeProfileId)) {
                    addSpace(sheet, 8);
                    TextView activate = tvW("Usar como " + existing.name, 15, PRIMARY, 700);
                    activate.setGravity(Gravity.CENTER);
                    activate.setPadding(0, dp(12), 0, dp(4));
                    pressEffect(activate);
                    activate.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            closeSheet(new Runnable() {
                                public void run() { setActiveProfile(existing); }
                            });
                        }
                    });
                    sheet.addView(activate);
                }
                if (existing != null && profiles.size() > 1) {
                    addSpace(sheet, 4);
                    TextView del = tvW("Excluir perfil", 15, RED, 700);
                    del.setGravity(Gravity.CENTER);
                    del.setPadding(0, dp(12), 0, dp(4));
                    pressEffect(del);
                    del.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            closeSheet(new Runnable() {
                                public void run() {
                                    confirmSheet(R.drawable.ic_trash, "Excluir " + existing.name + "?",
                                            "O perfil sai da casa, mas os lançamentos de " + existing.name
                                                    + " continuam no extrato, com o nome dele(a), para o histórico da casa não quebrar.",
                                            "Excluir perfil", true, new Runnable() {
                                                public void run() {
                                                    File photoFile = avatarFile(existing);
                                                    if (photoFile != null && photoFile.exists()) photoFile.delete();
                                                    OpenFinance.clearProfile(prefs, existing.id);
                                                    profiles.remove(existing);
                                                    if (existing.id.equals(activeProfileId)) {
                                                        activeProfileId = profiles.get(0).id;
                                                    }
                                                    if (existing.id.equals(filterProfile)) filterProfile = "all";
                                                    save();
                                                    invalidateAssistantPage();
                                                    onDataChanged();
                                                    snack("Perfil excluído");
                                                }
                                            });
                                }
                            });
                        }
                    });
                    sheet.addView(del);
                }
            }
        });
    }

    void openGoalSheet() {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(iconBadge(R.drawable.ic_target, MINT_SOFT, PRIMARY, 56, 27));
                addSpace(sheet, 14);
                sheet.addView(tvW("Meta mensal de economia", 20, INK, 800));
                addSpace(sheet, 6);
                long goal = prefs.getLong("goal_cents", 0);
                TextView d = tvW(goal > 0
                        ? "Meta atual: " + money(goal) + ". Informe um novo valor ou 0 para remover."
                        : "Quanto você quer guardar por mês? O app acompanha seu progresso na tela inicial.",
                        14.5f, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 18);
                final EditText goalInput = input("Ex.: 500,00", true);
                goalInput.setTextSize(22);
                goalInput.setTypeface(fontExtra);
                goalInput.setFontFeatureSettings("tnum");
                attachMoneyMask(goalInput);
                sheet.addView(goalInput, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 18);
                Button save = bigButton("Salvar meta", 1);
                save.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Long cents = parseMoney(goalInput.getText().toString(), true);
                        if (cents == null) {
                            shake(goalInput);
                            return;
                        }
                        prefs.edit().putLong("goal_cents", cents).apply();
                        dirty.add(TabKind.HOME);
                        refreshProfile();
                        closeSheet(null);
                        if (cents > 0) reactAction(ReactionKind.META);
                        snack(cents > 0 ? "Meta salva" : "Meta removida");
                    }
                });
                sheet.addView(save, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 4);
                Button cancel = bigButton("Cancelar", 2);
                cancel.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { closeSheet(null); }
                });
                sheet.addView(cancel, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                goalInput.requestFocus();
            }
        });
    }

    // ---------- custos fixos ----------
    long fixedMonthlyTotal() {
        long s = 0;
        for (FixedCost fc : fixedCosts) s += fc.cents;
        return s;
    }

    boolean fixedPaidThisMonth(FixedCost fc) {
        return fc.paidTxByMonth.containsKey(monthKey(System.currentTimeMillis()));
    }

    List<FixedCost> pendingFixedThisMonth() {
        List<FixedCost> out = new ArrayList<FixedCost>();
        for (FixedCost fc : fixedCosts) if (!fixedPaidThisMonth(fc)) out.add(fc);
        Collections.sort(out, new Comparator<FixedCost>() {
            public int compare(FixedCost a, FixedCost b) { return a.day - b.day; }
        });
        return out;
    }

    long pendingFixedTotal() {
        long s = 0;
        for (FixedCost fc : pendingFixedThisMonth()) s += fc.cents;
        return s;
    }

    String fixedResponsible(FixedCost fc) {
        if ("casa".equals(fc.profileId)) return "Casa toda";
        Profile pr = profileById(fc.profileId);
        return pr != null ? pr.name : "Casa toda";
    }

    void payFixed(final FixedCost fc) {
        int key = monthKey(System.currentTimeMillis());
        if (fc.paidTxByMonth.containsKey(key)) return;
        Profile author = "casa".equals(fc.profileId) ? activeProfile() : profileById(fc.profileId);
        if (author == null) author = activeProfile();
        Tx t = addTx(false, fc.cents, fc.name, fc.cat, System.currentTimeMillis(),
                author, TxKind.FIXED,
                fc.id + ":" + MonthKeys.keyString(key));
        fc.paidTxByMonth.put(key, t.id);
        save();
        onDataChanged();
        reactAction(ReactionKind.GASTO);
        snack(fc.name + " pago", "Desfazer", new Runnable() {
            public void run() { unpayFixed(fc); }
        });
    }

    void unpayFixed(FixedCost fc) {
        int key = monthKey(System.currentTimeMillis());
        Long txId = fc.paidTxByMonth.remove(key);
        if (txId != null) {
            for (int i = txs.size() - 1; i >= 0; i--) {
                if (txs.get(i).id == txId.longValue()) txs.remove(i);
            }
        }
        save();
        onDataChanged();
        snack(fc.name + " voltou para pendente");
    }

    View fixedRow(final FixedCost fc, boolean compact) {
        boolean paid = fixedPaidThisMonth(fc);
        LinearLayout r = row();
        r.setLayoutParams(rowLp());
        r.setMinimumHeight(dp(70));
        r.setPadding(0, dp(13), 0, dp(13));
        r.addView(iconBadge(iconFor(fc.catKind), paid ? MINT_SOFT : TONAL, paid ? GREEN : PRIMARY, 44, 21));
        LinearLayout mid = col();
        mid.setPadding(dp(13), 0, dp(10), 0);
        mid.addView(oneLine(tvW(fc.name == null || fc.name.trim().isEmpty()
                ? "Custo fixo" : fc.name, 15.5f, INK, 600)));
        addSpace(mid, 3);
        mid.addView(oneLine(tvW((paid ? "pago" : "dia " + fc.day) + " • " + fixedResponsible(fc),
                12.5f, paid ? GREEN : MUTED, 500)));
        r.addView(mid, weightLp());
        // v16: coluna direita com LARGURA EXPLÍCITA e filhos MATCH_PARENT.
        // Na v15 ela era wrap-content e sumia na home do Fernando (valor e
        // Pagar invisíveis, lado direito vazio). Largura fixa generosa +
        // texto alinhado à direita: o valor aparece sem precisar clicar.
        LinearLayout right = col();
        right.setLayoutParams(lp(dp(124), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView val = fitMoney(num(tvW(money(fc.cents), 15.5f, INK, 700)), 15.5f);
        val.setGravity(Gravity.END);
        right.addView(val, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        addSpace(right, 4);
        TextView action = oneLine(tvW(paid ? "Desfazer" : "Pagar", 13.5f, paid ? MUTED : PRIMARY, 700));
        action.setGravity(Gravity.END);
        action.setPadding(dp(10), dp(6), 0, dp(6));
        action.setMinimumHeight(dp(36));
        pressEffect(action);
        action.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (fixedPaidThisMonth(fc)) unpayFixed(fc); else payFixed(fc);
                if (overlayOpen && fixedListHost != null) fillFixedList();
            }
        });
        right.addView(action, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(right);
        if (!compact) {
            pressEffect(r);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openFixedSheet(fc); }
            });
        }
        return r;
    }

    LinearLayout fixedListHost;

    void fillFixedList() {
        if (fixedListHost == null) return;
        fixedListHost.removeAllViews();
        long total = fixedMonthlyTotal();
        long pending = pendingFixedTotal();
        LinearLayout hero = col();
        hero.setBackground(gradientPrimary(24));
        hero.setPadding(dp(22), dp(20), dp(22), dp(20));
        hero.addView(eyebrow("Total fixo do mês", Color.rgb(170, 205, 195)));
        addSpace(hero, 6);
        hero.addView(fitMoney(num(tvW(money(total), 34, Color.WHITE, 800)), 34));
        addSpace(hero, 6);
        String nextTxt;
        List<FixedCost> pend = pendingFixedThisMonth();
        if (fixedCosts.isEmpty()) nextTxt = "Cadastre aluguel, água, luz e o que mais se repete todo mês.";
        else if (pend.isEmpty()) nextTxt = "Tudo pago neste mês.";
        else nextTxt = "Faltam " + money(pending) + " • próximo: " + pend.get(0).name
                + " (dia " + pend.get(0).day + ")";
        TextView nt = tvW(nextTxt, 13.5f, Color.rgb(190, 220, 210), 500);
        nt.setLineSpacing(dp(3), 1f);
        hero.addView(nt);
        fixedListHost.addView(hero);
        addSpace(fixedListHost, 26);
        if (fixedCosts.isEmpty()) {
            fixedListHost.addView(emptyState(R.drawable.ic_receipt, "Nenhum custo fixo ainda",
                    "Toque em Novo custo fixo e cadastre o que se repete: aluguel, água, luz, internet…"));
            return;
        }
        List<FixedCost> sorted = new ArrayList<FixedCost>(fixedCosts);
        Collections.sort(sorted, new Comparator<FixedCost>() {
            public int compare(FixedCost a, FixedCost b) { return a.day - b.day; }
        });
        LinearLayout list = flatGroup();
        boolean first = true;
        for (FixedCost fc : sorted) {
            if (!first) list.addView(divider());
            first = false;
            list.addView(fixedRow(fc, false));
        }
        fixedListHost.addView(list);
        addSpace(fixedListHost, 10);
        fixedListHost.addView(tvW("Toque num custo para editar ou excluir. No mês seguinte, todos voltam a ficar pendentes sozinhos.",
                12.5f, MUTED, 500));
    }

    void openFixedCosts() {
        LinearLayout c = col();
        c.addView(overlayHeader("Custos fixos", "O que se repete todo mês, sem surpresa."));
        fixedListHost = col();
        c.addView(fixedListHost);
        fillFixedList();
        Button add = bigButton("Novo custo fixo", 1);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openFixedSheet(null); }
        });
        LinearLayout panel = col();
        panel.addView(overlayScroll(c), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panel.addView(overlayBottomBar(add));
        openOverlay(panel);
    }

    void openFixedSheet(final FixedCost existing) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(tvW(existing == null ? "Novo custo fixo" : "Editar custo fixo", 20, INK, 800));
                addSpace(sheet, 16);
                final EditText name = input("Nome, ex.: Aluguel", false);
                if (existing != null) name.setText(existing.name);
                sheet.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 12);
                LinearLayout rowVals = row();
                final EditText value = input("Valor, ex.: 900,00", true);
                value.setTypeface(fontExtra);
                value.setFontFeatureSettings("tnum");
                attachMoneyMask(value);
                if (existing != null) value.setText(money(existing.cents).replace("R$", "").trim());
                rowVals.addView(value, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
                final EditText day = input("Dia", true);
                day.setInputType(InputType.TYPE_CLASS_NUMBER);
                if (existing != null) day.setText(String.valueOf(existing.day));
                LinearLayout.LayoutParams dayLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f);
                dayLp.setMargins(dp(10), 0, 0, 0);
                rowVals.addView(day, dayLp);
                sheet.addView(rowVals);
                addSpace(sheet, 6);
                sheet.addView(tvW("Valor mensal e dia de vencimento (1 a 28)", 12.5f, MUTED, 500));
                addSpace(sheet, 16);
                sheet.addView(eyebrow("Categoria", MUTED));
                addSpace(sheet, 10);
                final String[] selCat = {existing != null ? existing.cat : "Moradia"};
                HorizontalScrollView catScroll = new HorizontalScrollView(MainActivity.this);
                catScroll.setHorizontalScrollBarEnabled(false);
                catScroll.setClipToPadding(false);
                final LinearLayout catRow = row();
                final List<Button> catChips = new ArrayList<Button>();
                for (final String cat : CATEGORIES) {
                    final Button b = chip(cat, cat.equals(selCat[0]), iconFor(cat));
                    b.setTextSize(13);
                    b.setMinHeight(dp(40));
                    LinearLayout.LayoutParams bp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
                    bp.setMargins(0, 0, dp(8), 0);
                    b.setLayoutParams(bp);
                    catChips.add(b);
                    b.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            selCat[0] = cat;
                            for (int j = 0; j < CATEGORIES.length; j++) {
                                styleChip(catChips.get(j), CATEGORIES[j].equals(selCat[0]), iconFor(CATEGORIES[j]));
                            }
                        }
                    });
                    catRow.addView(b);
                }
                catScroll.addView(catRow);
                sheet.addView(catScroll);
                addSpace(sheet, 16);
                sheet.addView(eyebrow("Responsável", MUTED));
                addSpace(sheet, 10);
                final String[] selResp = {existing != null ? existing.profileId : "casa"};
                HorizontalScrollView respScroll = new HorizontalScrollView(MainActivity.this);
                respScroll.setHorizontalScrollBarEnabled(false);
                respScroll.setClipToPadding(false);
                final LinearLayout respRow = row();
                final List<Button> respChips = new ArrayList<Button>();
                final List<String> respIds = new ArrayList<String>();
                respIds.add("casa");
                for (Profile pr : profiles) respIds.add(pr.id);
                for (int i = 0; i < respIds.size(); i++) {
                    final String rid = respIds.get(i);
                    String label = "casa".equals(rid) ? "Casa toda" : profileById(rid).name;
                    final Button b = chip(label, rid.equals(selResp[0]), 0);
                    b.setTextSize(13);
                    b.setMinHeight(dp(40));
                    LinearLayout.LayoutParams bp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
                    bp.setMargins(0, 0, dp(8), 0);
                    b.setLayoutParams(bp);
                    respChips.add(b);
                    b.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            selResp[0] = rid;
                            for (int j = 0; j < respChips.size(); j++) {
                                styleChip(respChips.get(j), respIds.get(j).equals(selResp[0]), 0);
                            }
                        }
                    });
                    respRow.addView(b);
                }
                respScroll.addView(respRow);
                sheet.addView(respScroll);
                addSpace(sheet, 20);
                Button saveBtn = bigButton(existing == null ? "Salvar custo fixo" : "Salvar alterações", 1);
                saveBtn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String nm = name.getText().toString().trim();
                        Long cents = parseMoney(value.getText().toString(), false);
                        int d = 10;
                        try { d = Integer.parseInt(day.getText().toString().trim()); } catch (Exception ignored) { }
                        if (nm.isEmpty()) { shake(name); return; }
                        if (cents == null) { shake(value); return; }
                        if (d < 1 || d > 28) { shake(day); snack("Dia de vencimento entre 1 e 28"); return; }
                        if (existing == null) {
                            FixedCost fc = new FixedCost();
                            fc.id = "f" + System.currentTimeMillis();
                            fc.name = nm;
                            fc.cents = cents;
                            fc.setCat(selCat[0]);
                            fc.day = d;
                            fc.profileId = selResp[0];
                            fixedCosts.add(fc);
                        } else {
                            existing.name = nm;
                            existing.cents = cents;
                            existing.setCat(selCat[0]);
                            existing.day = d;
                            existing.profileId = selResp[0];
                        }
                        save();
                        onDataChanged();
                        closeSheet(new Runnable() {
                            public void run() {
                                if (overlayOpen) fillFixedList();
                                snack("Custo fixo salvo");
                            }
                        });
                    }
                });
                sheet.addView(saveBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (existing != null) {
                    addSpace(sheet, 6);
                    TextView del = tvW("Excluir custo fixo", 15, RED, 700);
                    del.setGravity(Gravity.CENTER);
                    del.setPadding(0, dp(12), 0, dp(4));
                    pressEffect(del);
                    del.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            closeSheet(new Runnable() {
                                public void run() {
                                    confirmSheet(R.drawable.ic_trash, "Excluir " + existing.name + "?",
                                            "O custo sai da lista. Os pagamentos já lançados continuam no extrato.",
                                            "Excluir", true, new Runnable() {
                                                public void run() {
                                                    fixedCosts.remove(existing);
                                                    save();
                                                    onDataChanged();
                                                    if (overlayOpen) fillFixedList();
                                                    snack("Custo fixo excluído");
                                                }
                                            });
                                }
                            });
                        }
                    });
                    sheet.addView(del);
                }
            }
        });
    }

    // ---------- caixinhas de objetivo ----------
    long boxSaved(Box b) {
        long s = 0;
        for (Tx t : txs) {
            if (t.kind == TxKind.BOX && b.id.equals(t.refId)) {
                s += t.income ? -t.cents : t.cents;
            }
        }
        return s;
    }

    int boxIconRes(BoxIcon key) {
        switch (key) {
            case PLANE: return R.drawable.ic_arrow_up;
            case HOUSE: return R.drawable.ic_house;
            case CART: return R.drawable.ic_cart;
            case PLAY: return R.drawable.ic_play;
            case WALLET: return R.drawable.ic_wallet;
            case SPARK: return R.drawable.ic_spark;
            default: return R.drawable.ic_target;
        }
    }

    View boxRow(final Box b) {
        long saved = boxSaved(b);
        int pct = b.target > 0 ? (int) Math.max(0, Math.min(100, saved * 100 / b.target)) : 0;
        LinearLayout block = col();
        block.setLayoutParams(rowLp());
        block.setPadding(0, dp(13), 0, dp(13));
        LinearLayout r = row();
        r.setLayoutParams(rowLp());
        int color = PROFILE_COLORS[b.colorIdx % PROFILE_COLORS.length];
        r.addView(iconBadge(boxIconRes(b.icon), MINT_SOFT, color, 44, 21));
        LinearLayout mid = col();
        mid.setPadding(dp(13), 0, dp(10), 0);
        mid.addView(oneLine(tvW(b.name, 15.5f, INK, 600)));
        addSpace(mid, 3);
        mid.addView(fitMoney(num(tvW(moneyCompact(saved) + " de " + moneyCompact(b.target) + " • " + pct + "%", 12.5f, MUTED, 500)), 12.5f));
        r.addView(mid, weightLp());
        r.addView(icon(R.drawable.ic_chevron_right, 20, MUTED));
        block.addView(r);
        addSpace(block, 10);
        LinearLayout barBg = row();
        barBg.setBackground(rounded(MINT_SOFT, 999));
        View fill = new View(this);
        fill.setBackground(rounded(color, 999));
        float f = barFrac(pct / 100f);
        barBg.addView(fill, new LinearLayout.LayoutParams(0, dp(7), f));
        barBg.addView(new View(this), new LinearLayout.LayoutParams(0, dp(7), 1f - f));
        block.addView(barBg);
        pressEffect(block);
        block.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openBoxSheet(b); }
        });
        return block;
    }

    LinearLayout boxListHost;

    void fillBoxList() {
        if (boxListHost == null) return;
        boxListHost.removeAllViews();
        long totalSaved = 0;
        for (Box b : boxes) totalSaved += boxSaved(b);
        LinearLayout hero = col();
        hero.setBackground(gradientPrimary(24));
        hero.setPadding(dp(22), dp(20), dp(22), dp(20));
        hero.addView(eyebrow("Guardado nas caixinhas", Color.rgb(170, 205, 195)));
        addSpace(hero, 6);
        hero.addView(fitMoney(num(tvW(money(totalSaved), 34, Color.WHITE, 800)), 34));
        addSpace(hero, 6);
        TextView nt = tvW(boxes.isEmpty()
                ? "Guarde de pouquinho para uma viagem, um presente, o que for."
                : "Esse dinheiro saiu do saldo principal e está separado por objetivo.",
                13.5f, Color.rgb(190, 220, 210), 500);
        nt.setLineSpacing(dp(3), 1f);
        hero.addView(nt);
        boxListHost.addView(hero);
        addSpace(boxListHost, 26);
        if (boxes.isEmpty()) {
            boxListHost.addView(emptyState(R.drawable.ic_target, "Nenhuma caixinha ainda",
                    "Toque em Nova caixinha, dê um nome e um valor alvo. Depois é guardar de pouquinho."));
            return;
        }
        LinearLayout list = flatGroup();
        boolean first = true;
        for (Box b : boxes) {
            if (!first) list.addView(divider());
            first = false;
            list.addView(boxRow(b));
        }
        boxListHost.addView(list);
    }

    void openBoxes() {
        LinearLayout c = col();
        c.addView(overlayHeader("Caixinhas", "Objetivos guardados de pouquinho."));
        boxListHost = col();
        c.addView(boxListHost);
        fillBoxList();
        Button add = bigButton("Nova caixinha", 1);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openBoxCreateSheet(null); }
        });
        LinearLayout panel = col();
        panel.addView(overlayScroll(c), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panel.addView(overlayBottomBar(add));
        openOverlay(panel);
    }

    void openBoxSheet(final Box b) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                long saved = boxSaved(b);
                int pct = b.target > 0 ? (int) Math.max(0, Math.min(100, saved * 100 / b.target)) : 0;
                int color = PROFILE_COLORS[b.colorIdx % PROFILE_COLORS.length];
                sheet.addView(iconBadge(boxIconRes(b.icon), MINT_SOFT, color, 56, 27));
                addSpace(sheet, 14);
                sheet.addView(tvW(b.name, 21, INK, 800));
                addSpace(sheet, 6);
                StringBuilder info = new StringBuilder();
                info.append(money(saved)).append(" de ").append(money(b.target))
                        .append(" (").append(pct).append("%)");
                if (saved >= b.target) info.append("\nObjetivo batido. Parabéns!");
                else {
                    info.append("\nFaltam ").append(money(b.target - saved)).append(".");
                    if (b.deadlineTs > System.currentTimeMillis()) {
                        long months = Math.max(1, Math.round((b.deadlineTs - System.currentTimeMillis()) / (30.0 * 24 * 3600 * 1000)));
                        info.append(" Guardando ").append(money((b.target - saved) / months))
                                .append(" por mês, você chega lá em ").append(months)
                                .append(months == 1 ? " mês." : " meses.");
                    }
                }
                TextView d = tvW(info.toString(), 14.5f, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 14);
                LinearLayout barBg = row();
                barBg.setBackground(rounded(MINT_SOFT, 999));
                View fill = new View(MainActivity.this);
                fill.setBackground(rounded(color, 999));
                float f = barFrac(pct / 100f);
                barBg.addView(fill, new LinearLayout.LayoutParams(0, dp(9), f));
                barBg.addView(new View(MainActivity.this),
                        new LinearLayout.LayoutParams(0, dp(9), 1f - f));
                sheet.addView(barBg);
                addSpace(sheet, 20);
                Button deposit = bigButton("Guardar dinheiro", 1);
                deposit.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() { openBoxMoveSheet(b, true); }
                        });
                    }
                });
                sheet.addView(deposit, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 10);
                LinearLayout actions = row();
                TextView withdraw = tvW("Retirar", 15, PRIMARY, 700);
                withdraw.setGravity(Gravity.CENTER);
                withdraw.setPadding(0, dp(10), 0, dp(10));
                pressEffect(withdraw);
                withdraw.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() { openBoxMoveSheet(b, false); }
                        });
                    }
                });
                actions.addView(withdraw, weightLp());
                TextView edit = tvW("Editar", 15, PRIMARY, 700);
                edit.setGravity(Gravity.CENTER);
                edit.setPadding(0, dp(10), 0, dp(10));
                pressEffect(edit);
                edit.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() { openBoxCreateSheet(b); }
                        });
                    }
                });
                actions.addView(edit, weightLp());
                TextView del = tvW("Excluir", 15, RED, 700);
                del.setGravity(Gravity.CENTER);
                del.setPadding(0, dp(10), 0, dp(10));
                pressEffect(del);
                del.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        closeSheet(new Runnable() {
                            public void run() {
                                long sv = boxSaved(b);
                                confirmSheet(R.drawable.ic_trash, "Excluir " + b.name + "?",
                                        sv > 0
                                                ? "Os " + money(sv) + " guardados voltam para o saldo principal."
                                                : "A caixinha sai da lista.",
                                        "Excluir", true, new Runnable() {
                                            public void run() {
                                                long sv2 = boxSaved(b);
                                                if (sv2 > 0) {
                                                    addTx(true, sv2, "Retirada da caixinha " + b.name,
                                                            "Caixinha", System.currentTimeMillis(),
                                                            activeProfile(), TxKind.BOX, b.id);
                                                }
                                                boxes.remove(b);
                                                save();
                                                onDataChanged();
                                                if (overlayOpen) fillBoxList();
                                                snack("Caixinha excluída");
                                            }
                                        });
                            }
                        });
                    }
                });
                actions.addView(del, weightLp());
                sheet.addView(actions);
            }
        });
    }

    void openBoxMoveSheet(final Box b, final boolean deposit) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                long saved = boxSaved(b);
                sheet.addView(tvW(deposit ? "Guardar em " + b.name : "Retirar de " + b.name, 20, INK, 800));
                addSpace(sheet, 6);
                TextView d = tvW(deposit
                        ? "Sai do saldo principal (" + money(balance()) + ") e fica separado na caixinha. Não conta como gasto nas estatísticas."
                        : "Volta para o saldo principal. Guardado agora: " + money(saved) + ".",
                        14, MUTED, 500);
                d.setLineSpacing(dp(3), 1f);
                sheet.addView(d);
                addSpace(sheet, 16);
                final EditText value = input("Ex.: 50,00", true);
                value.setTextSize(26);
                value.setTypeface(fontExtra);
                value.setFontFeatureSettings("tnum");
                attachMoneyMask(value);
                sheet.addView(value, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 18);
                Button confirm = bigButton(deposit ? "Guardar" : "Retirar", 1);
                confirm.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Long cents = parseMoney(value.getText().toString(), false);
                        if (cents == null) { shake(value); return; }
                        if (deposit && cents > balance()) {
                            shake(value);
                            snack("Saldo principal é " + money(balance()));
                            return;
                        }
                        if (!deposit && cents > boxSaved(b)) {
                            shake(value);
                            snack("Só há " + money(boxSaved(b)) + " guardado");
                            return;
                        }
                        boolean wasBelow = boxSaved(b) < b.target;
                        addTx(!deposit, cents,
                                (deposit ? "Guardado na caixinha " : "Retirada da caixinha ") + b.name,
                                "Caixinha", System.currentTimeMillis(), activeProfile(), TxKind.BOX, b.id);
                        onDataChanged();
                        final boolean reached = deposit && wasBelow && boxSaved(b) >= b.target;
                        closeSheet(new Runnable() {
                            public void run() {
                                if (overlayOpen) fillBoxList();
                                if (reached) celebrateBox(b);
                                else {
                                    reactAction(deposit ? ReactionKind.CAIXINHA
                                            : ReactionKind.RETIRADA);
                                    snack(deposit ? "Guardado na caixinha" : "Valor retirado");
                                }
                            }
                        });
                    }
                });
                sheet.addView(confirm, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 4);
                Button cancel = bigButton("Cancelar", 2);
                cancel.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { closeSheet(null); }
                });
                sheet.addView(cancel, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                value.requestFocus();
            }
        });
    }

    void celebrateBox(final Box b) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                LinearLayout center = col();
                center.setGravity(Gravity.CENTER);
                MascotView badge = mascot(120, MascotView.CELEBRATE);
                LinearLayout.LayoutParams bp = lp(dp(120), dp(120));
                bp.gravity = Gravity.CENTER_HORIZONTAL;
                badge.setLayoutParams(bp);
                center.addView(badge);
                badge.setScaleX(0.5f);
                badge.setScaleY(0.5f);
                badge.animate().scaleX(1f).scaleY(1f).setDuration(480)
                        .setInterpolator(new OvershootInterpolator(2.2f)).start();
                addSpace(center, 16);
                TextView t = tvW("Objetivo batido", 22, INK, 800);
                t.setGravity(Gravity.CENTER);
                center.addView(t);
                addSpace(center, 6);
                TextView d = tvW(b.name + " chegou a " + money(boxSaved(b)) + ". Guardado de pouquinho, do seu jeito.",
                        14.5f, MUTED, 500);
                d.setGravity(Gravity.CENTER);
                d.setLineSpacing(dp(3), 1f);
                center.addView(d);
                sheet.addView(center);
                addSpace(sheet, 20);
                Button ok = bigButton("Boa!", 1);
                ok.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { closeSheet(null); }
                });
                sheet.addView(ok, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        });
    }

    void openBoxCreateSheet(final Box existing) {
        openSheet(new SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheet.addView(tvW(existing == null ? "Nova caixinha" : "Editar caixinha", 20, INK, 800));
                addSpace(sheet, 16);
                final EditText name = input("Nome, ex.: Viagem", false);
                if (existing != null) name.setText(existing.name);
                sheet.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addSpace(sheet, 12);
                LinearLayout rowVals = row();
                final EditText target = input("Valor alvo, ex.: 2.000,00", true);
                target.setTypeface(fontExtra);
                target.setFontFeatureSettings("tnum");
                attachMoneyMask(target);
                if (existing != null) target.setText(money(existing.target).replace("R$", "").trim());
                rowVals.addView(target, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
                final EditText months = input("Meses", true);
                months.setInputType(InputType.TYPE_CLASS_NUMBER);
                if (existing != null && existing.deadlineTs > System.currentTimeMillis()) {
                    long m = Math.max(1, Math.round((existing.deadlineTs - System.currentTimeMillis()) / (30.0 * 24 * 3600 * 1000)));
                    months.setText(String.valueOf(m));
                }
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f);
                mLp.setMargins(dp(10), 0, 0, 0);
                rowVals.addView(months, mLp);
                sheet.addView(rowVals);
                addSpace(sheet, 6);
                sheet.addView(tvW("Valor alvo e prazo opcional em meses (deixe vazio se não tiver)", 12.5f, MUTED, 500));
                addSpace(sheet, 16);
                sheet.addView(eyebrow("Cor", MUTED));
                addSpace(sheet, 10);
                final int[] selColor = {existing != null ? existing.colorIdx : 1};
                final LinearLayout colorRow = row();
                final List<View> colorDots = new ArrayList<View>();
                for (int i = 0; i < PROFILE_COLORS.length; i++) {
                    final int idx = i;
                    final FrameLayout dot = new FrameLayout(MainActivity.this);
                    final View inner = new View(MainActivity.this);
                    inner.setBackground(rounded(PROFILE_COLORS[i], 999));
                    FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(34), dp(34));
                    ip.gravity = Gravity.CENTER;
                    dot.addView(inner, ip);
                    dot.setLayoutParams(lp(dp(44), dp(44)));
                    dot.setContentDescription(PROFILE_COLOR_NAMES[i]);
                    if (idx == selColor[0]) dot.setBackground(rounded(MINT_SOFT, 999));
                    pressEffect(dot);
                    dot.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            selColor[0] = idx;
                            for (int j = 0; j < colorDots.size(); j++) {
                                colorDots.get(j).setBackground(j == idx ? rounded(MINT_SOFT, 999) : null);
                            }
                        }
                    });
                    colorDots.add(dot);
                    colorRow.addView(dot);
                }
                sheet.addView(colorRow);
                addSpace(sheet, 16);
                sheet.addView(eyebrow("Ícone", MUTED));
                addSpace(sheet, 10);
                final Object[][] iconOpts = {
                        {BoxIcon.TARGET, "Objetivo"}, {BoxIcon.PLANE, "Viagem"},
                        {BoxIcon.HOUSE, "Casa"}, {BoxIcon.CART, "Compra"},
                        {BoxIcon.PLAY, "Lazer"}, {BoxIcon.WALLET, "Reserva"},
                        {BoxIcon.SPARK, "Sonho"}
                };
                final BoxIcon[] selIcon = {existing != null
                        ? existing.icon : BoxIcon.TARGET};
                HorizontalScrollView iconScroll = new HorizontalScrollView(MainActivity.this);
                iconScroll.setHorizontalScrollBarEnabled(false);
                iconScroll.setClipToPadding(false);
                final LinearLayout iconRow = row();
                final List<Button> iconChips = new ArrayList<Button>();
                for (final Object[] opt : iconOpts) {
                    final Button b = chip((String) opt[1], opt[0] == selIcon[0],
                            boxIconRes((BoxIcon) opt[0]));
                    b.setTextSize(13);
                    b.setMinHeight(dp(40));
                    LinearLayout.LayoutParams bp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
                    bp.setMargins(0, 0, dp(8), 0);
                    b.setLayoutParams(bp);
                    iconChips.add(b);
                    b.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            selIcon[0] = (BoxIcon) opt[0];
                            for (int j = 0; j < iconOpts.length; j++) {
                                styleChip(iconChips.get(j),
                                        iconOpts[j][0] == selIcon[0],
                                        boxIconRes((BoxIcon) iconOpts[j][0]));
                            }
                        }
                    });
                    iconRow.addView(b);
                }
                iconScroll.addView(iconRow);
                sheet.addView(iconScroll);
                addSpace(sheet, 20);
                Button saveBtn = bigButton(existing == null ? "Criar caixinha" : "Salvar alterações", 1);
                saveBtn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String nm = name.getText().toString().trim();
                        Long tgt = parseMoney(target.getText().toString(), false);
                        if (nm.isEmpty()) { shake(name); return; }
                        if (tgt == null) { shake(target); return; }
                        long deadline = 0;
                        String ms = months.getText().toString().trim();
                        if (!ms.isEmpty()) {
                            try {
                                int m = Integer.parseInt(ms);
                                if (m > 0) deadline = System.currentTimeMillis() + m * 30L * 24 * 3600 * 1000;
                            } catch (Exception ignored) { }
                        }
                        if (existing == null) {
                            Box b = new Box();
                            b.id = "b" + System.currentTimeMillis();
                            b.name = nm;
                            b.target = tgt;
                            b.colorIdx = selColor[0];
                            b.icon = selIcon[0]; b.iconRaw = "";
                            b.deadlineTs = deadline;
                            boxes.add(b);
                        } else {
                            existing.name = nm;
                            existing.target = tgt;
                            existing.colorIdx = selColor[0];
                            existing.icon = selIcon[0]; existing.iconRaw = "";
                            existing.deadlineTs = deadline;
                        }
                        save();
                        onDataChanged();
                        closeSheet(new Runnable() {
                            public void run() {
                                if (overlayOpen) fillBoxList();
                                snack("Caixinha salva");
                            }
                        });
                    }
                });
                sheet.addView(saveBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        });
    }

    void loadExamples() {
        long now = System.currentTimeMillis();
        long h = 3600L * 1000L;
        addTx(true, 90000, "Freela de site (exemplo)", "Salário/Freela", now - 30 * h);
        addTx(false, 18745, "Mercado da semana (exemplo)", "Mercado", now - 26 * h);
        addTx(false, 4200, "Ônibus e Uber (exemplo)", "Transporte", now - 20 * h);
        addTx(false, 12990, "Internet e celular (exemplo)", "Contas", now - 8 * h);
        addTx(false, 6500, "Lanche com amigos (exemplo)", "Lazer", now - 3 * h);
        addTx(true, 25000, "Serviço extra (exemplo)", "Salário/Freela", now - h);
    }
}
