package br.com.fernandothedev.exemplo;

import static br.com.fernandothedev.exemplo.MainActivity.ACCENT;
import static br.com.fernandothedev.exemplo.MainActivity.BG;
import static br.com.fernandothedev.exemplo.MainActivity.CARD;
import static br.com.fernandothedev.exemplo.MainActivity.GREEN;
import static br.com.fernandothedev.exemplo.MainActivity.HAIRLINE;
import static br.com.fernandothedev.exemplo.MainActivity.INK;
import static br.com.fernandothedev.exemplo.MainActivity.MINT_SOFT;
import static br.com.fernandothedev.exemplo.MainActivity.MUTED;
import static br.com.fernandothedev.exemplo.MainActivity.ON_ACCENT;
import static br.com.fernandothedev.exemplo.MainActivity.PRIMARY;
import static br.com.fernandothedev.exemplo.MainActivity.RED;
import static br.com.fernandothedev.exemplo.MainActivity.RED_SOFT;
import static br.com.fernandothedev.exemplo.MainActivity.TONAL;

import android.annotation.TargetApi;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Meu Bolso v14 — recursos financeiros offline (contas, cartões, orçamentos,
 * categorias personalizadas, busca, projeção, exportação/backup e PIN).
 *
 * Vive ao lado da MainActivity (mesmo pacote) e usa os helpers dela para
 * manter a linguagem visual plana da marca: superfícies tonais, sem borda,
 * sem sombra, sem emoji, sem AlertDialog/Toast/Switch/Spinner.
 *
 * Persistência própria nas SharedPreferences "meu_bolso", chaves novas:
 * accounts, cards, installments, budgets, custom_categories, active_account,
 * pin_hash, pin_salt. Não mexe nas chaves antigas (txs, profiles etc.).
 *
 * Depende de dois campos novos em Tx (integração do pai):
 *   String accountId = "principal";  // conta do lançamento
 *   String tags = "";                // etiquetas livres, separadas por vírgula
 * Lançamentos antigos sem accountId (null/vazio) contam na conta Principal.
 *
 * Saldo de conta = soma dos lançamentos daquela conta. O saldo inicial de
 * uma conta nova vira um lançamento de ajuste (categoria "Ajuste") nela,
 * então a soma das contas sempre bate com o saldo total do app.
 */
public class BolsoFeatures {

    // ---------- modelos ----------

    public static class Account {
        public String id;
        public String name;
        public AccountType type = AccountType.CASH; // enum; string só no JSON
        public String typeRaw = ""; // chave original se UNKNOWN
        public long initialCents;
    }

    public static class CreditCard {
        public String id;
        public String name;
        public long limitCents;
        public int closingDay; // dia do fechamento (1-31)
        public int dueDay;     // dia do vencimento (1-31)
    }

    public static class Installment {
        public String id;
        public String cardId;
        public String desc;
        public String cat;
        public CategoryKind catKind = CategoryKind.CUSTOM;
        public void setCat(String c) { cat = c; catKind = CategoryKind.fromKey(c); }
        public long cents;
        public long dueTs;     // vencimento desta parcela
        public boolean paid;
        public String profileId;
    }

    /** Callback de seleção única (chips). */
    public interface OnPick { void onPick(String id); }

    static final String PRINCIPAL_ID = "principal";
    static final int AMBER = Color.rgb(214, 144, 32);
    static final Locale PT = new Locale("pt", "BR");

    final MainActivity a;
    public final List<Account> accounts = new ArrayList<Account>();
    public final List<CreditCard> cards = new ArrayList<CreditCard>();
    public final List<Installment> installments = new ArrayList<Installment>();
    public final Map<String, Long> budgets = new LinkedHashMap<String, Long>();
    public final List<String> customCategories = new ArrayList<String>();
    // Aprendizado de categorização por perfil (destinatário -> categoria),
    // só no aparelho, sem segredo: entra no backup.
    public final List<Categorizer.Association> catLearning =
            new ArrayList<Categorizer.Association>();
    String activeAccountId = PRINCIPAL_ID;
    // Integração com o Meu Caixa: ligação inicial única e depois
    // lançamento automático, sem confirmação a cada envio.
    boolean caixaLinked = false;
    boolean caixaAuto = true;
    boolean caixaDetailed = true;
    boolean caixaSeparateStore = true;
    String caixaProfileId = "";
    String caixaAccountId = "";
    // Conciliação Caixa x banco: pares confirmados/rejeitados pela
    // pessoa, um por linha (caixaRefId|bankRefId|...). Rejeitado
    // nunca é re-sugerido; confirmado vincula sem os sinais.
    String reconConfirmed = "";
    String reconRejected = "";
    boolean loaded = false;
    int idSeq = 0;

    // corpos das telas abertas, para atualizar no lugar sem reabrir o overlay
    LinearLayout accountsBody, cardsBody, cardDetailBody, budgetsBody,
            categoriesBody, dataBody;
    String cardDetailId = null;

    public BolsoFeatures(MainActivity activity) {
        this.a = activity;
    }

    SharedPreferences prefs() {
        if (a.prefs != null) return a.prefs;
        return a.getSharedPreferences("meu_bolso", MainActivity.MODE_PRIVATE);
    }

    String newId(String prefix) {
        return prefix + System.currentTimeMillis() + "_" + (++idSeq);
    }

    // ---------- persistência ----------

    public void load() {
        SharedPreferences p = prefs();
        accounts.clear();
        try {
            JSONArray arr = new JSONArray(p.getString("accounts", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Account ac = new Account();
                ac.id = o.optString("id", "");
                ac.name = PluggyImport.cleanAccountName(o.optString("name", "Conta"));
                {
                    String rawType = o.optString("type", "dinheiro");
                    ac.type = AccountType.fromKey(rawType);
                    ac.typeRaw = ac.type == AccountType.UNKNOWN ? rawType : "";
                }
                ac.initialCents = o.optLong("initial", 0);
                if (!ac.id.isEmpty()) accounts.add(ac);
            }
        } catch (Exception ignored) {
        }
        // migração: quem já usava o app ganha a conta Principal (dinheiro),
        // e os lançamentos antigos sem accountId contam nela.
        boolean createdPrincipal = false;
        if (accountById(PRINCIPAL_ID) == null) {
            Account principal = new Account();
            principal.id = PRINCIPAL_ID;
            principal.name = "Principal";
            principal.type = AccountType.CASH;
            principal.initialCents = 0;
            accounts.add(0, principal);
            createdPrincipal = true;
        }
        activeAccountId = p.getString("active_account", PRINCIPAL_ID);
        if (accountById(activeAccountId) == null) activeAccountId = PRINCIPAL_ID;

        cards.clear();
        try {
            JSONArray arr = new JSONArray(p.getString("cards", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                CreditCard c = new CreditCard();
                c.id = o.optString("id", "");
                c.name = o.optString("name", "Cartão");
                c.limitCents = o.optLong("limit", 0);
                c.closingDay = clampDay(o.optInt("closing", 1));
                c.dueDay = clampDay(o.optInt("due", 10));
                if (!c.id.isEmpty()) cards.add(c);
            }
        } catch (Exception ignored) {
        }

        installments.clear();
        try {
            JSONArray arr = new JSONArray(p.getString("installments", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Installment in = new Installment();
                in.id = o.optString("id", "");
                in.cardId = o.optString("card", "");
                in.desc = o.optString("desc", "");
                in.setCat(o.optString("cat", "Outros"));
                in.cents = o.optLong("cents", 0);
                in.dueTs = o.optLong("due", 0);
                in.paid = o.optBoolean("paid", false);
                in.profileId = o.optString("prof", "");
                if (!in.id.isEmpty()) installments.add(in);
            }
        } catch (Exception ignored) {
        }
        sortInstallments();

        budgets.clear();
        try {
            JSONObject o = new JSONObject(p.getString("budgets", "{}"));
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                long v = o.optLong(k, 0);
                if (v > 0) budgets.put(k, v);
            }
        } catch (Exception ignored) {
        }

        customCategories.clear();
        try {
            JSONArray arr = new JSONArray(p.getString("custom_categories", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty() && !customCategories.contains(s)) customCategories.add(s);
            }
        } catch (Exception ignored) {
        }

        catLearning.clear();
        catLearning.addAll(Categorizer.decode(p.getString("cat_learning", "[]")));

        caixaLinked = p.getBoolean("caixa_linked", false);
        caixaAuto = p.getBoolean("caixa_auto", true);
        caixaDetailed = p.getBoolean("caixa_detailed", true);
        caixaSeparateStore = p.getBoolean("caixa_separate_store", true);
        caixaProfileId = p.getString("caixa_profile_id", "");
        caixaAccountId = p.getString("caixa_account_id", "");
        reconConfirmed = p.getString("recon_confirmed", "");
        reconRejected = p.getString("recon_rejected", "");

        loaded = true;
        if (createdPrincipal) save();
    }

    /** Grava só as chaves desta classe. Seguro chamar junto do save() da MainActivity. */
    public void save() {
        if (!loaded) return;
        try {
            JSONArray accArr = new JSONArray();
            for (Account ac : accounts) {
                JSONObject o = new JSONObject();
                o.put("id", ac.id);
                o.put("name", ac.name);
                o.put("type", ac.type == AccountType.UNKNOWN ? ac.typeRaw : ac.type.key);
                o.put("initial", ac.initialCents);
                accArr.put(o);
            }
            JSONArray cardArr = new JSONArray();
            for (CreditCard c : cards) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("name", c.name);
                o.put("limit", c.limitCents);
                o.put("closing", c.closingDay);
                o.put("due", c.dueDay);
                cardArr.put(o);
            }
            JSONArray instArr = new JSONArray();
            for (Installment in : installments) {
                JSONObject o = new JSONObject();
                o.put("id", in.id);
                o.put("card", in.cardId);
                o.put("desc", in.desc);
                o.put("cat", in.cat);
                o.put("cents", in.cents);
                o.put("due", in.dueTs);
                o.put("paid", in.paid);
                o.put("prof", in.profileId);
                instArr.put(o);
            }
            JSONObject budObj = new JSONObject();
            for (Map.Entry<String, Long> e : budgets.entrySet()) {
                budObj.put(e.getKey(), e.getValue().longValue());
            }
            JSONArray catArr = new JSONArray();
            for (String s : customCategories) catArr.put(s);
            prefs().edit()
                    .putString("accounts", accArr.toString())
                    .putString("cards", cardArr.toString())
                    .putString("installments", instArr.toString())
                    .putString("budgets", budObj.toString())
                    .putString("custom_categories", catArr.toString())
                    .putString("cat_learning", Categorizer.encode(catLearning))
                    .putString("active_account", activeAccountId)
                    .putBoolean("caixa_linked", caixaLinked)
                    .putBoolean("caixa_auto", caixaAuto)
                    .putBoolean("caixa_detailed", caixaDetailed)
                    .putBoolean("caixa_separate_store", caixaSeparateStore)
                    .putString("caixa_profile_id", caixaProfileId)
                    .putString("caixa_account_id", caixaAccountId)
                    .putString("recon_confirmed", reconConfirmed)
                    .putString("recon_rejected", reconRejected)
                    .apply();
        } catch (Exception ignored) {
        }
    }

    /**
     * Apaga os dados desta classe (contas voltam só à Principal, cartões,
     * parcelas, orçamentos e categorias somem). O PIN é mantido, por ser
     * configuração de segurança. Para o "Apagar todos os dados" do perfil.
     */
    public void wipeAll() {
        cards.clear();
        installments.clear();
        budgets.clear();
        customCategories.clear();
        catLearning.clear();
        accounts.clear();
        Account principal = new Account();
        principal.id = PRINCIPAL_ID;
        principal.name = "Principal";
        principal.type = AccountType.CASH;
        principal.initialCents = 0;
        accounts.add(principal);
        activeAccountId = PRINCIPAL_ID;
        caixaLinked = false;
        caixaAuto = true;
        caixaDetailed = true;
        caixaSeparateStore = true;
        caixaProfileId = "";
        caixaAccountId = "";
        reconConfirmed = "";
        reconRejected = "";
        prefs().edit().remove("caixa_pending_import").apply();
        OpenFinance.clearAll(prefs());
        save();
    }

    void sortInstallments() {
        Collections.sort(installments, new Comparator<Installment>() {
            public int compare(Installment x, Installment y) {
                if (x.dueTs != y.dueTs) return x.dueTs < y.dueTs ? -1 : 1;
                return x.id.compareTo(y.id);
            }
        });
    }

    static int clampDay(int d) {
        return Math.max(1, Math.min(31, d));
    }

    // ---------- contas: consultas ----------

    public Account accountById(String id) {
        if (id == null) return null;
        for (Account ac : accounts) if (id.equals(ac.id)) return ac;
        return null;
    }

    public String activeAccountId() {
        return accountById(activeAccountId) != null ? activeAccountId : PRINCIPAL_ID;
    }

    public void setActiveAccount(String id) {
        if (accountById(id) == null) return;
        activeAccountId = id;
        save();
    }

    public String accountName(String id) {
        Account ac = accountById(id == null || id.isEmpty() ? PRINCIPAL_ID : id);
        return ac != null ? ac.name : "Principal";
    }

    /** Conta de um lançamento; antigos sem accountId contam na Principal. */
    String txAccount(Tx t) {
        return t.accountId == null || t.accountId.isEmpty() ? PRINCIPAL_ID : t.accountId;
    }

    public long accountBalance(String id) {
        long s = 0;
        for (Tx t : a.txs) {
            // sombra conciliada do Caixa não soma no saldo: o
            // dinheiro já está no crédito do banco
            if (TagKind.has(t.tagMask, TagKind.CONCILIADO_BANCO)) continue;
            if (txAccount(t).equals(id)) s += t.income ? t.cents : -t.cents;
        }
        return s;
    }

    static String accountTypeLabel(AccountType type) {
        switch (type) {
            case BANK: return "Conta bancária";
            case SAVINGS: return "Poupança";
            case CARD: return "Cartão de crédito";
            default: return "Dinheiro";
        }
    }

    static int accountTypeIcon(AccountType type) {
        switch (type) {
            case BANK: return R.drawable.ic_layers;
            case SAVINGS: return R.drawable.ic_target;
            case CARD: return R.drawable.ic_receipt;
            default: return R.drawable.ic_wallet;
        }
    }

    // ---------- categorias ----------

    /** Categorias base + personalizadas (subcategorias vêm como "Categoria/Sub"). */
    public List<String> allCategories() {
        List<String> out = new ArrayList<String>();
        for (String c : MainActivity.CATEGORIES) out.add(c);
        for (String c : customCategories) if (!out.contains(c)) out.add(c);
        return out;
    }

    /** Categorias que fazem sentido para gasto/orçamento (sem a de entrada). */
    List<String> expenseCategories() {
        List<String> out = new ArrayList<String>();
        for (String c : allCategories()) {
            if (CategoryKind.fromKey(c) != CategoryKind.SALARIO_FREELA) out.add(c);
        }
        return out;
    }

    /** Ícone da categoria; subcategoria herda o ícone da categoria pai. */
    public int categoryIcon(String cat) {
        if (cat == null) return R.drawable.ic_grid;
        int full = a.iconFor(CategoryKind.fromKey(cat));
        if (full != R.drawable.ic_grid) return full;
        int slash = cat.indexOf('/');
        String base = slash > 0 ? cat.substring(0, slash) : cat;
        return a.iconFor(CategoryKind.fromKey(base));
    }

    /** Associações aprendidas de um perfil (o import só usa as dele). */
    public List<Categorizer.Association> catLearningOf(String profileId) {
        List<Categorizer.Association> out = new ArrayList<Categorizer.Association>();
        for (Categorizer.Association a : catLearning) {
            if ((profileId == null ? "" : profileId).equals(a.profileId)) out.add(a);
        }
        return out;
    }

    public int categoryColor(String cat) {
        if (cat == null) return a.catColor(CategoryKind.OUTROS);
        CategoryKind kind = CategoryKind.fromKey(cat);
        if (kind != CategoryKind.CUSTOM) return a.catColor(kind);
        int slash = cat.indexOf('/');
        String base = slash > 0 ? cat.substring(0, slash) : cat;
        return a.catColor(CategoryKind.fromKey(base));
    }

    static boolean catMatches(String txCat, String budgetCat) {
        if (txCat == null || budgetCat == null) return false;
        return txCat.equals(budgetCat) || txCat.startsWith(budgetCat + "/");
    }

    // ---------- orçamentos: consultas ----------

    /** Gasto do mês corrente numa categoria (subcategorias contam no pai). */
    public long budgetSpent(String cat) {
        long s = 0;
        for (Tx t : a.txs) {
            if (!t.income && a.sameMonth(t.ts) && a.countable(t) && catMatches(t.cat, cat)) {
                s += t.cents;
            }
        }
        return s;
    }

    /**
     * Alerta de orçamento ao lançar um gasto: avisa só quando o lançamento
     * cruza o limiar de 80% ou de 100% do orçamento da categoria no mês.
     * Chamar depois do addTx (o lançamento já está na lista).
     */
    public void checkBudgetAlert(Tx t) {
        if (t == null || t.income || !a.countable(t) || !a.sameMonth(t.ts)) return;
        for (Map.Entry<String, Long> e : budgets.entrySet()) {
            String cat = e.getKey();
            long limit = e.getValue();
            if (limit <= 0 || !catMatches(t.cat, cat)) continue;
            long after = budgetSpent(cat);
            long before = after - t.cents;
            long t80 = limit * 80 / 100;
            if (before < limit && after >= limit) {
                a.snack("Orçamento de " + cat + " estourado: " + a.money(after)
                        + " de " + a.money(limit) + " neste mês");
                return;
            }
            if (before < t80 && after >= t80) {
                int pct = (int) Math.min(999, after * 100 / limit);
                a.snack("Orçamento de " + cat + " em " + pct + "%: " + a.money(after)
                        + " de " + a.money(limit) + " neste mês");
                return;
            }
        }
    }

    // ---------- cartões: consultas ----------

    public CreditCard cardById(String id) {
        if (id == null) return null;
        for (CreditCard c : cards) if (id.equals(c.id)) return c;
        return null;
    }

    /** Limite usado: soma de todas as parcelas ainda não pagas. */
    public long cardUsed(CreditCard card) {
        long s = 0;
        for (Installment in : installments) {
            if (!in.paid && in.cardId.equals(card.id)) s += in.cents;
        }
        return s;
    }

    public long cardAvailable(CreditCard card) {
        return card.limitCents - cardUsed(card);
    }

    /**
     * Fatura atual: parcelas não pagas que vencem até o fim deste mês
     * (inclui atrasadas). Se nada vence neste mês, é a próxima fatura
     * (grupo do vencimento mais próximo).
     */
    public List<Installment> currentInvoice(CreditCard card) {
        List<Installment> unpaid = new ArrayList<Installment>();
        for (Installment in : installments) {
            if (!in.paid && in.cardId.equals(card.id)) unpaid.add(in);
        }
        List<Installment> out = new ArrayList<Installment>();
        if (unpaid.isEmpty()) return out;
        Calendar end = Calendar.getInstance(PluggyImport.TZ_BR);
        end.set(Calendar.DAY_OF_MONTH, end.getActualMaximum(Calendar.DAY_OF_MONTH));
        end.set(Calendar.HOUR_OF_DAY, 23);
        end.set(Calendar.MINUTE, 59);
        end.set(Calendar.SECOND, 59);
        long threshold = Math.max(end.getTimeInMillis(), unpaid.get(0).dueTs);
        for (Installment in : unpaid) if (in.dueTs <= threshold) out.add(in);
        return out;
    }

    public long currentInvoiceTotal(CreditCard card) {
        long s = 0;
        for (Installment in : currentInvoice(card)) s += in.cents;
        return s;
    }

    /** Vencimento da fatura atual (maior dueTs dela), ou 0 se não há fatura. */
    long currentInvoiceDue(CreditCard card) {
        long due = 0;
        for (Installment in : currentInvoice(card)) due = Math.max(due, in.dueTs);
        return due;
    }

    List<Installment> unpaidOf(CreditCard card) {
        List<Installment> out = new ArrayList<Installment>();
        for (Installment in : installments) {
            if (!in.paid && in.cardId.equals(card.id)) out.add(in);
        }
        return out;
    }

    /**
     * Vencimento da primeira parcela de uma compra feita em fromTs:
     * se a compra entra no fechamento deste mês, vence no dueDay deste
     * ciclo; senão, no ciclo seguinte. dueDay menor ou igual ao
     * closingDay significa vencimento no mês seguinte ao fechamento.
     */
    long firstDueTs(CreditCard card, long fromTs) {
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.setTimeInMillis(fromTs);
        int today = cal.get(Calendar.DAY_OF_MONTH);
        int closingOffset = today <= card.closingDay ? 0 : 1;
        int dueOffset = closingOffset + (card.dueDay > card.closingDay ? 0 : 1);
        cal.add(Calendar.MONTH, dueOffset);
        int day = Math.min(card.dueDay, cal.getActualMaximum(Calendar.DAY_OF_MONTH));
        cal.set(Calendar.DAY_OF_MONTH, day);
        cal.set(Calendar.HOUR_OF_DAY, 12);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    static long addMonths(long ts, int months) {
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.setTimeInMillis(ts);
        int day = cal.get(Calendar.DAY_OF_MONTH);
        cal.add(Calendar.MONTH, months);
        int max = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
        if (day > max) cal.set(Calendar.DAY_OF_MONTH, max);
        return cal.getTimeInMillis();
    }

    long installmentsDueInMonth(int year, int month) {
        long s = 0;
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        for (Installment in : installments) {
            if (in.paid) continue;
            cal.setTimeInMillis(in.dueTs);
            if (cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == month) {
                s += in.cents;
            }
        }
        return s;
    }

    // ---------- projeção ----------

    /**
     * Entrada média mensal: média dos 3 meses completos anteriores.
     * Se ainda não há histórico, usa as entradas do mês corrente.
     * Retorna {mediaCents, usouHistorico ? 1 : 0}.
     */
    long[] avgMonthlyIncome() {
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        long total = 0;
        for (int i = 1; i <= 3; i++) {
            Calendar m = (Calendar) cal.clone();
            m.add(Calendar.MONTH, -i);
            total += a.totalForMonth(m.get(Calendar.YEAR), m.get(Calendar.MONTH), true);
        }
        if (total > 0) return new long[]{total / 3, 1};
        return new long[]{a.monthIn(), 0};
    }

    static class Projection {
        long startBalance;      // saldo hoje
        long invoiceNow;        // faturas atuais a pagar
        long pendingFixed;      // fixos pendentes do mês
        long avgIncome;
        boolean incomeFromHistory;
        long fixedMonthly;
        List<long[]> months = new ArrayList<long[]>(); // {ts, parcelas, saldoProjetado}
    }

    Projection projection() {
        Projection pr = new Projection();
        pr.startBalance = a.balance();
        long inv = 0;
        for (CreditCard c : cards) inv += currentInvoiceTotal(c);
        pr.invoiceNow = inv;
        pr.pendingFixed = a.pendingFixedTotal();
        long[] avg = avgMonthlyIncome();
        pr.avgIncome = avg[0];
        pr.incomeFromHistory = avg[1] == 1;
        pr.fixedMonthly = a.fixedMonthlyTotal();
        long bal = pr.startBalance - pr.invoiceNow - pr.pendingFixed;
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.set(Calendar.DAY_OF_MONTH, 1);
        for (int i = 1; i <= 6; i++) {
            Calendar m = (Calendar) cal.clone();
            m.add(Calendar.MONTH, i);
            long inst = installmentsDueInMonth(m.get(Calendar.YEAR), m.get(Calendar.MONTH));
            bal += pr.avgIncome - pr.fixedMonthly - inst;
            pr.months.add(new long[]{m.getTimeInMillis(), inst, bal});
        }
        return pr;
    }

    // ---------- utilidades de texto/data ----------

    static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}", "");
        return n.toLowerCase(PT).trim();
    }

    static String monthYearLabel(long ts) {
        return new SimpleDateFormat("MMMM 'de' yyyy", PT).format(new Date(ts));
    }

    static String monthShortLabel(long ts) {
        String s = new SimpleDateFormat("MMM/yy", PT).format(new Date(ts));
        return s.replace(".", "");
    }

    static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase(PT) + s.substring(1);
    }

    // ---------- helpers de interface (linguagem plana da marca) ----------

    /** Painel de overlay padrão: cabeçalho + conteúdo rolável. Retorna o corpo. */
    LinearLayout openPanel(String title, String sub) {
        LinearLayout content = a.col();
        content.addView(a.overlayHeader(title, sub));
        LinearLayout panel = a.col();
        panel.addView(a.overlayScroll(content), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        a.openOverlay(panel);
        return content;
    }

    TextView singleLine(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** "Mercado Pago ••8777" vira título "Mercado Pago" e final "••8777",
        para o nome caber numa linha na home sem quebrar no meio. */
    static String[] accountTitleParts(String name) {
        String n = name == null ? "" : name.trim();
        int idx = n.indexOf(" ••");
        if (idx > 0) return new String[]{n.substring(0, idx).trim(),
                n.substring(idx + 1).trim()};
        return new String[]{n, ""};
    }

    /** Linha compacta: ícone + título/sub (quebram em 2 linhas) + valor à direita. */
    LinearLayout compactRow(int iconRes, int iconBg, int iconTint,
                            String title, String sub, String right, int rightColor) {
        return compactRow(iconRes, iconBg, iconTint, title, sub, right,
                rightColor, false);
    }

    LinearLayout compactRow(int iconRes, int iconBg, int iconTint,
                            String title, String sub, String right, int rightColor,
                            boolean oneLineTitle) {
        LinearLayout r = a.row();
        r.setPadding(0, a.dp(12), 0, a.dp(12));
        r.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(a.iconBadge(iconRes, iconBg, iconTint, 44, 21));
        LinearLayout mid = a.col();
        mid.setPadding(a.dp(13), 0, a.dp(10), 0);
        // Título de conta numa linha só, fonte encolhendo por medida:
        // "Mercado Pago" não quebra em "Mercado / Pago".
        mid.addView(oneLineTitle
                ? a.fitMoney(a.tvW(title, 15.5f, INK, 600), 15.5f)
                : a.wrapLabel(a.tvW(title, 15.5f, INK, 600)));
        if (sub != null) {
            a.addSpace(mid, 2);
            mid.addView(a.wrapLabel(a.tvW(sub, 12.5f, MUTED, 500)));
        }
        r.addView(mid, a.weightLp());
        if (right != null) {
            // v16: largura explícita à direita (padrão defensivo da linha de custo fixo)
            TextView val = a.fitMoney(a.num(a.tvW(right, 15.5f, rightColor, 700)), 15.5f);
            val.setGravity(Gravity.END);
            r.addView(val, a.lp(a.dp(118), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return r;
    }

    View insetDivider() {
        View d = a.divider();
        LinearLayout.LayoutParams p = a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, a.dp(1) / 2));
        p.setMargins(a.dp(57), 0, 0, 0);
        d.setLayoutParams(p);
        return d;
    }

    /** Barra de progresso fina e plana. frac 0..1 (valores acima de 1 são cortados). */
    View progressBar(float frac, int fillColor) {
        LinearLayout bar = a.row();
        bar.setBackground(a.rounded(TONAL, 999));
        float f = a.barFrac(frac);
        View fill = new View(a);
        fill.setBackground(a.rounded(fillColor, 999));
        bar.addView(fill, new LinearLayout.LayoutParams(0, a.dp(7), f));
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, a.dp(7),
                1f - f));
        bar.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    int budgetBarColor(int pct) {
        if (pct >= 100) return RED;
        if (pct >= 80) return AMBER;
        return PRIMARY;
    }

    /**
     * Linha horizontal rolável de chips de seleção única.
     * opts: lista de {id, rótulo}; sel[0] guarda o id selecionado.
     */
    View chipRow(final List<String[]> opts, final String[] sel, final OnPick pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        final LinearLayout row = a.row();
        final List<Button> chips = new ArrayList<Button>();
        for (int i = 0; i < opts.size(); i++) {
            final String id = opts.get(i)[0];
            final Button b = a.chip(opts.get(i)[1], id.equals(sel[0]), 0);
            b.setTextSize(13.5f);
            b.setMinHeight(a.dp(42));
            LinearLayout.LayoutParams bp = a.lp(ViewGroup.LayoutParams.WRAP_CONTENT, a.dp(42));
            bp.setMargins(0, 0, a.dp(8), 0);
            b.setLayoutParams(bp);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (id.equals(sel[0])) return;
                    sel[0] = id;
                    for (int j = 0; j < chips.size(); j++) {
                        a.styleChip(chips.get(j), opts.get(j)[0].equals(sel[0]), 0);
                    }
                    if (pick != null) pick.onPick(id);
                }
            });
            chips.add(b);
            row.addView(b);
        }
        scroll.addView(row);
        scroll.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /** Chips de categoria (base + personalizadas) com ícone, seleção única. */
    View categoryChipRow(final List<String> cats, final String[] sel, final OnPick pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        final LinearLayout row = a.row();
        final List<Button> chips = new ArrayList<Button>();
        for (int i = 0; i < cats.size(); i++) {
            final String cat = cats.get(i);
            final Button b = a.chip(cat, cat.equals(sel[0]), categoryIcon(cat));
            b.setTextSize(13.5f);
            b.setMinHeight(a.dp(44));
            LinearLayout.LayoutParams bp = a.lp(ViewGroup.LayoutParams.WRAP_CONTENT, a.dp(44));
            bp.setMargins(0, 0, a.dp(8), 0);
            b.setLayoutParams(bp);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (cat.equals(sel[0])) return;
                    sel[0] = cat;
                    for (int j = 0; j < chips.size(); j++) {
                        a.styleChip(chips.get(j), cats.get(j).equals(sel[0]),
                                categoryIcon(cats.get(j)));
                    }
                    if (pick != null) pick.onPick(cat);
                }
            });
            chips.add(b);
            row.addView(b);
        }
        scroll.addView(row);
        scroll.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /** Chips de conta para o formulário de lançamento (integração). */
    public View accountChipRow(final String[] sel) {
        List<String[]> opts = new ArrayList<String[]>();
        for (Account ac : accounts) opts.add(new String[]{ac.id, ac.name});
        if (sel[0] == null || accountById(sel[0]) == null) sel[0] = activeAccountId();
        return chipRow(opts, sel, null);
    }

    /** Chips de categoria para o formulário de lançamento (integração). */
    public View categoryChipRow(final String[] sel) {
        return categoryChipRow(allCategories(), sel, null);
    }

    void sheetTitle(LinearLayout sheet, String title, String sub) {
        sheet.addView(a.tvW(title, 20, INK, 800));
        if (sub != null) {
            a.addSpace(sheet, 6);
            TextView d = a.tvW(sub, 14, MUTED, 500);
            d.setLineSpacing(a.dp(3), 1f);
            sheet.addView(d);
        }
        a.addSpace(sheet, 16);
    }

    void fieldLabel(LinearLayout parent, String label) {
        parent.addView(a.eyebrow(label, MUTED));
        a.addSpace(parent, 8);
    }

    EditText moneyField(LinearLayout parent, String hint) {
        EditText e = a.input(hint, true);
        a.attachMoneyMask(e);
        parent.addView(e, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    EditText textField(LinearLayout parent, String hint) {
        EditText e = a.input(hint, false);
        parent.addView(e, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    EditText intField(LinearLayout parent, String hint) {
        EditText e = a.input(hint, true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        parent.addView(e, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    Button sheetButton(LinearLayout sheet, String label, int style,
                       View.OnClickListener listener) {
        Button b = a.bigButton(label, style);
        b.setOnClickListener(listener);
        sheet.addView(b, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    Integer parseIntField(EditText e) {
        try {
            String s = e.getText().toString().trim();
            if (s.isEmpty()) return null;
            return Integer.parseInt(s);
        } catch (Exception ex) {
            return null;
        }
    }

    void shareText(String subject, String text) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, subject);
            send.putExtra(Intent.EXTRA_TEXT, text);
            a.startActivity(Intent.createChooser(send, subject));
        } catch (Exception e) {
            a.snack("Não achei um app para compartilhar aqui");
        }
    }

    // ---------- contas ----------

    public void openAccounts() {
        accountsBody = openPanel("Contas",
                "Cada lançamento fica numa conta. Toque numa conta para usar, transferir ou editar.");
        fillAccounts();
    }

    void fillAccounts() {
        if (accountsBody == null) return;
        // mantém só o cabeçalho (primeiro filho) e reconstrói o resto
        while (accountsBody.getChildCount() > 1) {
            accountsBody.removeViewAt(accountsBody.getChildCount() - 1);
        }
        long total = 0;
        for (Account ac : accounts) total += accountBalance(ac.id);
        LinearLayout hero = a.col();
        hero.setBackground(a.gradientPrimary(24));
        hero.setPadding(a.dp(22), a.dp(20), a.dp(22), a.dp(20));
        hero.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        hero.addView(a.eyebrow("Total nas contas", Color.rgb(170, 205, 195)));
        a.addSpace(hero, 6);
        hero.addView(a.fitMoney(a.num(a.tvW(a.money(total), 31, Color.WHITE, 800)), 31));
        a.addSpace(hero, 4);
        hero.addView(a.tvW("Conta ativa para lançamentos novos: "
                + accountName(activeAccountId()), 13, Color.rgb(190, 220, 210), 500));
        accountsBody.addView(hero);
        a.addSpace(accountsBody, 22);

        LinearLayout list = a.flatGroup();
        for (int i = 0; i < accounts.size(); i++) {
            final Account ac = accounts.get(i);
            if (i > 0) list.addView(insetDivider());
            long bal = accountBalance(ac.id);
            String[] parts = accountTitleParts(ac.name);
            String sub = accountTypeLabel(ac.type)
                    + (parts[1].isEmpty() ? "" : " " + parts[1])
                    + (ac.id.equals(activeAccountId()) ? " • conta ativa" : "");
            LinearLayout r = compactRow(accountTypeIcon(ac.type), MINT_SOFT, PRIMARY,
                    parts[0], sub, a.money(bal), bal < 0 ? RED : INK, true);
            r.addView(a.icon(R.drawable.ic_chevron_right, 20, MUTED));
            a.pressEffect(r);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { accountActionsSheet(ac); }
            });
            list.addView(r);
        }
        accountsBody.addView(list);
        a.addSpace(accountsBody, 22);

        Button newBtn = a.bigButton("Nova conta", 0);
        newBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { accountSheet(null); }
        });
        accountsBody.addView(newBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        a.addSpace(accountsBody, 10);
        if (accounts.size() > 1) {
            Button transferBtn = a.bigButton("Transferir entre contas", 1);
            transferBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { transferSheet(null); }
            });
            accountsBody.addView(transferBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    void accountActionsSheet(final Account ac) {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, ac.name,
                        accountTypeLabel(ac.type) + " • saldo de "
                                + a.money(accountBalance(ac.id)));
                if (!ac.id.equals(activeAccountId())) {
                    sheetButton(sheet, "Usar como conta ativa", 0,
                            new View.OnClickListener() {
                                public void onClick(View v) {
                                    setActiveAccount(ac.id);
                                    a.closeSheet(new Runnable() {
                                        public void run() {
                                            fillAccounts();
                                            a.snack(ac.name + " agora é a conta ativa");
                                        }
                                    });
                                }
                            });
                    a.addSpace(sheet, 10);
                }
                if (accounts.size() > 1) {
                    sheetButton(sheet, "Transferir daqui", 1,
                            new View.OnClickListener() {
                                public void onClick(View v) {
                                    a.closeSheet(new Runnable() {
                                        public void run() { transferSheet(ac.id); }
                                    });
                                }
                            });
                    a.addSpace(sheet, 10);
                }
                sheetButton(sheet, "Editar conta", 2, new View.OnClickListener() {
                    public void onClick(View v) {
                        a.closeSheet(new Runnable() {
                            public void run() { accountSheet(ac); }
                        });
                    }
                });
            }
        });
    }

    /** Nova conta (existing == null) ou edição de nome/tipo + exclusão. */
    void accountSheet(final Account existing) {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, existing == null ? "Nova conta" : "Editar conta",
                        existing == null
                                ? "Ex.: conta do banco, poupança ou o dinheiro da carteira."
                                : null);
                fieldLabel(sheet, "Nome");
                final EditText name = textField(sheet, "Ex.: Nubank, Poupança, Carteira");
                if (existing != null) name.setText(existing.name);
                a.addSpace(sheet, 16);
                fieldLabel(sheet, "Tipo");
                final String[] type = {existing != null && existing.type != AccountType.UNKNOWN
                        ? existing.type.key : "conta"};
                List<String[]> typeOpts = new ArrayList<String[]>();
                typeOpts.add(new String[]{"dinheiro", "Dinheiro"});
                typeOpts.add(new String[]{"conta", "Conta bancária"});
                typeOpts.add(new String[]{"poupanca", "Poupança"});
                if (existing != null && existing.type == AccountType.CARD) {
                    typeOpts.add(new String[]{"cartao", "Cartão de crédito"});
                }
                sheet.addView(chipRow(typeOpts, type, null));
                final EditText initial;
                if (existing == null) {
                    a.addSpace(sheet, 16);
                    fieldLabel(sheet, "Saldo inicial (R$)");
                    initial = moneyField(sheet, "0,00");
                    a.addSpace(sheet, 6);
                    TextView hint = a.tvW("Se esse dinheiro já está no saldo do app, "
                            + "deixe 0 e transfira da outra conta depois.", 12.5f, MUTED, 500);
                    hint.setLineSpacing(a.dp(3), 1f);
                    sheet.addView(hint);
                } else {
                    initial = null;
                }
                a.addSpace(sheet, 22);
                sheetButton(sheet, existing == null ? "Criar conta" : "Salvar", 0,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                String nm = name.getText().toString().trim();
                                if (nm.isEmpty()) {
                                    a.snack("Dá um nome para a conta");
                                    return;
                                }
                                if (existing == null) {
                                    Long init = a.parseMoney(initial.getText().toString(), true);
                                    if (init == null) init = 0L;
                                    final Account ac = new Account();
                                    ac.id = newId("acc");
                                    ac.name = nm;
                                    ac.type = AccountType.fromKey(type[0]); ac.typeRaw = "";
                                    ac.initialCents = init;
                                    accounts.add(ac);
                                    save();
                                    if (init > 0) {
                                        Tx t = a.addTx(true, init,
                                                "Saldo inicial — " + nm, "Ajuste",
                                                System.currentTimeMillis(),
                                                a.activeProfile(), TxKind.ADJUST, ac.id);
                                        t.accountId = ac.id;
                                        a.save();
                                    }
                                    a.closeSheet(new Runnable() {
                                        public void run() {
                                            a.onDataChanged();
                                            fillAccounts();
                                            a.snack("Conta " + ac.name + " criada");
                                        }
                                    });
                                } else {
                                    existing.name = nm;
                                    existing.type = AccountType.fromKey(type[0]);
                                    existing.typeRaw = "";
                                    save();
                                    a.closeSheet(new Runnable() {
                                        public void run() {
                                            fillAccounts();
                                            a.snack("Conta atualizada");
                                        }
                                    });
                                }
                            }
                        });
                if (existing != null && !PRINCIPAL_ID.equals(existing.id)) {
                    a.addSpace(sheet, 4);
                    sheetButton(sheet, "Excluir conta", 2, new View.OnClickListener() {
                        public void onClick(View v) {
                            a.closeSheet(new Runnable() {
                                public void run() { confirmDeleteAccount(existing); }
                            });
                        }
                    });
                }
            }
        });
    }

    void confirmDeleteAccount(final Account ac) {
        int count = 0;
        for (Tx t : a.txs) if (txAccount(t).equals(ac.id)) count++;
        String desc = count == 0
                ? "A conta " + ac.name + " será apagada. Não dá pra desfazer."
                : "A conta " + ac.name + " será apagada e os " + count
                        + " lançamentos dela passam para a conta Principal. "
                        + "O saldo total não muda.";
        a.confirmSheet(R.drawable.ic_trash, "Excluir conta?", desc, "Excluir", true,
                new Runnable() {
                    public void run() {
                        for (Tx t : a.txs) {
                            if (txAccount(t).equals(ac.id)) t.accountId = PRINCIPAL_ID;
                        }
                        accounts.remove(ac);
                        if (ac.id.equals(activeAccountId)) activeAccountId = PRINCIPAL_ID;
                        save();
                        a.save();
                        a.onDataChanged();
                        fillAccounts();
                        a.snack("Conta excluída");
                    }
                });
    }

    /** Transferência entre contas: dois lançamentos de ajuste que se anulam no total. */
    void transferSheet(final String fromPreset) {
        if (accounts.size() < 2) {
            a.snack("Crie outra conta para transferir");
            return;
        }
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, "Transferir entre contas",
                        "Não conta como entrada nem gasto: só muda o dinheiro de lugar.");
                final String[] from = {fromPreset != null ? fromPreset : activeAccountId()};
                String other = PRINCIPAL_ID;
                for (Account ac : accounts) {
                    if (!ac.id.equals(from[0])) { other = ac.id; break; }
                }
                final String[] to = {other};
                List<String[]> opts = new ArrayList<String[]>();
                for (Account ac : accounts) opts.add(new String[]{ac.id, ac.name});
                fieldLabel(sheet, "Sai de");
                sheet.addView(chipRow(opts, from, null));
                a.addSpace(sheet, 14);
                fieldLabel(sheet, "Vai para");
                sheet.addView(chipRow(opts, to, null));
                a.addSpace(sheet, 16);
                fieldLabel(sheet, "Valor (R$)");
                final EditText value = moneyField(sheet, "0,00");
                a.addSpace(sheet, 22);
                sheetButton(sheet, "Transferir", 0, new View.OnClickListener() {
                    public void onClick(View v) {
                        if (from[0].equals(to[0])) {
                            a.snack("Escolhe duas contas diferentes");
                            return;
                        }
                        final Long cents = a.parseMoney(value.getText().toString(), false);
                        if (cents == null) {
                            a.snack("Informe um valor maior que zero");
                            return;
                        }
                        final String fromId = from[0];
                        final String toId = to[0];
                        if (cents > accountBalance(fromId)) {
                            a.closeSheet(new Runnable() {
                                public void run() {
                                    a.confirmSheet(R.drawable.ic_info,
                                            "Saldo menor que o valor",
                                            "A conta " + accountName(fromId) + " tem "
                                                    + a.money(accountBalance(fromId))
                                                    + " e você quer transferir "
                                                    + a.money(cents)
                                                    + ". Ela vai ficar negativa. Continuar?",
                                            "Transferir mesmo assim", false,
                                            new Runnable() {
                                                public void run() {
                                                    doTransfer(fromId, toId, cents);
                                                }
                                            });
                                }
                            });
                            return;
                        }
                        a.closeSheet(new Runnable() {
                            public void run() { doTransfer(fromId, toId, cents); }
                        });
                    }
                });
            }
        });
    }

    void doTransfer(String fromId, String toId, long cents) {
        a.reactAction(ReactionKind.TRANSFERENCIA);
        String transferId = newId("trf");
        long now = System.currentTimeMillis();
        Tx out = a.addTx(false, cents,
                "Transferência para " + accountName(toId), "Ajuste", now,
                a.activeProfile(), TxKind.TRANSFER, transferId);
        out.accountId = fromId;
        out.setTags("transferencia");
        Tx in = a.addTx(true, cents,
                "Transferência de " + accountName(fromId), "Ajuste", now,
                a.activeProfile(), TxKind.TRANSFER, transferId);
        in.accountId = toId;
        in.setTags("transferencia");
        a.save();
        a.onDataChanged();
        fillAccounts();
        a.snack(a.money(cents) + " de " + accountName(fromId)
                + " para " + accountName(toId));
    }

    // ---------- cartões de crédito ----------

    public void openCards() {
        cardsBody = openPanel("Cartões de crédito",
                "Compras parceladas viram gasto só quando você paga a fatura.");
        fillCards();
    }

    void fillCards() {
        if (cardsBody == null) return;
        while (cardsBody.getChildCount() > 1) {
            cardsBody.removeViewAt(cardsBody.getChildCount() - 1);
        }
        if (cards.isEmpty()) {
            cardsBody.addView(a.emptyState(R.drawable.ic_receipt,
                    "Nenhum cartão ainda",
                    "Cadastre um cartão para acompanhar limite, fatura e parcelas sem bagunçar o saldo."));
            a.addSpace(cardsBody, 22);
        } else {
            for (final CreditCard card : cards) {
                LinearLayout block = a.flatGroup();
                long invoice = currentInvoiceTotal(card);
                long due = currentInvoiceDue(card);
                long available = cardAvailable(card);
                String sub = invoice > 0
                        ? "Fatura de " + a.money(invoice) + " • vence " + a.dateStr(due)
                        : "Sem fatura aberta • fecha dia " + card.closingDay;
                LinearLayout r = compactRow(R.drawable.ic_receipt, MINT_SOFT, PRIMARY,
                        card.name, sub, a.money(available),
                        available < 0 ? RED : INK);
                r.addView(a.icon(R.drawable.ic_chevron_right, 20, MUTED));
                a.pressEffect(r);
                r.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openCardDetail(card.id); }
                });
                block.addView(r);
                LinearLayout barWrap = a.col();
                barWrap.setPadding(a.dp(57), 0, a.dp(4), a.dp(12));
                float frac = card.limitCents > 0
                        ? cardUsed(card) / (float) card.limitCents : 0f;
                barWrap.addView(progressBar(frac,
                        available < 0 ? RED : (frac >= 0.8f ? AMBER : PRIMARY)));
                a.addSpace(barWrap, 6);
                barWrap.addView(singleLine(a.tvW("Limite disponível de "
                        + a.money(card.limitCents) + " • usado " + a.money(cardUsed(card)),
                        12.5f, MUTED, 500)));
                block.addView(barWrap);
                cardsBody.addView(block);
                a.addSpace(cardsBody, 14);
            }
            a.addSpace(cardsBody, 8);
        }
        Button newBtn = a.bigButton("Novo cartão", 0);
        newBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cardSheet(null); }
        });
        cardsBody.addView(newBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!cards.isEmpty()) {
            a.addSpace(cardsBody, 10);
            Button buyBtn = a.bigButton("Nova compra parcelada", 1);
            buyBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    purchaseSheet(cards.size() == 1 ? cards.get(0) : null);
                }
            });
            cardsBody.addView(buyBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    void openCardDetail(String cardId) {
        final CreditCard card = cardById(cardId);
        if (card == null) return;
        cardDetailId = cardId;
        cardDetailBody = openPanel(card.name,
                "Fecha dia " + card.closingDay + " • vence dia " + card.dueDay);
        fillCardDetail();
    }

    void fillCardDetail() {
        if (cardDetailBody == null || cardDetailId == null) return;
        final CreditCard card = cardById(cardDetailId);
        if (card == null) return;
        while (cardDetailBody.getChildCount() > 1) {
            cardDetailBody.removeViewAt(cardDetailBody.getChildCount() - 1);
        }
        cardDetailBody.addView(a.textLink("Voltar para cartões",
                new View.OnClickListener() {
                    public void onClick(View v) { openCards(); }
                }));
        a.addSpace(cardDetailBody, 14);
        long invoice = currentInvoiceTotal(card);
        long due = currentInvoiceDue(card);
        long available = cardAvailable(card);

        LinearLayout hero = a.col();
        hero.setBackground(a.gradientPrimary(24));
        hero.setPadding(a.dp(22), a.dp(20), a.dp(22), a.dp(20));
        hero.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        hero.addView(a.eyebrow(invoice > 0 ? "Fatura atual" : "Sem fatura aberta",
                Color.rgb(170, 205, 195)));
        a.addSpace(hero, 6);
        hero.addView(a.fitMoney(a.num(a.tvW(a.money(invoice), 31, Color.WHITE, 800)), 31));
        a.addSpace(hero, 4);
        hero.addView(a.tvW(invoice > 0
                ? "Vence em " + a.dateStr(due) + " • sai da conta "
                        + accountName(activeAccountId()) + " ao pagar"
                : "Limite de " + a.money(card.limitCents) + " livre para usar",
                13, Color.rgb(190, 220, 210), 500));
        cardDetailBody.addView(hero);
        a.addSpace(cardDetailBody, 20);

        LinearLayout limitGroup = a.flatGroup();
        limitGroup.addView(a.statLine("Limite total", a.money(card.limitCents), INK));
        limitGroup.addView(insetDivider());
        limitGroup.addView(a.statLine("Usado em parcelas",
                a.money(cardUsed(card)), INK));
        limitGroup.addView(insetDivider());
        limitGroup.addView(a.statLine("Disponível", a.money(available),
                available < 0 ? RED : (available == 0 ? INK : GREEN)));
        cardDetailBody.addView(limitGroup);
        a.addSpace(cardDetailBody, 22);

        List<Installment> unpaid = unpaidOf(card);
        cardDetailBody.addView(a.sectionHeading("Próximas parcelas"));
        a.addSpace(cardDetailBody, 12);
        if (unpaid.isEmpty()) {
            cardDetailBody.addView(a.tvW("Nenhuma parcela aberta. "
                    + "Registre uma compra para acompanhar aqui.", 13.5f, MUTED, 500));
        } else {
            LinearLayout list = a.flatGroup();
            int shown = Math.min(12, unpaid.size());
            List<Installment> invoiceList = currentInvoice(card);
            for (int i = 0; i < shown; i++) {
                Installment in = unpaid.get(i);
                if (i > 0) list.addView(insetDivider());
                boolean inInvoice = invoiceList.contains(in);
                list.addView(compactRow(categoryIcon(in.cat), MINT_SOFT, PRIMARY,
                        in.desc,
                        in.cat + " • vence " + a.dateStr(in.dueTs)
                                + (inInvoice ? " • nesta fatura" : ""),
                        a.money(in.cents), INK));
            }
            cardDetailBody.addView(list);
            if (unpaid.size() > shown) {
                a.addSpace(cardDetailBody, 8);
                long rest = 0;
                for (int i = shown; i < unpaid.size(); i++) rest += unpaid.get(i).cents;
                cardDetailBody.addView(a.tvW("E mais " + (unpaid.size() - shown)
                        + " parcelas somando " + a.money(rest) + ".", 13, MUTED, 500));
            }
        }
        a.addSpace(cardDetailBody, 24);

        Button buyBtn = a.bigButton("Nova compra parcelada", 0);
        buyBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { purchaseSheet(card); }
        });
        cardDetailBody.addView(buyBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (invoice > 0) {
            a.addSpace(cardDetailBody, 10);
            Button payBtn = a.bigButton("Pagar fatura de " + a.money(invoice), 1);
            payBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { confirmPayInvoice(card); }
            });
            cardDetailBody.addView(payBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        a.addSpace(cardDetailBody, 4);
        Button editBtn = a.bigButton("Editar cartão", 2);
        editBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cardSheet(card); }
        });
        cardDetailBody.addView(editBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void refreshCardScreens() {
        fillCards();
        fillCardDetail();
    }

    /** Novo cartão (existing == null) ou edição + exclusão. */
    void cardSheet(final CreditCard existing) {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, existing == null ? "Novo cartão" : "Editar cartão",
                        existing == null
                                ? "Só para acompanhar limite e fatura. Nada sai do aparelho."
                                : null);
                fieldLabel(sheet, "Nome");
                final EditText name = textField(sheet, "Ex.: Nubank, Inter, Itaú");
                if (existing != null) name.setText(existing.name);
                a.addSpace(sheet, 16);
                fieldLabel(sheet, "Limite (R$)");
                final EditText limit = moneyField(sheet, "0,00");
                if (existing != null) {
                    limit.setText(String.format(PT, "%.2f", existing.limitCents / 100.0));
                }
                a.addSpace(sheet, 16);
                LinearLayout days = a.row();
                LinearLayout closingCol = a.col();
                fieldLabel(closingCol, "Fecha dia");
                final EditText closing = intField(closingCol, "Ex.: 25");
                if (existing != null) closing.setText(String.valueOf(existing.closingDay));
                days.addView(closingCol, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                LinearLayout dueCol = a.col();
                dueCol.setPadding(a.dp(12), 0, 0, 0);
                fieldLabel(dueCol, "Vence dia");
                final EditText due = intField(dueCol, "Ex.: 5");
                if (existing != null) due.setText(String.valueOf(existing.dueDay));
                days.addView(dueCol, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                sheet.addView(days);
                a.addSpace(sheet, 22);
                sheetButton(sheet, existing == null ? "Criar cartão" : "Salvar", 0,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                String nm = name.getText().toString().trim();
                                Long lim = a.parseMoney(limit.getText().toString(), false);
                                Integer cl = parseIntField(closing);
                                Integer du = parseIntField(due);
                                if (nm.isEmpty()) {
                                    a.snack("Dá um nome para o cartão");
                                    return;
                                }
                                if (lim == null) {
                                    a.snack("Informe o limite do cartão");
                                    return;
                                }
                                if (cl == null || cl < 1 || cl > 31
                                        || du == null || du < 1 || du > 31) {
                                    a.snack("Dias de fechamento e vencimento vão de 1 a 31");
                                    return;
                                }
                                if (existing == null) {
                                    CreditCard c = new CreditCard();
                                    c.id = newId("card");
                                    c.name = nm;
                                    c.limitCents = lim;
                                    c.closingDay = cl;
                                    c.dueDay = du;
                                    cards.add(c);
                                } else {
                                    existing.name = nm;
                                    existing.limitCents = lim;
                                    existing.closingDay = cl;
                                    existing.dueDay = du;
                                }
                                save();
                                a.closeSheet(new Runnable() {
                                    public void run() {
                                        a.onDataChanged();
                                        refreshCardScreens();
                                        a.snack(existing == null
                                                ? "Cartão criado" : "Cartão atualizado");
                                    }
                                });
                            }
                        });
                if (existing != null) {
                    a.addSpace(sheet, 4);
                    sheetButton(sheet, "Excluir cartão", 2, new View.OnClickListener() {
                        public void onClick(View v) {
                            a.closeSheet(new Runnable() {
                                public void run() { confirmDeleteCard(existing); }
                            });
                        }
                    });
                }
            }
        });
    }

    void confirmDeleteCard(final CreditCard card) {
        int open = unpaidOf(card).size();
        String desc = open == 0
                ? "O cartão " + card.name + " e o histórico de parcelas dele serão apagados."
                : "O cartão " + card.name + " tem " + open
                        + " parcelas abertas somando " + a.money(cardUsed(card))
                        + ". Excluir apaga o cartão e essas parcelas, sem lançar gasto.";
        a.confirmSheet(R.drawable.ic_trash, "Excluir cartão?", desc, "Excluir", true,
                new Runnable() {
                    public void run() {
                        for (int i = installments.size() - 1; i >= 0; i--) {
                            if (installments.get(i).cardId.equals(card.id)) {
                                installments.remove(i);
                            }
                        }
                        cards.remove(card);
                        save();
                        a.onDataChanged();
                        a.closeOverlay();
                        a.snack("Cartão excluído");
                    }
                });
    }

    /** Compra parcelada: gera as parcelas mensais a partir do próximo ciclo. */
    void purchaseSheet(final CreditCard preset) {
        if (cards.isEmpty()) {
            a.snack("Cadastre um cartão primeiro");
            return;
        }
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, "Nova compra parcelada",
                        "As parcelas entram na fatura mês a mês e só viram gasto ao pagar.");
                final String[] cardId = {preset != null ? preset.id : cards.get(0).id};
                if (preset == null && cards.size() > 1) {
                    fieldLabel(sheet, "Cartão");
                    List<String[]> opts = new ArrayList<String[]>();
                    for (CreditCard c : cards) opts.add(new String[]{c.id, c.name});
                    sheet.addView(chipRow(opts, cardId, null));
                    a.addSpace(sheet, 16);
                }
                fieldLabel(sheet, "Descrição");
                final EditText desc = textField(sheet, "Ex.: Geladeira, celular, curso");
                a.addSpace(sheet, 16);
                LinearLayout vals = a.row();
                LinearLayout totalCol = a.col();
                fieldLabel(totalCol, "Valor total (R$)");
                final EditText total = moneyField(totalCol, "0,00");
                vals.addView(totalCol, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
                LinearLayout nCol = a.col();
                nCol.setPadding(a.dp(12), 0, 0, 0);
                fieldLabel(nCol, "Parcelas");
                final EditText nField = intField(nCol, "Ex.: 10");
                vals.addView(nCol, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                sheet.addView(vals);
                a.addSpace(sheet, 16);
                fieldLabel(sheet, "Categoria");
                final String[] cat = {"Outros"};
                sheet.addView(categoryChipRow(expenseCategories(), cat, null));
                a.addSpace(sheet, 22);
                sheetButton(sheet, "Registrar compra", 0, new View.OnClickListener() {
                    public void onClick(View v) {
                        final CreditCard card = cardById(cardId[0]);
                        if (card == null) return;
                        final Long totalCents = a.parseMoney(total.getText().toString(), false);
                        Integer n = parseIntField(nField);
                        if (totalCents == null) {
                            a.snack("Informe o valor total da compra");
                            return;
                        }
                        if (n == null || n < 1 || n > 48) {
                            a.snack("Número de parcelas vai de 1 a 48");
                            return;
                        }
                        String d = desc.getText().toString().trim();
                        if (d.isEmpty()) d = "Compra no " + card.name;
                        final String finalDesc = d;
                        final int count = n;
                        final String finalCat = cat[0];
                        if (cardUsed(card) + totalCents > card.limitCents) {
                            a.closeSheet(new Runnable() {
                                public void run() {
                                    a.confirmSheet(R.drawable.ic_info,
                                            "Passa do limite",
                                            "Essa compra deixa o " + card.name
                                                    + " com " + a.money(cardUsed(card) + totalCents)
                                                    + " usados de " + a.money(card.limitCents)
                                                    + " de limite. Registrar mesmo assim?",
                                            "Registrar mesmo assim", false,
                                            new Runnable() {
                                                public void run() {
                                                    createPurchase(card, finalDesc,
                                                            finalCat, totalCents, count);
                                                }
                                            });
                                }
                            });
                            return;
                        }
                        a.closeSheet(new Runnable() {
                            public void run() {
                                createPurchase(card, finalDesc, finalCat, totalCents, count);
                            }
                        });
                    }
                });
            }
        });
    }

    void createPurchase(CreditCard card, String desc, String cat, long totalCents, int count) {
        long firstDue = firstDueTs(card, System.currentTimeMillis());
        long base = totalCents / count;
        long remainder = totalCents - base * count;
        for (int i = 0; i < count; i++) {
            Installment in = new Installment();
            in.id = newId("inst");
            in.cardId = card.id;
            in.desc = count > 1 ? desc + " (" + (i + 1) + "/" + count + ")" : desc;
            in.setCat(cat);
            in.cents = base + (i < remainder ? 1 : 0);
            in.dueTs = addMonths(firstDue, i);
            in.paid = false;
            in.profileId = a.activeProfileId;
            installments.add(in);
        }
        sortInstallments();
        save();
        a.onDataChanged();
        refreshCardScreens();
        a.snack(count == 1
                ? "Compra registrada: " + a.money(totalCents)
                        + " na fatura que vence " + a.dateStr(firstDue)
                : "Compra em " + count + "x de " + a.money(base)
                        + ", primeira parcela vence " + a.dateStr(firstDue));
    }

    void confirmPayInvoice(final CreditCard card) {
        final List<Installment> invoice = currentInvoice(card);
        if (invoice.isEmpty()) return;
        long total = 0;
        for (Installment in : invoice) total += in.cents;
        final long totalCents = total;
        a.confirmSheet(R.drawable.ic_check, "Pagar fatura do " + card.name + "?",
                "Serão lançados " + invoice.size()
                        + (invoice.size() == 1 ? " gasto" : " gastos")
                        + " somando " + a.money(totalCents) + ", saindo da conta "
                        + accountName(activeAccountId())
                        + ", cada um na categoria da sua parcela.",
                "Pagar " + a.money(totalCents), false, new Runnable() {
                    public void run() { payInvoice(card, invoice, totalCents); }
                });
    }

    void payInvoice(CreditCard card, List<Installment> invoice, long totalCents) {
        long now = System.currentTimeMillis();
        for (Installment in : invoice) {
            Profile author = a.profileById(in.profileId);
            if (author == null) author = a.activeProfile();
            Tx t = a.addTx(false, in.cents, in.desc, in.cat, now,
                    author, TxKind.CARD, in.id);
            t.accountId = activeAccountId();
            t.setTags("cartao," + normalize(card.name).replace(" ", "-"));
            in.paid = true;
        }
        a.save();
        save();
        a.onDataChanged();
        refreshCardScreens();
        a.snack("Fatura do " + card.name + " paga: " + a.money(totalCents));
    }

    // ---------- orçamentos por categoria ----------

    public void openBudgets() {
        budgetsBody = openPanel("Orçamentos",
                "Teto mensal por categoria. O app avisa ao passar de 80% e de 100%.");
        fillBudgets();
    }

    void fillBudgets() {
        if (budgetsBody == null) return;
        while (budgetsBody.getChildCount() > 1) {
            budgetsBody.removeViewAt(budgetsBody.getChildCount() - 1);
        }
        if (budgets.isEmpty()) {
            budgetsBody.addView(a.emptyState(R.drawable.ic_target,
                    "Nenhum orçamento ainda",
                    "Defina um teto, por exemplo Mercado até R$ 800 no mês, e acompanhe a barra encher."));
            a.addSpace(budgetsBody, 22);
        } else {
            LinearLayout list = a.flatGroup();
            boolean first = true;
            for (final Map.Entry<String, Long> e : budgets.entrySet()) {
                if (!first) list.addView(insetDivider());
                first = false;
                list.addView(budgetRow(e.getKey(), e.getValue(), true));
            }
            budgetsBody.addView(list);
            a.addSpace(budgetsBody, 22);
        }
        Button newBtn = a.bigButton("Novo orçamento", 0);
        newBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { budgetSheet(null); }
        });
        budgetsBody.addView(newBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Linha de orçamento com barra e percentual. Toque edita (se editable). */
    LinearLayout budgetRow(final String cat, long limit, boolean editable) {
        long spent = budgetSpent(cat);
        int pct = limit > 0 ? (int) (spent * 100 / limit) : 0;
        LinearLayout wrap = a.col();
        wrap.setPadding(0, a.dp(12), 0, a.dp(12));
        wrap.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout top = a.row();
        top.addView(a.iconBadge(categoryIcon(cat), MINT_SOFT, PRIMARY, 44, 21));
        LinearLayout mid = a.col();
        mid.setPadding(a.dp(13), 0, a.dp(10), 0);
        mid.addView(singleLine(a.tvW(cat, 15.5f, INK, 600)));
        a.addSpace(mid, 2);
        String sub = pct >= 100
                ? "Estourou por " + a.money(spent - limit)
                : "Faltam " + a.money(limit - spent) + " neste mês";
        mid.addView(singleLine(a.tvW(sub, 12.5f,
                pct >= 100 ? RED : MUTED, 500)));
        top.addView(mid, a.weightLp());
        TextView val = a.fitMoney(a.num(a.tvW(a.money(spent) + " / " + a.money(limit),
                14.5f, pct >= 100 ? RED : INK, 700)), 14.5f);
        val.setGravity(Gravity.END);
        top.addView(val, a.lp(a.dp(164), ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(top);
        LinearLayout barWrap = a.col();
        barWrap.setPadding(a.dp(57), a.dp(10), a.dp(4), 0);
        LinearLayout barRow = a.row();
        barRow.addView(progressBar(pct / 100f, budgetBarColor(pct)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pctView = a.num(a.tvW(pct + "%", 12.5f, budgetBarColor(pct), 700));
        pctView.setPadding(a.dp(10), 0, 0, 0);
        pctView.setSingleLine(true);
        barRow.addView(pctView);
        barWrap.addView(barRow);
        wrap.addView(barWrap);
        if (editable) {
            a.pressEffect(wrap);
            wrap.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { budgetSheet(cat); }
            });
        }
        return wrap;
    }

    /** Novo orçamento (existingCat == null) ou edição/remoção. */
    void budgetSheet(final String existingCat) {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, existingCat == null ? "Novo orçamento" : "Orçamento de " + existingCat,
                        existingCat == null
                                ? "Teto de gasto por mês nesta categoria."
                                : "Gasto até agora: " + a.money(budgetSpent(existingCat))
                                        + " neste mês.");
                final String[] cat = {existingCat};
                if (existingCat == null) {
                    List<String> available = new ArrayList<String>();
                    for (String c : expenseCategories()) {
                        if (!budgets.containsKey(c)) available.add(c);
                    }
                    if (available.isEmpty()) {
                        sheet.addView(a.tvW("Todas as categorias já têm orçamento. "
                                + "Toque numa para editar o teto.", 14, MUTED, 500));
                        return;
                    }
                    cat[0] = available.get(0);
                    fieldLabel(sheet, "Categoria");
                    sheet.addView(categoryChipRow(available, cat, null));
                    a.addSpace(sheet, 16);
                }
                fieldLabel(sheet, "Teto mensal (R$)");
                final EditText limit = moneyField(sheet, "0,00");
                if (existingCat != null && budgets.containsKey(existingCat)) {
                    limit.setText(String.format(PT, "%.2f",
                            budgets.get(existingCat) / 100.0));
                }
                a.addSpace(sheet, 22);
                sheetButton(sheet, existingCat == null ? "Criar orçamento" : "Salvar", 0,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                Long lim = a.parseMoney(limit.getText().toString(), false);
                                if (lim == null) {
                                    a.snack("Informe um teto maior que zero");
                                    return;
                                }
                                budgets.put(cat[0], lim);
                                save();
                                a.closeSheet(new Runnable() {
                                    public void run() {
                                        a.onDataChanged();
                                        fillBudgets();
                                        a.snack("Orçamento de " + cat[0]
                                                + ": " + a.money(lim) + " por mês");
                                    }
                                });
                            }
                        });
                if (existingCat != null) {
                    a.addSpace(sheet, 4);
                    sheetButton(sheet, "Remover orçamento", 2, new View.OnClickListener() {
                        public void onClick(View v) {
                            budgets.remove(existingCat);
                            save();
                            a.closeSheet(new Runnable() {
                                public void run() {
                                    a.onDataChanged();
                                    fillBudgets();
                                    a.snack("Orçamento de " + existingCat + " removido");
                                }
                            });
                        }
                    });
                }
            }
        });
    }

    // ---------- categorias personalizadas ----------

    public void openCategories() {
        categoriesBody = openPanel("Categorias",
                "Crie as suas, com subcategoria se quiser. Ex.: Mercado/Feira.");
        fillCategories();
    }

    void fillCategories() {
        if (categoriesBody == null) return;
        while (categoriesBody.getChildCount() > 1) {
            categoriesBody.removeViewAt(categoriesBody.getChildCount() - 1);
        }
        categoriesBody.addView(a.sectionHeading("Suas categorias"));
        a.addSpace(categoriesBody, 12);
        if (customCategories.isEmpty()) {
            categoriesBody.addView(a.tvW("Nenhuma categoria personalizada ainda. "
                    + "As do app estão logo abaixo.", 13.5f, MUTED, 500));
        } else {
            LinearLayout list = a.flatGroup();
            for (int i = 0; i < customCategories.size(); i++) {
                final String cat = customCategories.get(i);
                if (i > 0) list.addView(insetDivider());
                int slash = cat.indexOf('/');
                String sub = slash > 0
                        ? "Subcategoria de " + cat.substring(0, slash)
                        : "Categoria personalizada";
                LinearLayout r = compactRow(categoryIcon(cat), MINT_SOFT, PRIMARY,
                        cat, sub, null, INK);
                View del = a.iconBadge(R.drawable.ic_trash, RED_SOFT, RED, 40, 19);
                a.pressEffect(del);
                del.setContentDescription("Excluir " + cat);
                del.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { confirmDeleteCategory(cat); }
                });
                r.addView(del);
                list.addView(r);
            }
            categoriesBody.addView(list);
        }
        a.addSpace(categoriesBody, 22);
        Button newBtn = a.bigButton("Nova categoria", 0);
        newBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { categorySheet(); }
        });
        categoriesBody.addView(newBtn, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        a.addSpace(categoriesBody, 28);
        categoriesBody.addView(a.sectionHeading("Categorias do app"));
        a.addSpace(categoriesBody, 12);
        LinearLayout base = a.flatGroup();
        for (int i = 0; i < MainActivity.CATEGORIES.length; i++) {
            String cat = MainActivity.CATEGORIES[i];
            if (i > 0) base.addView(insetDivider());
            base.addView(compactRow(categoryIcon(cat), TONAL, MUTED,
                    cat, "Padrão do app", null, INK));
        }
        categoriesBody.addView(base);
    }

    void categorySheet() {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, "Nova categoria",
                        "Com categoria pai, vira subcategoria: Pai/Nome. "
                                + "O gasto dela conta no orçamento do pai.");
                fieldLabel(sheet, "Nome");
                final EditText name = textField(sheet, "Ex.: Feira, Pet, Academia");
                a.addSpace(sheet, 16);
                fieldLabel(sheet, "Categoria pai (opcional)");
                final String[] parent = {""};
                List<String[]> opts = new ArrayList<String[]>();
                opts.add(new String[]{"", "Nenhuma"});
                for (String c : expenseCategories()) {
                    if (!c.contains("/")) opts.add(new String[]{c, c});
                }
                sheet.addView(chipRow(opts, parent, null));
                a.addSpace(sheet, 22);
                sheetButton(sheet, "Criar categoria", 0, new View.OnClickListener() {
                    public void onClick(View v) {
                        String nm = name.getText().toString().trim().replace("/", " ");
                        nm = nm.replaceAll("\\s+", " ").trim();
                        if (nm.isEmpty()) {
                            a.snack("Dá um nome para a categoria");
                            return;
                        }
                        final String full = parent[0].isEmpty()
                                ? capitalize(nm) : parent[0] + "/" + capitalize(nm);
                        if (allCategories().contains(full)) {
                            a.snack("Essa categoria já existe");
                            return;
                        }
                        customCategories.add(full);
                        save();
                        a.closeSheet(new Runnable() {
                            public void run() {
                                a.onDataChanged();
                                fillCategories();
                                a.snack("Categoria " + full + " criada");
                            }
                        });
                    }
                });
            }
        });
    }

    void confirmDeleteCategory(final String cat) {
        boolean hasBudget = budgets.containsKey(cat);
        a.confirmSheet(R.drawable.ic_trash, "Excluir categoria?",
                "A categoria " + cat + " sai das opções de lançamento"
                        + (hasBudget ? " e o orçamento dela é removido" : "")
                        + ". Lançamentos antigos continuam com esse nome no extrato.",
                "Excluir", true, new Runnable() {
                    public void run() {
                        customCategories.remove(cat);
                        budgets.remove(cat);
                        save();
                        a.onDataChanged();
                        fillCategories();
                        a.snack("Categoria excluída");
                    }
                });
    }

    // ---------- busca avançada no extrato ----------

    public void openSearch() {
        LinearLayout body = openPanel("Buscar no extrato",
                "Combine texto, valor, período, pessoa e conta.");
        final EditText text = a.input("Ex.: mercado, freela, farmácia", false);
        body.addView(text, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        a.addSpace(body, 14);
        LinearLayout range = a.row();
        LinearLayout minCol = a.col();
        fieldLabel(minCol, "Valor mínimo (R$)");
        final EditText minField = moneyField(minCol, "0,00");
        range.addView(minCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout maxCol = a.col();
        maxCol.setPadding(a.dp(12), 0, 0, 0);
        fieldLabel(maxCol, "Valor máximo (R$)");
        final EditText maxField = moneyField(maxCol, "Sem teto");
        range.addView(maxCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(range);
        a.addSpace(body, 16);

        final StatsPeriod[] period = {StatsPeriod.MONTH};
        final String[] person = {"all"};
        final String[] account = {"all"};
        final LinearLayout results = a.col();
        List<String[]> periodOpts = new ArrayList<String[]>();
        periodOpts.add(new String[]{"mes", "Este mês"});
        periodOpts.add(new String[]{"3meses", "3 meses"});
        periodOpts.add(new String[]{"ano", "Este ano"});
        periodOpts.add(new String[]{"tudo", "Tudo"});
        fieldLabel(body, "Período");
        final String[] periodId = {period[0].key};
        body.addView(chipRow(periodOpts, periodId, new OnPick() {
            public void onPick(String id) {
                period[0] = StatsPeriod.fromKey(id);
                runSearch(results, text, minField, maxField, period, person, account);
            }
        }));

        if (a.profiles.size() > 1) {
            a.addSpace(body, 14);
            fieldLabel(body, "Pessoa");
            List<String[]> personOpts = new ArrayList<String[]>();
            personOpts.add(new String[]{"all", "Casa toda"});
            for (Profile pr : a.profiles) {
                personOpts.add(new String[]{pr.id, pr.name});
            }
            body.addView(chipRow(personOpts, person, new OnPick() {
                public void onPick(String id) {
                    runSearch(results, text, minField, maxField, period, person, account);
                }
            }));
        }

        if (accounts.size() > 1) {
            a.addSpace(body, 14);
            fieldLabel(body, "Conta");
            List<String[]> accountOpts = new ArrayList<String[]>();
            accountOpts.add(new String[]{"all", "Todas"});
            for (Account ac : accounts) accountOpts.add(new String[]{ac.id, ac.name});
            body.addView(chipRow(accountOpts, account, new OnPick() {
                public void onPick(String id) {
                    runSearch(results, text, minField, maxField, period, person, account);
                }
            }));
        }

        a.addSpace(body, 22);
        body.addView(results);

        // os chips acima chamam runSearch sem os filtros seguintes; aqui os
        // campos de texto disparam a busca completa a cada tecla.
        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            public void onTextChanged(CharSequence s, int st, int b, int c) { }
            public void afterTextChanged(Editable e) {
                runSearch(results, text, minField, maxField, period, person, account);
            }
        };
        text.addTextChangedListener(watcher);
        minField.addTextChangedListener(watcher);
        maxField.addTextChangedListener(watcher);
        runSearch(results, text, minField, maxField, period, person, account);
    }

    void runSearch(LinearLayout results, EditText text, EditText minField,
                   EditText maxField, StatsPeriod[] period, String[] person,
                   String[] account) {
        results.removeAllViews();
        String query = normalize(text.getText().toString());
        Long min = a.parseMoney(minField.getText().toString(), true);
        Long max = a.parseMoney(maxField.getText().toString(), true);
        long from = 0;
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (period[0] == StatsPeriod.MONTH) {
            cal.set(Calendar.DAY_OF_MONTH, 1);
            from = cal.getTimeInMillis();
        } else if (period[0] == StatsPeriod.MONTHS_3) {
            cal.set(Calendar.DAY_OF_MONTH, 1);
            cal.add(Calendar.MONTH, -2);
            from = cal.getTimeInMillis();
        } else if (period[0] == StatsPeriod.YEAR) {
            cal.set(Calendar.DAY_OF_MONTH, 1);
            cal.set(Calendar.MONTH, 0);
            from = cal.getTimeInMillis();
        }
        String[] queryWords = query.isEmpty()
                ? new String[0] : query.split("\\s+");
        List<Tx> found = new ArrayList<Tx>();
        long sumIn = 0;
        long sumOut = 0;
        for (Tx t : a.txs) {
            if (t.ts < from) continue;
            if (person != null && !"all".equals(person[0])
                    && !person[0].equals(t.profileId)) continue;
            if (account != null && !"all".equals(account[0])
                    && !account[0].equals(txAccount(t))) continue;
            if (min != null && t.cents < min) continue;
            if (max != null && t.cents > max) continue;
            if (!query.isEmpty()) {
                String hay = normalize(t.desc + " " + t.cat + " "
                        + (t.tags == null ? "" : t.tags) + " "
                        + accountName(txAccount(t)) + " " + a.authorName(t));
                boolean ok = true;
                for (String word : queryWords) {
                    if (!word.isEmpty() && !hay.contains(word)) { ok = false; break; }
                }
                if (!ok) continue;
            }
            found.add(t);
            if (a.countable(t)) {
                if (t.income) sumIn += t.cents; else sumOut += t.cents;
            }
        }
        results.addView(a.sectionHeading("Resultados"));
        a.addSpace(results, 6);
        results.addView(a.num(a.tvW(found.size()
                + (found.size() == 1 ? " lançamento" : " lançamentos")
                + " • entradas " + a.money(sumIn) + " • gastos " + a.money(sumOut),
                13.5f, MUTED, 500)));
        a.addSpace(results, 14);
        if (found.isEmpty()) {
            results.addView(a.emptyState(R.drawable.ic_list, "Nada por aqui",
                    "Tenta afrouxar os filtros: período maior, sem valor máximo ou outro texto."));
            return;
        }
        LinearLayout list = a.flatGroup();
        int shown = Math.min(100, found.size());
        for (int i = 0; i < shown; i++) {
            if (i > 0) list.addView(insetDivider());
            list.addView(a.txRow(found.get(i), false));
        }
        results.addView(list);
        if (found.size() > shown) {
            a.addSpace(results, 8);
            results.addView(a.tvW("Mostrando os " + shown + " mais recentes de "
                    + found.size() + ". Refina a busca para ver o resto.",
                    13, MUTED, 500));
        }
    }

    // ---------- projeção de fluxo de caixa ----------

    public void openCashflow() {
        LinearLayout body = openPanel("Projeção de 6 meses",
                "Saldo de hoje, mais a entrada média, menos fixos e parcelas de cada mês.");
        Projection pr = projection();
        LinearLayout base = a.flatGroup();
        base.addView(a.statLine("Saldo hoje", a.money(pr.startBalance), INK));
        if (pr.invoiceNow > 0) {
            base.addView(insetDivider());
            base.addView(a.statLineSigned("Faturas a pagar", pr.invoiceNow, false));
        }
        if (pr.pendingFixed > 0) {
            base.addView(insetDivider());
            base.addView(a.statLineSigned("Fixos pendentes", pr.pendingFixed, false));
        }
        base.addView(insetDivider());
        base.addView(a.statLineSigned(pr.incomeFromHistory
                        ? "Entrada média (últimos 3 meses)"
                        : "Entradas deste mês (sem histórico ainda)",
                pr.avgIncome, true));
        base.addView(insetDivider());
        base.addView(a.statLine("Fixos por mês",
                pr.fixedMonthly == 0 ? a.money(0) : "− " + a.money(pr.fixedMonthly), INK));
        body.addView(base);
        a.addSpace(body, 24);

        body.addView(a.sectionHeading("Mês a mês"));
        a.addSpace(body, 12);
        LinearLayout list = a.flatGroup();
        for (int i = 0; i < pr.months.size(); i++) {
            long[] m = pr.months.get(i);
            if (i > 0) list.addView(insetDivider());
            String sub = "+" + a.money(pr.avgIncome) + " entrada média • −"
                    + a.money(pr.fixedMonthly) + " fixos"
                    + (m[1] > 0 ? " • −" + a.money(m[1]) + " parcelas" : "");
            list.addView(compactRow(R.drawable.ic_chart, MINT_SOFT, PRIMARY,
                    capitalize(monthShortLabel(m[0])), sub,
                    a.money(m[2]), m[2] < 0 ? RED : INK));
        }
        body.addView(list);
        a.addSpace(body, 16);
        long worst = Long.MAX_VALUE;
        long worstTs = 0;
        for (long[] m : pr.months) {
            if (m[2] < worst) { worst = m[2]; worstTs = m[0]; }
        }
        String note;
        if (worst < 0) {
            note = "Atenção: em " + monthYearLabel(worstTs)
                    + " o saldo projetado fica negativo em " + a.money(worst)
                    + ". Vale segurar gasto ou renegociar parcela antes.";
        } else {
            note = "No ritmo atual, o saldo fica positivo nos próximos 6 meses. "
                    + "A projeção não conta gastos variáveis do dia a dia "
                    + "(mercado, lazer), então trate como teto otimista.";
        }
        TextView noteView = a.tvW(note, 13.5f, MUTED, 500);
        noteView.setLineSpacing(a.dp(3), 1f);
        body.addView(noteView);
    }

    // ---------- exportação, backup e relatório ----------

    public void openDataTools() {
        dataBody = openPanel("Exportar e backup",
                "Tudo gerado no aparelho, sem internet. Você escolhe para onde mandar.");
        LinearLayout card = a.sectionCard();
        addToolRow(card, R.drawable.ic_list, "Exportar extrato em CSV",
                "Planilha com todos os lançamentos, para abrir no Excel ou Sheets",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        shareText("Extrato do Meu Bolso", buildCsv());
                    }
                }, true);
        addToolRow(card, R.drawable.ic_layers, "Salvar CSV no aparelho",
                "Grava o arquivo na pasta do app, sem compartilhar",
                new View.OnClickListener() {
                    public void onClick(View v) { saveCsvToDevice(); }
                }, false);
        addToolRow(card, R.drawable.ic_lock, "Backup completo (JSON)",
                "Lançamentos, contas, cartões, parcelas, orçamentos e categorias",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        shareText("Backup do Meu Bolso", buildBackupJson());
                    }
                }, false);
        addToolRow(card, R.drawable.ic_arrow_down, "Restaurar backup",
                "Cola o JSON do backup e substitui os dados atuais",
                new View.OnClickListener() {
                    public void onClick(View v) { restoreSheet(); }
                }, false);
        addToolRow(card, R.drawable.ic_chart, "Relatório do mês",
                "Resumo de " + monthYearLabel(System.currentTimeMillis())
                        + " pronto para compartilhar",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        shareText("Meu Bolso — " + monthYearLabel(System.currentTimeMillis()),
                                monthlyReportText());
                    }
                }, false);
        dataBody.addView(card);
        a.addSpace(dataBody, 16);
        TextView note = a.tvW("O PIN de bloqueio e as credenciais do Open Finance "
                + "não entram no backup, por segurança. "
                + "Guarde o backup num lugar seu: quem tiver o arquivo vê seus números.",
                13, MUTED, 500);
        note.setLineSpacing(a.dp(3), 1f);
        dataBody.addView(note);
    }

    void addToolRow(LinearLayout card, int iconRes, String title, String sub,
                    View.OnClickListener listener, boolean first) {
        if (!first) {
            View d = a.divider();
            LinearLayout.LayoutParams p = a.lp(ViewGroup.LayoutParams.MATCH_PARENT, a.dp(1));
            p.setMargins(a.dp(66), 0, a.dp(12), 0);
            d.setLayoutParams(p);
            card.addView(d);
        }
        LinearLayout r = a.listRow(iconRes, title, sub, PRIMARY);
        r.addView(a.icon(R.drawable.ic_chevron_right, 20, MUTED));
        a.pressEffect(r);
        r.setOnClickListener(listener);
        card.addView(r);
    }

    static String csvCell(String s) {
        if (s == null) return "";
        if (s.contains(";") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    public String buildCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append("data;descricao;categoria;tipo;valor;perfil;conta;tags\n");
        for (Tx t : a.txs) {
            sb.append(a.dateStr(t.ts)).append(';')
                    .append(csvCell(t.desc)).append(';')
                    .append(csvCell(t.cat)).append(';')
                    .append(t.income ? "entrada" : "gasto").append(';')
                    .append(String.format(PT, "%.2f", (t.income ? t.cents : -t.cents) / 100.0))
                    .append(';')
                    .append(csvCell(a.authorName(t))).append(';')
                    .append(csvCell(accountName(txAccount(t)))).append(';')
                    .append(csvCell(t.tags == null ? "" : t.tags))
                    .append('\n');
        }
        return sb.toString();
    }

    void saveCsvToDevice() {
        try {
            File dir = a.getExternalFilesDir(null);
            if (dir == null) dir = a.getFilesDir();
            File file = new File(dir, "meu-bolso-extrato.csv");
            FileOutputStream out = new FileOutputStream(file);
            // BOM para o Excel abrir os acentos certos
            out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            out.write(buildCsv().getBytes(Charset.forName("UTF-8")));
            out.close();
            a.snack("CSV salvo em " + file.getAbsolutePath());
        } catch (Exception e) {
            a.snack("Não consegui salvar o CSV aqui");
        }
    }

    public String buildBackupJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("app", "meu_bolso");
            root.put("version", 14);
            root.put("exported_at", System.currentTimeMillis());

            JSONArray txArr = new JSONArray();
            for (Tx t : a.txs) {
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
                o.put("acc", txAccount(t));
                o.put("tags", t.tags == null ? "" : t.tags);
                o.put("catSrc", t.catSource == CatSource.UNKNOWN
                        ? t.catSourceRaw : t.catSource.key);
                o.put("catKey", t.catKey == null ? "" : t.catKey);
                o.put("sugCat", t.suggestedCat == null ? "" : t.suggestedCat);
                o.put("sugOff", t.suggestionDismissed);
                o.put("link", t.linkId == null ? "" : t.linkId);
                o.put("reconStart", t.reconPeriodStart);
                txArr.put(o);
            }
            root.put("txs", txArr);

            JSONArray profArr = new JSONArray();
            for (Profile pr : a.profiles) {
                JSONObject o = new JSONObject();
                o.put("id", pr.id);
                o.put("name", pr.name);
                o.put("color", pr.colorIdx);
                String photoB64 = a.profilePhotoBase64(pr);
                if (!photoB64.isEmpty()) o.put("photo_b64", photoB64);
                profArr.put(o);
            }
            root.put("profiles", profArr);
            root.put("active_profile", a.activeProfileId);

            JSONArray fixedArr = new JSONArray();
            for (FixedCost fc : a.fixedCosts) {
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
                fixedArr.put(o);
            }
            root.put("fixed_costs", fixedArr);

            JSONArray boxArr = new JSONArray();
            for (Box b : a.boxes) {
                JSONObject o = new JSONObject();
                o.put("id", b.id);
                o.put("name", b.name);
                o.put("target", b.target);
                o.put("color", b.colorIdx);
                o.put("icon", b.icon == BoxIcon.UNKNOWN ? b.iconRaw : b.icon.key);
                o.put("deadline", b.deadlineTs);
                boxArr.put(o);
            }
            root.put("boxes", boxArr);

            JSONArray accArr = new JSONArray();
            for (Account ac : accounts) {
                JSONObject o = new JSONObject();
                o.put("id", ac.id);
                o.put("name", ac.name);
                o.put("type", ac.type == AccountType.UNKNOWN ? ac.typeRaw : ac.type.key);
                o.put("initial", ac.initialCents);
                accArr.put(o);
            }
            root.put("accounts", accArr);
            root.put("active_account", activeAccountId);

            JSONArray cardArr = new JSONArray();
            for (CreditCard c : cards) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("name", c.name);
                o.put("limit", c.limitCents);
                o.put("closing", c.closingDay);
                o.put("due", c.dueDay);
                cardArr.put(o);
            }
            root.put("cards", cardArr);

            JSONArray instArr = new JSONArray();
            for (Installment in : installments) {
                JSONObject o = new JSONObject();
                o.put("id", in.id);
                o.put("card", in.cardId);
                o.put("desc", in.desc);
                o.put("cat", in.cat);
                o.put("cents", in.cents);
                o.put("due", in.dueTs);
                o.put("paid", in.paid);
                o.put("prof", in.profileId);
                instArr.put(o);
            }
            root.put("installments", instArr);

            JSONObject budObj = new JSONObject();
            for (Map.Entry<String, Long> e : budgets.entrySet()) {
                budObj.put(e.getKey(), e.getValue().longValue());
            }
            root.put("budgets", budObj);

            JSONArray catArr = new JSONArray();
            for (String s : customCategories) catArr.put(s);
            root.put("custom_categories", catArr);

            JSONObject caixa = new JSONObject();
            caixa.put("linked", caixaLinked);
            caixa.put("auto", caixaAuto);
            caixa.put("detailed", caixaDetailed);
            caixa.put("separate_store", caixaSeparateStore);
            caixa.put("profile_id", caixaProfileId);
            caixa.put("account_id", caixaAccountId);
            caixa.put("recon_confirmed", reconConfirmed);
            caixa.put("recon_rejected", reconRejected);
            root.put("caixa_integration", caixa);

            // Exclusões de lançamentos importados, para restaurar não
            // ressuscitar o que a pessoa apagou. Credencial do Open
            // Finance nunca entra no backup.
            root.put("openfinance_tombstones", OpenFinance.tombstonesJson(prefs()));
            // Aprendizado de categorização: sem segredo, restaura junto.
            root.put("cat_learning", new JSONArray(Categorizer.encode(catLearning)));

            return root.toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    void restoreSheet() {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                sheetTitle(sheet, "Restaurar backup",
                        "Cola aqui o JSON do backup. Os dados atuais são substituídos "
                                + "pelos do backup (o PIN fica como está).");
                final EditText input = a.input("Cola o backup aqui", false);
                input.setSingleLine(false);
                input.setMinLines(6);
                input.setMaxLines(10);
                input.setGravity(Gravity.TOP | Gravity.START);
                sheet.addView(input, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                a.addSpace(sheet, 20);
                sheetButton(sheet, "Restaurar", 0, new View.OnClickListener() {
                    public void onClick(View v) {
                        final String text = input.getText().toString().trim();
                        final JSONObject root;
                        try {
                            root = new JSONObject(text);
                            if (!root.has("txs")) throw new Exception("sem txs");
                        } catch (Exception e) {
                            a.snack("Isso não parece um backup do Meu Bolso");
                            return;
                        }
                        a.closeSheet(new Runnable() {
                            public void run() {
                                int n = root.optJSONArray("txs") == null
                                        ? 0 : root.optJSONArray("txs").length();
                                a.confirmSheet(R.drawable.ic_info, "Substituir tudo?",
                                        "O backup tem " + n + " lançamentos. "
                                                + "Os dados atuais deste aparelho serão "
                                                + "apagados e trocados pelos do backup. "
                                                + "Não dá pra desfazer.",
                                        "Substituir", true, new Runnable() {
                                            public void run() { applyRestore(root); }
                                        });
                            }
                        });
                    }
                });
            }
        });
    }

    void applyRestore(JSONObject root) {
        try {
            // perfis primeiro (lançamentos apontam para eles)
            List<Profile> newProfiles = new ArrayList<Profile>();
            JSONArray profArr = root.optJSONArray("profiles");
            if (profArr != null) {
                for (int i = 0; i < profArr.length(); i++) {
                    JSONObject o = profArr.getJSONObject(i);
                    Profile pr = new Profile();
                    pr.id = o.optString("id", "p" + (i + 1));
                    pr.name = o.optString("name", "Perfil");
                    pr.colorIdx = o.optInt("color", i);
                    a.restoreProfilePhoto(pr, o.optString("photo_b64", ""));
                    newProfiles.add(pr);
                }
            }
            if (!newProfiles.isEmpty()) {
                a.profiles.clear();
                a.profiles.addAll(newProfiles);
                a.activeProfileId = root.optString("active_profile", a.profiles.get(0).id);
                if (a.profileById(a.activeProfileId) == null) {
                    a.activeProfileId = a.profiles.get(0).id;
                }
            }

            a.txs.clear();
            JSONArray txArr = root.optJSONArray("txs");
            if (txArr != null) {
                for (int i = 0; i < txArr.length(); i++) {
                    JSONObject o = txArr.getJSONObject(i);
                    Tx t = new Tx();
                    t.id = o.optLong("id");
                    t.income = o.optBoolean("in");
                    t.cents = o.optLong("cents");
                    t.desc = o.optString("desc");
                    t.setCat(o.optString("cat", "Outros"));
                    t.ts = o.optLong("ts");
                    t.profileId = o.optString("prof", a.profiles.get(0).id);
                    t.profileName = o.optString("profName", a.profiles.get(0).name);
                    {
                        String rawKind = o.optString("kind", "");
                        t.kind = TxKind.fromKey(rawKind);
                        t.kindRaw = t.kind == TxKind.UNKNOWN ? rawKind : "";
                    }
                    t.refId = o.optString("ref", "");
                    t.accountId = o.optString("acc", PRINCIPAL_ID);
                    t.setTags(o.optString("tags", ""));
                    {
                        String rawSrc = o.optString("catSrc", "");
                        t.catSource = CatSource.fromKey(rawSrc);
                        t.catSourceRaw = t.catSource == CatSource.UNKNOWN
                                ? rawSrc : "";
                    }
                    t.catKey = o.optString("catKey", "");
                    t.setSuggestedCat(o.optString("sugCat", ""));
                    t.suggestionDismissed = o.optBoolean("sugOff", false);
                    t.linkId = o.optString("link", "");
                    t.reconPeriodStart = o.optLong("reconStart", 0);
                    a.txs.add(t);
                }
            }
            a.sortTxs();

            a.fixedCosts.clear();
            JSONArray fixedArr = root.optJSONArray("fixed_costs");
            if (fixedArr != null) {
                for (int i = 0; i < fixedArr.length(); i++) {
                    JSONObject o = fixedArr.getJSONObject(i);
                    FixedCost fc = new FixedCost();
                    fc.id = o.optString("id");
                    fc.name = o.optString("name");
                    fc.cents = o.optLong("cents");
                    fc.setCat(o.optString("cat", "Contas"));
                    fc.day = o.optInt("day", 10);
                    fc.profileId = o.optString("prof", "casa");
                    JSONObject paid = o.optJSONObject("paid");
                    if (paid != null) {
                        Iterator<String> keys = paid.keys();
                        while (keys.hasNext()) {
                            String k = keys.next();
                            int mk = MonthKeys.parseKey(k);
                            if (mk >= 0) fc.paidTxByMonth.put(mk, paid.optLong(k));
                            else fc.paidUnknownByMonth.put(k, paid.optLong(k));
                        }
                    }
                    a.fixedCosts.add(fc);
                }
            }

            a.boxes.clear();
            JSONArray boxArr = root.optJSONArray("boxes");
            if (boxArr != null) {
                for (int i = 0; i < boxArr.length(); i++) {
                    JSONObject o = boxArr.getJSONObject(i);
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
                    a.boxes.add(b);
                }
            }

            accounts.clear();
            JSONArray accArr = root.optJSONArray("accounts");
            if (accArr != null) {
                for (int i = 0; i < accArr.length(); i++) {
                    JSONObject o = accArr.getJSONObject(i);
                    Account ac = new Account();
                    ac.id = o.optString("id", "");
                    ac.name = o.optString("name", "Conta");
                    {
                        String rawType = o.optString("type", "dinheiro");
                        ac.type = AccountType.fromKey(rawType);
                        ac.typeRaw = ac.type == AccountType.UNKNOWN ? rawType : "";
                    }
                    ac.initialCents = o.optLong("initial", 0);
                    if (!ac.id.isEmpty()) accounts.add(ac);
                }
            }
            if (accountById(PRINCIPAL_ID) == null) {
                Account principal = new Account();
                principal.id = PRINCIPAL_ID;
                principal.name = "Principal";
                principal.type = AccountType.CASH;
                accounts.add(0, principal);
            }
            activeAccountId = root.optString("active_account", PRINCIPAL_ID);
            if (accountById(activeAccountId) == null) activeAccountId = PRINCIPAL_ID;

            cards.clear();
            JSONArray cardArr = root.optJSONArray("cards");
            if (cardArr != null) {
                for (int i = 0; i < cardArr.length(); i++) {
                    JSONObject o = cardArr.getJSONObject(i);
                    CreditCard c = new CreditCard();
                    c.id = o.optString("id", "");
                    c.name = o.optString("name", "Cartão");
                    c.limitCents = o.optLong("limit", 0);
                    c.closingDay = clampDay(o.optInt("closing", 1));
                    c.dueDay = clampDay(o.optInt("due", 10));
                    if (!c.id.isEmpty()) cards.add(c);
                }
            }

            installments.clear();
            JSONArray instArr = root.optJSONArray("installments");
            if (instArr != null) {
                for (int i = 0; i < instArr.length(); i++) {
                    JSONObject o = instArr.getJSONObject(i);
                    Installment in = new Installment();
                    in.id = o.optString("id", "");
                    in.cardId = o.optString("card", "");
                    in.desc = o.optString("desc", "");
                    in.setCat(o.optString("cat", "Outros"));
                    in.cents = o.optLong("cents", 0);
                    in.dueTs = o.optLong("due", 0);
                    in.paid = o.optBoolean("paid", false);
                    in.profileId = o.optString("prof", "");
                    if (!in.id.isEmpty()) installments.add(in);
                }
            }
            sortInstallments();

            budgets.clear();
            JSONObject budObj = root.optJSONObject("budgets");
            if (budObj != null) {
                Iterator<String> keys = budObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    long v = budObj.optLong(k, 0);
                    if (v > 0) budgets.put(k, v);
                }
            }

            customCategories.clear();
            JSONArray catArr = root.optJSONArray("custom_categories");
            if (catArr != null) {
                for (int i = 0; i < catArr.length(); i++) {
                    String s = catArr.optString(i, "").trim();
                    if (!s.isEmpty() && !customCategories.contains(s)) {
                        customCategories.add(s);
                    }
                }
            }

            JSONObject caixa = root.optJSONObject("caixa_integration");
            if (caixa != null) {
                caixaLinked = caixa.optBoolean("linked", false);
                caixaAuto = caixa.optBoolean("auto", true);
                caixaDetailed = caixa.optBoolean("detailed", true);
                caixaSeparateStore = caixa.optBoolean("separate_store", true);
                caixaProfileId = caixa.optString("profile_id", "");
                caixaAccountId = caixa.optString("account_id", "");
                reconConfirmed = caixa.optString("recon_confirmed", "");
                reconRejected = caixa.optString("recon_rejected", "");
            }

            OpenFinance.mergeTombstones(prefs(),
                    root.optJSONArray("openfinance_tombstones"));

            // Backup antigo sem aprendizado restaura sem associações.
            catLearning.clear();
            JSONArray learnArr = root.optJSONArray("cat_learning");
            if (learnArr != null) {
                catLearning.addAll(Categorizer.decode(learnArr.toString()));
            }

            a.save();
            save();
            a.onDataChanged();
            a.closeOverlay();
            a.snack("Backup restaurado: " + a.txs.size() + " lançamentos");
        } catch (Exception e) {
            a.snack("Não consegui restaurar esse backup");
        }
    }

    public String monthlyReportText() {
        long now = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        sb.append("Meu Bolso — ").append(monthYearLabel(now)).append("\n\n");
        sb.append("Entradas: ").append(a.money(a.monthIn())).append('\n');
        sb.append("Gastos: ").append(a.money(a.monthOut())).append('\n');
        long diff = a.monthIn() - a.monthOut();
        sb.append(diff >= 0 ? "Sobrou: " : "Faltou: ")
                .append(a.money(Math.abs(diff))).append('\n');
        sb.append("Saldo atual: ").append(a.money(a.balance())).append("\n\n");

        Map<String, Long> byCat = a.monthOutByCat();
        if (!byCat.isEmpty()) {
            sb.append("Onde foi o dinheiro:\n");
            int i = 0;
            for (Map.Entry<String, Long> e : byCat.entrySet()) {
                if (i++ >= 5) break;
                sb.append("- ").append(e.getKey()).append(": ")
                        .append(a.money(e.getValue())).append('\n');
            }
            sb.append('\n');
        }

        if (!a.fixedCosts.isEmpty()) {
            sb.append("Custos fixos: ").append(a.money(a.fixedMonthlyTotal()))
                    .append(" por mês");
            long pending = a.pendingFixedTotal();
            if (pending > 0) {
                sb.append(" (").append(a.money(pending)).append(" ainda pendentes)");
            } else {
                sb.append(" (tudo pago neste mês)");
            }
            sb.append("\n\n");
        }

        boolean anyInvoice = false;
        for (CreditCard c : cards) {
            long inv = currentInvoiceTotal(c);
            if (inv > 0) {
                if (!anyInvoice) {
                    sb.append("Faturas de cartão:\n");
                    anyInvoice = true;
                }
                sb.append("- ").append(c.name).append(": ").append(a.money(inv))
                        .append(", vence ").append(a.dateStr(currentInvoiceDue(c)))
                        .append('\n');
            }
        }
        if (anyInvoice) sb.append('\n');

        if (!budgets.isEmpty()) {
            sb.append("Orçamentos:\n");
            for (Map.Entry<String, Long> e : budgets.entrySet()) {
                long spent = budgetSpent(e.getKey());
                int pct = e.getValue() > 0 ? (int) (spent * 100 / e.getValue()) : 0;
                sb.append("- ").append(e.getKey()).append(": ")
                        .append(a.money(spent)).append(" de ")
                        .append(a.money(e.getValue())).append(" (").append(pct).append("%)");
                if (pct >= 100) sb.append(" — estourou");
                sb.append('\n');
            }
            sb.append('\n');
        }

        if (accounts.size() > 1) {
            sb.append("Contas:\n");
            for (Account ac : accounts) {
                sb.append("- ").append(ac.name).append(": ")
                        .append(a.money(accountBalance(ac.id))).append('\n');
            }
        }
        return sb.toString().trim();
    }

    // ---------- PIN de bloqueio ----------

    public boolean hasPin() {
        String hash = prefs().getString("pin_hash", "");
        return hash != null && !hash.isEmpty();
    }

    static String toHex(byte[] bytes) {
        return PinHash.toHex(bytes);
    }

    public boolean verifyPin(String pin) {
        if (!hasPin() || pin == null) return false;
        String stored = prefs().getString("pin_hash", "");
        String legacySalt = prefs().getString("pin_salt", "");
        boolean ok = PinHash.verify(stored, legacySalt, pin);
        if (ok && !PinHash.isCurrentFormat(stored)) {
            // Migra o hash antigo (SHA-256 rápido) para PBKDF2 sem
            // pedir nada ao usuário: o PIN certo acabou de ser provado.
            prefs().edit()
                    .putString("pin_hash", PinHash.create(pin))
                    .remove("pin_salt")
                    .apply();
        }
        return ok;
    }

    void storePin(String pin) {
        prefs().edit()
                .putString("pin_hash", PinHash.create(pin))
                .remove("pin_salt")
                .apply();
    }

    void clearPin() {
        prefs().edit().remove("pin_hash").remove("pin_salt").apply();
    }

    static boolean validPinFormat(String pin) {
        if (pin == null || pin.length() < 4 || pin.length() > 6) return false;
        for (int i = 0; i < pin.length(); i++) {
            if (!Character.isDigit(pin.charAt(i))) return false;
        }
        return true;
    }

    EditText pinField(LinearLayout parent, String hint) {
        EditText e = a.input(hint, true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        parent.addView(e, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    /** Definir, trocar ou remover o PIN (4 a 6 dígitos, PBKDF2 com salt). */
    public void setPinSheet() {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                final boolean exists = hasPin();
                sheetTitle(sheet, exists ? "Trocar o PIN" : "Bloquear com PIN",
                        "O app pede o PIN ao abrir. Ele fica guardado só como "
                                + "hash no aparelho, nunca em texto puro.");
                final EditText current;
                if (exists) {
                    fieldLabel(sheet, "PIN atual");
                    current = pinField(sheet, "PIN atual");
                    a.addSpace(sheet, 16);
                } else {
                    current = null;
                }
                fieldLabel(sheet, exists ? "Novo PIN (4 a 6 dígitos)" : "PIN (4 a 6 dígitos)");
                final EditText newPin = pinField(sheet, "Ex.: 1234");
                a.addSpace(sheet, 16);
                fieldLabel(sheet, "Repete o PIN");
                final EditText confirm = pinField(sheet, "De novo, para confirmar");
                a.addSpace(sheet, 22);
                sheetButton(sheet, exists ? "Trocar PIN" : "Ativar bloqueio", 0,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                if (exists && !verifyPin(current.getText().toString())) {
                                    a.snack("PIN atual incorreto");
                                    return;
                                }
                                String pin = newPin.getText().toString();
                                if (!validPinFormat(pin)) {
                                    a.snack("O PIN precisa ter de 4 a 6 dígitos");
                                    return;
                                }
                                if (!pin.equals(confirm.getText().toString())) {
                                    a.snack("Os dois PINs não batem");
                                    return;
                                }
                                storePin(pin);
                                a.closeSheet(new Runnable() {
                                    public void run() {
                                        a.onDataChanged();
                                        a.snack("Bloqueio com PIN ativado");
                                    }
                                });
                            }
                        });
                if (exists) {
                    a.addSpace(sheet, 4);
                    sheetButton(sheet, "Remover PIN", 2, new View.OnClickListener() {
                        public void onClick(View v) {
                            if (!verifyPin(current.getText().toString())) {
                                a.snack("PIN atual incorreto");
                                return;
                            }
                            clearPin();
                            a.closeSheet(new Runnable() {
                                public void run() {
                                    a.onDataChanged();
                                    a.snack("PIN removido");
                                }
                            });
                        }
                    });
                }
            }
        });
    }

    /**
     * Tela cheia de bloqueio com teclado numérico próprio.
     * O pai mostra esta view no lugar da casca e chama onUnlock ao acertar
     * o PIN (ou a biometria, no Android 9+). Sem limite de tentativas:
     * é um cadeado local contra olhares curiosos, não contra ataque físico.
     */
    public View lockScreen(final Runnable onUnlockRaw) {
        // PIN e biometria disputam: só o primeiro desbloqueio vale
        final boolean[] unlocked = {false};
        final Runnable onUnlock = new Runnable() {
            public void run() {
                if (unlocked[0]) return;
                unlocked[0] = true;
                if (onUnlockRaw != null) onUnlockRaw.run();
            }
        };
        LinearLayout root = a.col();
        root.setBackground(a.gradientPrimary(0));
        root.setGravity(Gravity.CENTER);
        root.setPadding(a.dp(32), a.dp(32), a.dp(32), a.dp(32));
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // v16: o Bibo guarda a porta, sonolento até o PIN certo
        MascotView badge = a.mascot(104, MascotView.SLEEPY);
        LinearLayout.LayoutParams badgeLp = a.lp(a.dp(104), a.dp(104));
        badgeLp.gravity = Gravity.CENTER_HORIZONTAL;
        badge.setLayoutParams(badgeLp);
        root.addView(badge);
        a.addSpace(root, 20);
        TextView title = a.tvW("Meu Bolso bloqueado", 24, Color.WHITE, 800);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        a.addSpace(root, 6);
        final TextView hint = a.tvW("Digite seu PIN para entrar",
                14.5f, Color.rgb(190, 220, 210), 500);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint);
        a.addSpace(root, 22);

        final StringBuilder entered = new StringBuilder();
        final LinearLayout dots = a.row();
        dots.setGravity(Gravity.CENTER);
        root.addView(dots, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final Runnable refreshDots = new Runnable() {
            public void run() {
                dots.removeAllViews();
                int n = Math.max(4, entered.length());
                for (int i = 0; i < n; i++) {
                    View dot = new View(a);
                    boolean filled = i < entered.length();
                    dot.setBackground(a.rounded(filled ? ACCENT
                            : Color.argb(70, 255, 255, 255), 999));
                    LinearLayout.LayoutParams p = a.lp(a.dp(14), a.dp(14));
                    p.setMargins(a.dp(7), 0, a.dp(7), 0);
                    dots.addView(dot, p);
                }
            }
        };
        refreshDots.run();
        a.addSpace(root, 30);

        final Runnable tryUnlock = new Runnable() {
            public void run() {
                if (entered.length() == 0) return;
                if (verifyPin(entered.toString())) {
                    entered.setLength(0);
                    if (onUnlock != null) onUnlock.run();
                } else if (entered.length() >= 4) {
                    hint.setText("PIN incorreto, tenta de novo");
                    badge.react(MascotView.WORRIED, 1600);
                    BiboSounds.play(a, a.prefs, BiboSounds.SAD);
                    hint.setTextColor(Color.rgb(255, 190, 170));
                    entered.setLength(0);
                    refreshDots.run();
                    dots.animate().translationX(a.dp(10)).setDuration(60)
                            .withEndAction(new Runnable() {
                                public void run() {
                                    dots.animate().translationX(0).setDuration(120).start();
                                }
                            }).start();
                }
            }
        };

        String[][] keys = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"Apagar", "0", "Entrar"}
        };
        for (String[] rowKeys : keys) {
            LinearLayout keyRow = a.row();
            keyRow.setGravity(Gravity.CENTER);
            for (final String key : rowKeys) {
                Button b = new Button(a);
                a.flatButton(b);
                b.setText(key);
                b.setAllCaps(false);
                boolean action = key.length() > 1;
                b.setTextSize(action ? 14.5f : 26);
                b.setTypeface(action ? a.fontSemi : a.fontBold);
                if ("Entrar".equals(key)) {
                    b.setTextColor(ON_ACCENT);
                    b.setBackground(a.rounded(ACCENT, 999));
                } else {
                    b.setTextColor(Color.WHITE);
                    b.setBackground(a.rounded(Color.argb(36, 255, 255, 255), 999));
                }
                LinearLayout.LayoutParams p = a.lp(a.dp(78), a.dp(78));
                p.setMargins(a.dp(7), a.dp(7), a.dp(7), a.dp(7));
                b.setLayoutParams(p);
                a.pressEffect(b);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if ("Apagar".equals(key)) {
                            if (entered.length() > 0) {
                                entered.deleteCharAt(entered.length() - 1);
                                refreshDots.run();
                            }
                        } else if ("Entrar".equals(key)) {
                            if (entered.length() < 4) {
                                hint.setText("O PIN tem de 4 a 6 dígitos");
                                return;
                            }
                            tryUnlock.run();
                        } else {
                            if (entered.length() >= 6) return;
                            entered.append(key);
                            hint.setText("Digite seu PIN para entrar");
                            hint.setTextColor(Color.rgb(190, 220, 210));
                            refreshDots.run();
                            // acerta sozinho ao completar o PIN, sem precisar do Entrar
                            if (entered.length() >= 4 && verifyPin(entered.toString())) {
                                entered.setLength(0);
                                if (onUnlock != null) onUnlock.run();
                            } else if (entered.length() == 6) {
                                tryUnlock.run();
                            }
                        }
                    }
                });
                keyRow.addView(b);
            }
            root.addView(keyRow);
        }

        if (Build.VERSION.SDK_INT >= 28) {
            a.addSpace(root, 18);
            TextView bio = a.tvW("Usar biometria", 15, ACCENT, 700);
            bio.setGravity(Gravity.CENTER);
            bio.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
            a.pressEffect(bio);
            bio.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { promptBiometric(onUnlock, hint); }
            });
            root.addView(bio);
            // tenta a biometria sozinho ao abrir; o PIN continua disponível
            root.post(new Runnable() {
                public void run() {
                    if (!unlocked[0]) promptBiometric(onUnlock, hint);
                }
            });
        }
        return root;
    }

    void promptBiometric(Runnable onUnlock, TextView hint) {
        if (Build.VERSION.SDK_INT < 28) return;
        try {
            BioPrompt.show(a, onUnlock, hint);
        } catch (Throwable ignored) {
            // sem biometria utilizável: o teclado de PIN continua na tela
        }
    }

    /** Biometria do sistema (Android 9+), isolada para não carregar em aparelhos antigos. */
    @TargetApi(28)
    static class BioPrompt {
        static void show(final MainActivity a, final Runnable onUnlock,
                         final TextView hint) {
            android.hardware.biometrics.BiometricPrompt prompt =
                    new android.hardware.biometrics.BiometricPrompt.Builder(a)
                            .setTitle("Desbloquear o Meu Bolso")
                            .setSubtitle("Confirma que é você para ver seus números")
                            .setNegativeButton("Usar PIN", a.getMainExecutor(),
                                    new android.content.DialogInterface.OnClickListener() {
                                        public void onClick(
                                                android.content.DialogInterface d, int w) {
                                            // volta para o teclado de PIN, sem mensagem
                                        }
                                    })
                            .build();
            prompt.authenticate(new android.os.CancellationSignal(),
                    a.getMainExecutor(),
                    new android.hardware.biometrics.BiometricPrompt
                            .AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                android.hardware.biometrics.BiometricPrompt
                                        .AuthenticationResult result) {
                            if (onUnlock != null) onUnlock.run();
                        }

                        @Override
                        public void onAuthenticationError(int code, CharSequence msg) {
                            // cancelado ou sem biometria cadastrada: PIN resolve
                            if (hint != null && code != 10 && code != 13) {
                                hint.setText("Biometria não rolou, usa o PIN");
                            }
                        }
                    });
        }
    }

    // ---------- assistente ----------

    /**
     * Respostas do domínio novo (cartão, orçamento, projeção, contas,
     * parcelas) com números reais. Retorna null se a pergunta não é daqui,
     * para o assistente seguir o fluxo normal dele.
     */
    public String featureAnswer(String q, String normIn) {
        String norm = normIn != null && !normIn.isEmpty() ? normIn : normalize(q);
        if (norm.isEmpty()) return null;

        boolean asksCard = !norm.contains("orcamento")
                && !norm.contains("limite de gasto")
                && (norm.contains("fatura") || norm.contains("limite")
                || (norm.contains("cartao") && (norm.contains("devo")
                        || norm.contains("quanto") || norm.contains("vence")
                        || norm.contains("vencimento") || norm.contains("pagar")
                        || norm.contains("aberta") || norm.contains("aberto"))));
        if (asksCard) return cardAnswer(norm);

        if (norm.contains("parcela")) return installmentsAnswer();

        if (norm.contains("orcamento") || norm.contains("teto de gasto")
                || norm.contains("limite de gasto")) {
            return budgetAnswer(norm);
        }
        // "quanto falta no mercado" / "estourei o lazer" com orçamento definido
        if (norm.contains("falta") || norm.contains("rest") || norm.contains("sobr")
                || norm.contains("estour") || norm.contains("passou do")
                || norm.contains("posso gastar")) {
            String cat = budgetCategoryMentioned(norm);
            if (cat != null) return budgetAnswerFor(cat);
        }

        if (norm.contains("projecao") || norm.contains("fluxo de caixa")
                || norm.contains("proximos meses") || norm.contains("daqui a")
                || norm.contains("como vou estar") || norm.contains("vai sobrar")) {
            return projectionAnswer();
        }

        boolean asksAccounts = norm.contains("poupanca") || norm.contains("carteira")
                || norm.contains("minhas contas")
                || norm.contains("contas que tenho")
                || (norm.contains("saldo") && norm.contains("conta"))
                || (norm.contains("quanto") && norm.contains("conta")
                        && !norm.contains("conta de luz") && !norm.contains("conta de agua"));
        if (!asksAccounts) {
            // nome de uma conta citado junto de saldo/quanto
            for (Account ac : accounts) {
                String nameNorm = normalize(ac.name);
                if (nameNorm.length() > 2 && norm.contains(nameNorm)
                        && (norm.contains("saldo") || norm.contains("quanto"))) {
                    return "Na conta " + ac.name + " você tem "
                            + a.money(accountBalance(ac.id)) + " agora.";
                }
            }
        }
        if (asksAccounts) return accountsAnswer();

        return null;
    }

    String cardAnswer(String norm) {
        if (cards.isEmpty()) {
            return "Você ainda não tem cartão cadastrado aqui. Dá para cadastrar em "
                    + "Perfil, Contas e cartões, Cartões de crédito — aí eu acompanho "
                    + "fatura, limite e parcelas para você.";
        }
        StringBuilder sb = new StringBuilder();
        for (CreditCard c : cards) {
            long inv = currentInvoiceTotal(c);
            long avail = cardAvailable(c);
            if (sb.length() > 0) sb.append(cards.size() > 1 ? "\n- " : "\n\n");
            else if (cards.size() > 1) sb.append("Teus cartões estão assim:\n- ");
            if (norm.contains("limite") && !norm.contains("fatura")) {
                sb.append("No **").append(c.name).append("** você tem ")
                        .append(a.money(avail)).append(" de limite disponível, de ")
                        .append(a.money(c.limitCents)).append(" no total");
                if (inv > 0) {
                    sb.append(". A fatura atual é de ").append(a.money(inv))
                            .append(", vence ").append(a.dateStr(currentInvoiceDue(c)));
                }
                sb.append('.');
            } else if (inv > 0) {
                sb.append("A fatura do **").append(c.name).append("** está em ")
                        .append(a.money(inv)).append(", vence ")
                        .append(a.dateStr(currentInvoiceDue(c)))
                        .append(". Limite disponível: ").append(a.money(avail))
                        .append(" de ").append(a.money(c.limitCents)).append('.');
            } else {
                sb.append("O **").append(c.name).append("** está sem fatura aberta. ")
                        .append("Limite disponível: ").append(a.money(avail))
                        .append(" de ").append(a.money(c.limitCents))
                        .append(", fecha dia ").append(c.closingDay).append('.');
            }
        }
        return sb.toString();
    }

    String installmentsAnswer() {
        List<Installment> open = new ArrayList<Installment>();
        long total = 0;
        for (Installment in : installments) {
            if (!in.paid) {
                open.add(in);
                total += in.cents;
            }
        }
        if (open.isEmpty()) {
            return cards.isEmpty()
                    ? "Nenhuma parcela por aqui — você ainda não tem cartão cadastrado no app."
                    : "Nenhuma parcela aberta. Seus cartões estão zerados de parcelas.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Você tem ").append(open.size())
                .append(open.size() == 1 ? " parcela aberta" : " parcelas abertas")
                .append(", somando ").append(a.money(total))
                .append(". As próximas são estas:");
        int shown = Math.min(4, open.size());
        for (int i = 0; i < shown; i++) {
            Installment in = open.get(i);
            sb.append("\n- **").append(in.desc).append("** — ")
              .append(a.money(in.cents))
              .append(" em ").append(a.dateStr(in.dueTs));
        }
        if (open.size() > shown) {
            sb.append("\n\n*E mais ").append(open.size() - shown)
              .append(" depois dessas.*");
        }
        return sb.toString();
    }

    String budgetCategoryMentioned(String norm) {
        for (String cat : budgets.keySet()) {
            String catNorm = normalize(cat);
            String leaf = catNorm.contains("/")
                    ? catNorm.substring(catNorm.lastIndexOf('/') + 1) : catNorm;
            if (norm.contains(catNorm) || (leaf.length() > 2 && norm.contains(leaf))) {
                return cat;
            }
        }
        return null;
    }

    String budgetAnswer(String norm) {
        String cat = budgetCategoryMentioned(norm);
        if (cat != null) return budgetAnswerFor(cat);
        // categoria citada sem orçamento definido
        for (String c : expenseCategories()) {
            String cNorm = normalize(c);
            String leaf = cNorm.contains("/")
                    ? cNorm.substring(cNorm.lastIndexOf('/') + 1) : cNorm;
            if (leaf.length() > 2 && norm.contains(leaf)) {
                return "Você não tem orçamento para " + c + " ainda. Neste mês já foram "
                        + a.money(budgetSpent(c)) + " nessa categoria. Dá para definir "
                        + "um teto em Perfil, Contas e cartões, Orçamentos.";
            }
        }
        if (budgets.isEmpty()) {
            return "Você ainda não definiu orçamento por categoria. Em Perfil, Contas "
                    + "e cartões, Orçamentos, dá para pôr um teto mensal — por exemplo "
                    + "Mercado até R$ 800 — e eu aviso quando passar de 80%.";
        }
        StringBuilder sb = new StringBuilder("Teus orçamentos deste mês estão assim:");
        for (Map.Entry<String, Long> e : budgets.entrySet()) {
            long spent = budgetSpent(e.getKey());
            int pct = e.getValue() > 0 ? (int) (spent * 100 / e.getValue()) : 0;
            long rest = e.getValue() - spent;
            sb.append("\n- **").append(e.getKey()).append("** — ")
              .append(a.money(spent)).append(" de ").append(a.money(e.getValue()))
              .append(" (").append(pct).append("%), ")
              .append(rest >= 0 ? "restam " + a.money(rest)
                                : "passou " + a.money(-rest));
        }
        return sb.toString();
    }

    String budgetAnswerFor(String cat) {
        Long limit = budgets.get(cat);
        if (limit == null) return null;
        long spent = budgetSpent(cat);
        int pct = limit > 0 ? (int) (spent * 100 / limit) : 0;
        if (spent >= limit) {
            return "O orçamento de " + cat + " estourou: " + a.money(spent)
                    + " de " + a.money(limit) + " neste mês (" + pct + "%), "
                    + a.money(spent - limit) + " acima do teto.";
        }
        return "No orçamento de " + cat + " você usou " + a.money(spent)
                + " de " + a.money(limit) + " (" + pct + "%). Faltam "
                + a.money(limit - spent) + " para o teto deste mês.";
    }

    String projectionAnswer() {
        Projection pr = projection();
        StringBuilder sb = new StringBuilder();
        sb.append("Projetei com entrada média de ").append(a.money(pr.avgIncome))
                .append(pr.incomeFromHistory ? " (últimos 3 meses)" : " (mês atual)")
                .append(", fixos de ").append(a.money(pr.fixedMonthly))
                .append(" por mês e as parcelas abertas:");
        for (int i = 0; i < pr.months.size(); i++) {
            long[] m = pr.months.get(i);
            sb.append("\n- **").append(monthShortLabel(m[0])).append("** — ")
              .append(a.money(m[2]));
        }
        sb.append("\n\n*Isso não conta os gastos variáveis do dia a dia, então é um teto otimista.*");
        return sb.toString();
    }

    String accountsAnswer() {
        if (accounts.size() == 1) {
            Account ac = accounts.get(0);
            return "Você tem uma conta só aqui, a " + ac.name + ", com "
                    + a.money(accountBalance(ac.id)) + ". Dá para criar outras "
                    + "(banco, poupança, carteira) em Perfil, Contas e cartões, Contas.";
        }
        StringBuilder sb = new StringBuilder("Tuas contas agora estão assim:");
        long total = 0;
        for (int i = 0; i < accounts.size(); i++) {
            Account ac = accounts.get(i);
            long bal = accountBalance(ac.id);
            total += bal;
            sb.append("\n- **").append(ac.name).append("** — ").append(a.money(bal));
        }
        sb.append("\n\nSomando tudo, são ").append(a.money(total)).append('.');
        return sb.toString();
    }

    // ---------- seções para home, perfil e estatísticas ----------

    /**
     * Seção compacta da home: contas (se houver mais de uma), fatura próxima
     * e orçamento estourado ou perto do teto. Retorna null se não há nada
     * para mostrar. Já inclui o espaçamento final no ritmo da home.
     */
    public View homeSection() {
        boolean showAccounts = accounts.size() > 1;
        CreditCard nextCard = null;
        long nextInvoice = 0;
        long nextDue = Long.MAX_VALUE;
        for (CreditCard c : cards) {
            long inv = currentInvoiceTotal(c);
            if (inv > 0 && currentInvoiceDue(c) < nextDue) {
                nextCard = c;
                nextInvoice = inv;
                nextDue = currentInvoiceDue(c);
            }
        }
        String alertCat = null;
        int alertPct = 0;
        for (Map.Entry<String, Long> e : budgets.entrySet()) {
            long spent = budgetSpent(e.getKey());
            int pct = e.getValue() > 0 ? (int) (spent * 100 / e.getValue()) : 0;
            if (pct >= 80 && pct > alertPct) {
                alertCat = e.getKey();
                alertPct = pct;
            }
        }
        if (!showAccounts && nextCard == null && alertCat == null) return null;

        LinearLayout wrap = a.col();
        wrap.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout head = a.row();
        head.addView(a.sectionHeading("Contas e cartões"), a.weightLp());
        TextView seeAll = a.tvW("Ver tudo", 13.5f, PRIMARY, 700);
        seeAll.setPadding(a.dp(8), a.dp(6), 0, a.dp(6));
        a.pressEffect(seeAll);
        seeAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openAccounts(); }
        });
        head.addView(seeAll);
        wrap.addView(head);
        a.addSpace(wrap, 12);

        LinearLayout list = a.flatGroup();
        boolean first = true;
        if (showAccounts) {
            for (final Account ac : accounts) {
                if (!first) list.addView(insetDivider());
                first = false;
                long bal = accountBalance(ac.id);
                String[] parts = accountTitleParts(ac.name);
                LinearLayout r = compactRow(accountTypeIcon(ac.type), MINT_SOFT, PRIMARY,
                        parts[0], accountTypeLabel(ac.type)
                                + (parts[1].isEmpty() ? "" : " " + parts[1])
                                + (ac.id.equals(activeAccountId()) ? " • ativa" : ""),
                        a.money(bal), bal < 0 ? RED : INK, true);
                a.pressEffect(r);
                r.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openAccounts(); }
                });
                list.addView(r);
            }
        }
        if (nextCard != null) {
            if (!first) list.addView(insetDivider());
            first = false;
            final CreditCard card = nextCard;
            LinearLayout r = compactRow(R.drawable.ic_receipt, MINT_SOFT, PRIMARY,
                    "Fatura do " + card.name, "Vence " + a.dateStr(nextDue),
                    a.money(nextInvoice), INK);
            a.pressEffect(r);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openCardDetail(card.id); }
            });
            list.addView(r);
        }
        if (alertCat != null) {
            if (!first) list.addView(insetDivider());
            long limit = budgets.get(alertCat);
            long spent = budgetSpent(alertCat);
            LinearLayout r = compactRow(categoryIcon(alertCat),
                    alertPct >= 100 ? RED_SOFT : MINT_SOFT,
                    alertPct >= 100 ? RED : PRIMARY,
                    "Orçamento de " + alertCat,
                    alertPct >= 100
                            ? "Estourou por " + a.money(spent - limit)
                            : "Em " + alertPct + "% do teto do mês",
                    a.money(spent) + " / " + a.money(limit),
                    alertPct >= 100 ? RED : INK);
            a.pressEffect(r);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openBudgets(); }
            });
            list.addView(r);
        }
        wrap.addView(list);
        a.addSpace(wrap, 34);
        return wrap;
    }

    /** Seções do perfil: "Contas e cartões" e "Ferramentas". */
    public View profileSection() {
        LinearLayout wrap = a.col();
        wrap.setLayoutParams(a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        wrap.addView(a.sectionTitle("Contas e cartões"));
        LinearLayout card = a.sectionCard();
        long total = 0;
        for (Account ac : accounts) total += accountBalance(ac.id);
        addToolRow(card, R.drawable.ic_wallet, "Contas",
                accounts.size() == 1
                        ? "Conta " + accounts.get(0).name + " • " + a.money(total)
                        : accounts.size() + " contas • " + a.money(total) + " no total",
                new View.OnClickListener() {
                    public void onClick(View v) { openAccounts(); }
                }, true);
        String cardSub;
        if (cards.isEmpty()) {
            cardSub = "Acompanhe limite, fatura e parcelas";
        } else {
            long inv = 0;
            for (CreditCard c : cards) inv += currentInvoiceTotal(c);
            cardSub = cards.size() + (cards.size() == 1 ? " cartão" : " cartões")
                    + (inv > 0 ? " • fatura de " + a.money(inv) : " • sem fatura aberta");
        }
        addToolRow(card, R.drawable.ic_receipt, "Cartões de crédito", cardSub,
                new View.OnClickListener() {
                    public void onClick(View v) { openCards(); }
                }, false);
        String budgetSub = budgets.isEmpty()
                ? "Teto mensal por categoria, com alerta em 80%"
                : budgets.size() + (budgets.size() == 1
                        ? " orçamento definido" : " orçamentos definidos");
        addToolRow(card, R.drawable.ic_target, "Orçamentos", budgetSub,
                new View.OnClickListener() {
                    public void onClick(View v) { openBudgets(); }
                }, false);
        addToolRow(card, R.drawable.ic_grid, "Categorias",
                customCategories.isEmpty()
                        ? "Crie as suas, com subcategoria"
                        : customCategories.size()
                                + (customCategories.size() == 1
                                        ? " categoria sua" : " categorias suas"),
                new View.OnClickListener() {
                    public void onClick(View v) { openCategories(); }
                }, false);
        wrap.addView(card);

        wrap.addView(a.sectionTitle("Open Finance"));
        LinearLayout openFinanceCard = a.sectionCard();
        addToolRow(openFinanceCard, R.drawable.ic_layers, "Pluggy Passport pessoal",
                OpenFinance.anyConfigured(prefs())
                        ? "Configurado • sincronize quando quiser, somente leitura"
                        : "Conecte seus bancos, um Passport para cada pessoa",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        new OpenFinance(a, BolsoFeatures.this).openPanel();
                    }
                }, true);
        wrap.addView(openFinanceCard);

        wrap.addView(a.sectionTitle("Categorização"));
        LinearLayout catCard = a.sectionCard();
        addToolRow(catCard, R.drawable.ic_spark, "Categorias aprendidas",
                catLearning.isEmpty()
                        ? "Recategorize um lançamento no Extrato e eu aprendo aqui"
                        : catLearning.size()
                                + (catLearning.size() == 1
                                        ? " associação aprendida neste aparelho"
                                        : " associações aprendidas neste aparelho"),
                new View.OnClickListener() {
                    public void onClick(View v) { openCatLearning(); }
                }, true);
        wrap.addView(catCard);

        wrap.addView(a.sectionTitle("Ferramentas"));
        LinearLayout tools = a.sectionCard();
        addToolRow(tools, R.drawable.ic_list, "Buscar no extrato",
                "Texto, valor, período, pessoa e conta",
                new View.OnClickListener() {
                    public void onClick(View v) { openSearch(); }
                }, true);
        addToolRow(tools, R.drawable.ic_chart, "Projeção de 6 meses",
                "Saldo futuro com entrada média, fixos e parcelas",
                new View.OnClickListener() {
                    public void onClick(View v) { openCashflow(); }
                }, false);
        addToolRow(tools, R.drawable.ic_layers, "Exportar e backup",
                "CSV, backup JSON, restaurar e relatório do mês",
                new View.OnClickListener() {
                    public void onClick(View v) { openDataTools(); }
                }, false);
        addToolRow(tools, R.drawable.ic_receipt, "Integração com o Meu Caixa",
                caixaLinked
                        ? "Ligado • " + (caixaDetailed ? "detalhado" : "resumido")
                                + " • lança o fechamento da loja sozinho"
                        : "Lance o fechamento da loja automaticamente, sem copiar e colar",
                new View.OnClickListener() {
                    public void onClick(View v) { openCaixaIntegration(); }
                }, false);
        addToolRow(tools, R.drawable.ic_lock, "Bloqueio com PIN",
                hasPin() ? "Ativado • toque para trocar ou remover"
                        : "Pede PIN (e biometria) ao abrir o app",
                new View.OnClickListener() {
                    public void onClick(View v) { setPinSheet(); }
                }, false);
        wrap.addView(tools);
        return wrap;
    }


    // ---------- categorização aprendida ----------

    /**
     * Associações que a pessoa ensinou recategorizando lançamentos.
     * Ficam só neste aparelho, separadas por perfil; tocar numa linha
     * permite trocar categoria, modo (aplicar sozinho ou só sugerir)
     * e remover o aprendizado.
     */
    public void openCatLearning() {
        LinearLayout body = openPanel("Categorias aprendidas",
                "Quando você recategoriza um lançamento e manda lembrar, "
                        + "o destinatário fica guardado aqui, só neste aparelho.");
        if (catLearning.isEmpty()) {
            body.addView(a.emptyState(R.drawable.ic_spark,
                    "Nada aprendido ainda",
                    "No Extrato, toque num lançamento, troque a categoria "
                            + "e escolha lembrar deste destinatário. "
                            + "Da próxima vez eu já categorizo sozinho "
                            + "ou sugiro, do jeito que você preferir."));
            return;
        }
        LinearLayout card = a.sectionCard();
        boolean first = true;
        for (final Categorizer.Association assoc : catLearning) {
            if (!first) {
                View d = a.divider();
                LinearLayout.LayoutParams dpLp = a.lp(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.dp(1));
                dpLp.setMargins(a.dp(66), 0, a.dp(12), 0);
                d.setLayoutParams(dpLp);
                card.addView(d);
            }
            first = false;
            Profile owner = a.profileById(assoc.profileId);
            String sub = assoc.cat
                    + (assoc.auto ? " • aplica sozinho" : " • só sugere")
                    + (assoc.income ? " • entradas" : " • gastos")
                    + (owner != null && a.profiles.size() > 1
                            ? " • " + owner.name : "");
            LinearLayout r = a.listRow(categoryIcon(assoc.cat),
                    assoc.label == null || assoc.label.isEmpty()
                            ? Categorizer.labelOf(assoc.key) : assoc.label,
                    sub, PRIMARY);
            r.addView(a.icon(R.drawable.ic_chevron_right, 20, MUTED));
            a.pressEffect(r);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editAssociationSheet(assoc); }
            });
            card.addView(r);
        }
        body.addView(card);
        a.addSpace(body, 16);
        TextView note = a.tvW("Remover uma associação não muda os lançamentos "
                + "que já foram categorizados; ela só para de valer "
                + "para as próximas sincronizações.", 13, MUTED, 500);
        note.setLineSpacing(a.dp(3), 1f);
        body.addView(note);
    }

    void editAssociationSheet(final Categorizer.Association assoc) {
        a.openSheet(new MainActivity.SheetBuilder() {
            public void build(LinearLayout sheet) {
                String label = assoc.label == null || assoc.label.isEmpty()
                        ? Categorizer.labelOf(assoc.key) : assoc.label;
                sheetTitle(sheet, label,
                        (assoc.income ? "Entradas" : "Gastos")
                                + " deste destinatário");
                fieldLabel(sheet, "Categoria");
                final String[] cat = {assoc.cat};
                List<String> editCats = allCategories();
                if (!editCats.contains("Movimentação interna")) {
                    editCats.add("Movimentação interna");
                }
                sheet.addView(categoryChipRow(editCats, cat, null));
                a.addSpace(sheet, 18);
                fieldLabel(sheet, "Nas próximas vezes");
                final String[] mode = {assoc.auto ? "auto" : "suggest"};
                List<String[]> opts = new ArrayList<String[]>();
                opts.add(new String[]{"auto", "Aplicar sozinho"});
                opts.add(new String[]{"suggest", "Só sugerir"});
                sheet.addView(chipRow(opts, mode, null));
                a.addSpace(sheet, 22);
                sheetButton(sheet, "Salvar", 0, new View.OnClickListener() {
                    public void onClick(View v) {
                        assoc.setCat(cat[0]);
                        assoc.auto = "auto".equals(mode[0]);
                        assoc.updatedTs = System.currentTimeMillis();
                        ensureCategoryExists(assoc.cat);
                        int changed = a.applyAssociationToExisting(assoc, true);
                        save();
                        a.save();
                        a.onDataChanged();
                        a.closeSheet(new Runnable() {
                            public void run() {
                                a.snack(changed > 0
                                        ? "Associação atualizada e aplicada em "
                                                + changed + " lançamentos"
                                        : "Associação atualizada");
                                openCatLearning();
                            }
                        });
                    }
                });
                a.addSpace(sheet, 4);
                sheetButton(sheet, "Remover aprendizado", 3,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                catLearning.remove(assoc);
                                save();
                                a.closeSheet(new Runnable() {
                                    public void run() {
                                        a.snack("Aprendizado removido");
                                        a.dirty.add(TabKind.PROFILE);
                                        openCatLearning();
                                    }
                                });
                            }
                        });
                a.addSpace(sheet, 4);
                sheetButton(sheet, "Cancelar", 2, new View.OnClickListener() {
                    public void onClick(View v) { a.closeSheet(null); }
                });
            }
        });
    }

    void ensureCategoryExists(String cat) {
        if (cat == null || cat.isEmpty()) return;
        if (!allCategories().contains(cat)) customCategories.add(cat);
    }

    // ---------- integração com o Meu Caixa ----------

    /** Configuração efetiva: destino padrão é perfil e conta ativos. */
    public CaixaImport.Config caixaConfig() {
        CaixaImport.Config cfg = new CaixaImport.Config();
        cfg.linked = caixaLinked;
        cfg.auto = caixaAuto;
        cfg.detailed = caixaDetailed;
        cfg.separateByStore = caixaSeparateStore;
        cfg.profileId = a.profileById(caixaProfileId) != null
                ? caixaProfileId : a.activeProfileId;
        cfg.accountId = accountById(caixaAccountId) != null
                ? caixaAccountId : activeAccountId();
        return cfg;
    }

    public void openCaixaIntegration() {
        LinearLayout body = openPanel("Integração com o Meu Caixa",
                "Um clique no Caixa e o fechamento da loja cai aqui, "
                        + "lançado sozinho, separado por loja.");
        LinearLayout card = a.sectionCard();

        LinearLayout statusRow = a.listRow(R.drawable.ic_receipt,
                caixaLinked ? "Meu Caixa ligado" : "Meu Caixa ainda não ligado",
                caixaLinked
                        ? "O fechamento enviado do Caixa lança automaticamente, "
                                + "sem confirmação a cada envio."
                        : "Na primeira vez que enviar um fechamento do Caixa, "
                                + "o Bolso pede para ligar. Depois, nunca mais pergunta.",
                PRIMARY);
        card.addView(statusRow);
        card.addView(insetDivider());

        card.addView(caixaToggleRow(R.drawable.ic_check, "Lançamento automático",
                "Desligado, o fechamento não entra até você ligar de novo.",
                caixaAuto, new OnToggleListener() {
                    public void onToggle(boolean checked) {
                        caixaAuto = checked;
                        save();
                        a.snack(checked ? "Lançamento automático ligado"
                                : "Lançamento automático desligado");
                    }
                }));
        card.addView(insetDivider());
        card.addView(caixaToggleRow(R.drawable.ic_grid, "Separar por loja",
                "Categoria com o nome da loja na frente, uma para cada loja.",
                caixaSeparateStore, new OnToggleListener() {
                    public void onToggle(boolean checked) {
                        caixaSeparateStore = checked;
                        save();
                    }
                }));
        body.addView(card);
        a.addSpace(body, 22);

        body.addView(a.eyebrow("Modo de lançamento", MUTED));
        a.addSpace(body, 8);
        final String[] modeSel = {caixaDetailed ? "detalhado" : "resumido"};
        List<String[]> modeOpts = new ArrayList<String[]>();
        modeOpts.add(new String[]{"detalhado", "Detalhado"});
        modeOpts.add(new String[]{"resumido", "Resumido"});
        body.addView(chipRow(modeOpts, modeSel, new OnPick() {
            public void onPick(String id) {
                caixaDetailed = "detalhado".equals(id);
                save();
            }
        }));
        a.addSpace(body, 8);
        TextView modeNote = a.tvW(caixaDetailed
                ? "Detalhado: vendas por forma de pagamento, custo da mercadoria, "
                        + "despesas, taxas e imposto estimado, cada um na sua categoria."
                : "Resumido: um lançamento só, o lucro realizado do período.",
                13, MUTED, 500);
        modeNote.setLineSpacing(a.dp(3), 1f);
        body.addView(modeNote);
        a.addSpace(body, 22);

        body.addView(a.eyebrow("Perfil de destino", MUTED));
        a.addSpace(body, 8);
        final String[] profileSel = {caixaConfig().profileId};
        List<String[]> profileOpts = new ArrayList<String[]>();
        for (Profile pr : a.profiles) {
            profileOpts.add(new String[]{pr.id, pr.name});
        }
        body.addView(chipRow(profileOpts, profileSel, new OnPick() {
            public void onPick(String id) {
                caixaProfileId = id;
                save();
            }
        }));
        a.addSpace(body, 22);

        body.addView(a.eyebrow("Conta de destino", MUTED));
        a.addSpace(body, 8);
        final String[] accountSel = {caixaConfig().accountId};
        List<String[]> accountOpts = new ArrayList<String[]>();
        for (Account ac : accounts) accountOpts.add(new String[]{ac.id, ac.name});
        body.addView(chipRow(accountOpts, accountSel, new OnPick() {
            public void onPick(String id) {
                caixaAccountId = id;
                save();
            }
        }));
        a.addSpace(body, 22);

        TextView note = a.tvW("Reenviar o mesmo fechamento não duplica: "
                + "se os valores mudaram, os lançamentos daquele fechamento "
                + "são atualizados. Mudar estas opções vale para os próximos "
                + "envios, sem apagar os anteriores.", 13, MUTED, 500);
        note.setLineSpacing(a.dp(3), 1f);
        body.addView(note);

        if (caixaLinked) {
            a.addSpace(body, 22);
            Button unlink = a.bigButton("Desligar o Meu Caixa", 2);
            unlink.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    caixaLinked = false;
                    save();
                    a.dirty.add(TabKind.PROFILE);
                    a.closeOverlay();
                    a.snack("Meu Caixa desligado. Os lançamentos ficam como estão.");
                }
            });
            body.addView(unlink, a.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    LinearLayout caixaToggleRow(int iconRes, String title, String sub,
                                boolean initial,
                                final OnToggleListener listener) {
        LinearLayout r = a.listRow(iconRes, title, sub, PRIMARY);
        final BolsoToggle toggle = new BolsoToggle(a, initial);
        toggle.listener = listener;
        r.addView(toggle);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggle.setChecked(!toggle.checked, true); }
        });
        return r;
    }

    /** Orçamentos do mês + projeção resumida, para o fim das estatísticas. */
    public void statsSection(LinearLayout parent) {
        if (parent == null) return;
        a.addSpace(parent, 34);
        LinearLayout head = a.row();
        head.addView(a.sectionHeading("Orçamentos do mês"), a.weightLp());
        TextView seeAll = a.tvW(budgets.isEmpty() ? "Definir" : "Ver todos",
                13.5f, PRIMARY, 700);
        seeAll.setPadding(a.dp(8), a.dp(6), 0, a.dp(6));
        a.pressEffect(seeAll);
        seeAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openBudgets(); }
        });
        head.addView(seeAll);
        parent.addView(head);
        a.addSpace(parent, 12);
        if (budgets.isEmpty()) {
            parent.addView(a.tvW("Nenhum teto definido. Um orçamento por categoria "
                    + "ajuda a segurar o gasto antes de estourar.", 13.5f, MUTED, 500));
        } else {
            LinearLayout list = a.flatGroup();
            boolean first = true;
            for (Map.Entry<String, Long> e : budgets.entrySet()) {
                if (!first) list.addView(insetDivider());
                first = false;
                list.addView(budgetRow(e.getKey(), e.getValue(), true));
            }
            parent.addView(list);
        }

        a.addSpace(parent, 34);
        LinearLayout projHead = a.row();
        projHead.addView(a.sectionHeading("Projeção"), a.weightLp());
        TextView projAll = a.tvW("Ver 6 meses", 13.5f, PRIMARY, 700);
        projAll.setPadding(a.dp(8), a.dp(6), 0, a.dp(6));
        a.pressEffect(projAll);
        projAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openCashflow(); }
        });
        projHead.addView(projAll);
        parent.addView(projHead);
        a.addSpace(parent, 12);
        Projection pr = projection();
        LinearLayout projList = a.flatGroup();
        for (int i = 0; i < Math.min(3, pr.months.size()); i++) {
            long[] m = pr.months.get(i);
            if (i > 0) projList.addView(insetDivider());
            projList.addView(compactRow(R.drawable.ic_chart, MINT_SOFT, PRIMARY,
                    capitalize(monthShortLabel(m[0])),
                    m[1] > 0 ? "parcelas " + a.money(m[1])
                            : "sem parcelas",
                    a.money(m[2]), m[2] < 0 ? RED : INK));
        }
        parent.addView(projList);
    }
}
