package br.com.fernandothedev.exemplo;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Integração Meu Caixa -> Meu Bolso: lógica pura de importação.
 *
 * Recebe os extras do Intent de fechamento (schema 1 e 2), valida,
 * monta os lançamentos (detalhado ou resumido, separados por loja) e
 * decide a sincronização sem duplicar: reenviar o mesmo fechamento
 * atualiza as linhas geradas daquele summary_id em vez de criar de
 * novo. Sem dependência de Android para poder testar headless; a
 * MainActivity só adapta Bundle -> Map e aplica o resultado nos Tx.
 */
public final class CaixaImport {

    private CaixaImport() { }

    public static final String ACTION = "br.com.fernandothedev.meucaixa.ENVIAR_RESUMO";
    public static final String CAIXA_PACKAGE = "br.com.fernandothedev.meucaixa";
    public static final String KIND = "meu_caixa";

    private static final Locale PT = new Locale("pt", "BR");
    private static final long MAX_CENTS = 1000000000000L; // R$ 10 bilhões, teto de sanidade
    private static final String[] PAYMENTS = {"dinheiro", "pix", "cartao", "fiado"};

    /** Fechamento validado, pronto para virar lançamento. */
    public static class Summary {
        public int schema;
        public String summaryId;
        public long storeId;
        public String storeName;
        public String kind;        // venda | dia | mes
        public String periodLabel; // legível, para a tela de sucesso
        public long periodStart;
        public long periodEnd;
        public int salesCount;
        public int itemsCount;     // -1 quando o schema não traz
        public long grossCents;
        public long discountCents;
        public long netSalesCents;
        public long cogsCents;
        public long expensesCents;
        public long fixedExpensesCents;   // -1 quando não vem
        public long oneOffExpensesCents;  // -1 quando não vem
        public long paymentFeesCents;
        public long estimatedTaxCents;
        public long realizedNetCents;     // vendas - custo - despesas - taxas - imposto
        public long projectedNetCents;    // só informação, nunca vira lançamento
        public Map<String, Long> breakdown = new LinkedHashMap<String, Long>();
    }

    /** Um lançamento desejado no Bolso. */
    public static class Line {
        public String key;       // pix, dinheiro, cartao, fiado, cogs, expenses, fees, tax, resultado
        public String refId;     // summary_id + ":" + key
        public boolean income;
        public long cents;
        public String desc;
        public String cat;
        public long ts;
        public String tags;
    }

    /** Lançamento já existente no Bolso, na forma mínima para sincronizar. */
    public static class Existing {
        public long txId;
        public String kind;
        public String refId;
        public boolean income;
        public long cents;
        public String desc;
        public String cat;
        public long ts;
        public String profileId;
        public String accountId;
        public String tags;
    }

    /** Configuração da integração escolhida no Bolso. */
    public static class Config {
        public boolean linked;
        public boolean auto = true;
        public boolean detailed = true;
        public boolean separateByStore = true;
        public String profileId = "";
        public String accountId = "";
    }

    /** Resultado da sincronização: o que criar, atualizar e remover. */
    public static class Plan {
        public List<Line> create = new ArrayList<Line>();
        public List<Line> update = new ArrayList<Line>();       // linhas novas p/ Tx existentes
        public List<Long> updateTxIds = new ArrayList<Long>();  // paralelo a update
        public List<Long> removeTxIds = new ArrayList<Long>();
        public int unchanged;
        public int totalLines;

        public boolean changed() {
            return !create.isEmpty() || !update.isEmpty() || !removeTxIds.isEmpty();
        }

        /** criado | atualizado | ja_existia */
        public String status() {
            if (!changed()) return "ja_existia";
            if (!create.isEmpty() && update.isEmpty() && removeTxIds.isEmpty()
                    && unchanged == 0) {
                return "criado";
            }
            return "atualizado";
        }
    }

    public enum Decision { INVALID, NEED_LINK, NEED_UNLOCK, DISABLED, IMPORT }

    /**
     * Porta de entrada: valida primeiro, depois ligação, depois PIN.
     * O PIN nunca é contornado: com bloqueio, a importação espera.
     */
    public static Decision decide(boolean valid, boolean linked, boolean auto,
                                  boolean pinLocked) {
        if (!valid) return Decision.INVALID;
        if (!linked) return Decision.NEED_LINK;
        if (!auto) return Decision.DISABLED;
        if (pinLocked) return Decision.NEED_UNLOCK;
        return Decision.IMPORT;
    }

    // ---------- validação ----------

    /**
     * Valida os extras e devolve o fechamento, ou null se algo estiver
     * errado. Intent inválida não lança nada no Bolso.
     */
    public static Summary parse(Map<String, Object> extras, long now) {
        if (extras == null) return null;
        if (!"meu_caixa".equals(str(extras, "source"))) return null;
        long schema = num(extras, "schema_version", -1);
        if (schema != 1 && schema != 2) return null;
        String currency = str(extras, "currency");
        if (currency != null && !currency.isEmpty() && !"BRL".equals(currency)) return null;

        Summary s = new Summary();
        s.schema = (int) schema;
        s.summaryId = trim(str(extras, "summary_id"));
        if (s.summaryId.isEmpty() || s.summaryId.length() > 200) return null;
        s.storeId = num(extras, "store_id", 0);
        s.storeName = trim(str(extras, "store_name"));
        if (s.storeName.isEmpty()) s.storeName = "Minha loja";
        if (s.storeName.length() > 80) s.storeName = s.storeName.substring(0, 80).trim();

        s.periodStart = num(extras, "period_start", -1);
        s.periodEnd = num(extras, "period_end", -1);
        if (s.periodStart <= 0 || s.periodEnd < s.periodStart) return null;
        // Sem data futura inventada: tolera só o relógio do próprio envio.
        if (s.periodEnd > now + 3600000L) return null;
        if (s.periodEnd - s.periodStart > 400L * 24 * 3600 * 1000) return null;

        long sales = num(extras, "sales_count", -1);
        if (sales < 0 || sales > 1000000) return null;
        s.salesCount = (int) sales;
        long items = num(extras, "items_count", -1);
        s.itemsCount = items >= 0 && items <= 10000000 ? (int) items : -1;

        s.grossCents = amount(extras, "gross_cents");
        s.discountCents = amount(extras, "discount_cents");
        s.netSalesCents = amount(extras, "net_sales_cents");
        s.cogsCents = amount(extras, "cogs_cents");
        s.expensesCents = amount(extras, "expenses_cents");
        s.paymentFeesCents = amount(extras, "payment_fees_cents");
        s.estimatedTaxCents = amount(extras, "estimated_tax_cents");
        if (s.grossCents < 0 || s.discountCents < 0 || s.netSalesCents < 0
                || s.cogsCents < 0 || s.expensesCents < 0
                || s.paymentFeesCents < 0 || s.estimatedTaxCents < 0) {
            return null;
        }
        // Líquido não passa do bruto, e desconto fecha a conta (tolerância de centavos).
        if (s.netSalesCents > s.grossCents + 1) return null;
        if (Math.abs(s.grossCents - s.discountCents - s.netSalesCents) > 2
                && s.grossCents > 0) {
            return null;
        }
        long projected = num(extras, "projected_net_cents", 0);
        s.projectedNetCents = Math.max(-MAX_CENTS, Math.min(MAX_CENTS, projected));
        s.fixedExpensesCents = optionalAmount(extras, "fixed_expenses_cents");
        s.oneOffExpensesCents = optionalAmount(extras, "one_off_expenses_cents");

        // Quebra por pagamento: só chaves conhecidas, soma perto do líquido.
        Map<String, Long> breakdown = parseBreakdown(str(extras, "payment_breakdown"));
        if (breakdown == null) return null;
        long sum = 0;
        for (Map.Entry<String, Long> e : breakdown.entrySet()) {
            if (e.getValue() < 0 || e.getValue() > MAX_CENTS) return null;
            sum += e.getValue();
        }
        long tolerance = Math.max(100, s.netSalesCents / 100);
        if (Math.abs(sum - s.netSalesCents) > tolerance) return null;
        for (String p : PAYMENTS) {
            Long v = breakdown.get(p);
            s.breakdown.put(p, v == null ? 0L : v);
        }

        s.realizedNetCents = s.netSalesCents - s.cogsCents - s.expensesCents
                - s.paymentFeesCents - s.estimatedTaxCents;
        long realizedExtra = num(extras, "realized_net_cents", Long.MIN_VALUE);
        if (realizedExtra != Long.MIN_VALUE
                && Math.abs(realizedExtra - s.realizedNetCents) > tolerance) {
            return null; // lucro informado não bate com as partes: não confia
        }

        s.kind = normalizeKind(str(extras, "summary_kind"), s);
        String label = trim(str(extras, "period_label"));
        s.periodLabel = label.isEmpty() ? defaultPeriodLabel(s) : label;
        if (s.periodLabel.length() > 80) s.periodLabel = s.periodLabel.substring(0, 80).trim();
        return s;
    }

    private static String normalizeKind(String raw, Summary s) {
        String k = raw == null ? "" : raw.trim().toLowerCase(PT);
        if ("venda".equals(k) || "dia".equals(k) || "mes".equals(k)) return k;
        // Schema 1 não traz o tipo: infere pelo período.
        if (s.periodStart == s.periodEnd) return "venda";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(s.periodStart);
        if (c.get(Calendar.DAY_OF_MONTH) == 1) return "mes";
        return "dia";
    }

    private static String defaultPeriodLabel(Summary s) {
        if ("venda".equals(s.kind)) {
            return "venda de " + new SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", PT)
                    .format(new Date(s.periodEnd));
        }
        if ("mes".equals(s.kind)) {
            return new SimpleDateFormat("MMMM 'de' yyyy", PT).format(new Date(s.periodStart));
        }
        return new SimpleDateFormat("dd/MM/yyyy", PT).format(new Date(s.periodStart));
    }

    // ---------- linhas ----------

    /** Nome da loja seguro para o formato Pai/Sub, sem perder a leitura. */
    public static String storeCategoryName(String storeName) {
        String name = storeName == null ? "" : storeName;
        name = name.replace('/', '-').replace('\\', '-').replace(',', ' ');
        name = name.replaceAll("\\s+", " ").trim();
        if (name.isEmpty()) name = "Minha loja";
        if (name.length() > 40) name = name.substring(0, 40).trim();
        return name;
    }

    public static List<Line> lines(Summary s, Config cfg) {
        List<Line> out = new ArrayList<Line>();
        String parent = cfg.separateByStore ? storeCategoryName(s.storeName) : "Meu Caixa";
        String tags = "meu-caixa, " + storeCategoryName(s.storeName).toLowerCase(PT);
        long ts = s.periodEnd;

        if (!cfg.detailed) {
            if (s.realizedNetCents != 0) {
                Line line = new Line();
                line.key = "resultado";
                line.income = s.realizedNetCents > 0;
                line.cents = Math.abs(s.realizedNetCents);
                line.cat = parent + "/Resultado da loja";
                line.desc = resultDesc(s);
                out.add(line);
            }
        } else {
            for (String payment : PAYMENTS) {
                long value = s.breakdown.get(payment);
                if (value <= 0) continue;
                Line line = new Line();
                line.key = payment;
                line.income = true;
                line.cents = value;
                line.cat = parent + "/" + paymentCategory(payment);
                line.desc = salesDesc(s, payment);
                out.add(line);
            }
            addExpense(out, "cogs", s.cogsCents, parent + "/Custo da mercadoria",
                    "Custo da mercadoria · " + closingDesc(s));
            addExpense(out, "expenses", s.expensesCents, parent + "/Despesas da loja",
                    "Despesas da loja · " + closingDesc(s));
            addExpense(out, "fees", s.paymentFeesCents, parent + "/Taxas de pagamento",
                    "Taxas de pagamento · " + closingDesc(s));
            addExpense(out, "tax", s.estimatedTaxCents, parent + "/Imposto estimado",
                    "Imposto estimado · " + closingDesc(s));
        }
        for (Line line : out) {
            line.refId = s.summaryId + ":" + line.key;
            line.ts = ts;
            line.tags = tags;
        }
        return out;
    }

    private static void addExpense(List<Line> out, String key, long cents,
                                   String cat, String desc) {
        if (cents <= 0) return;
        Line line = new Line();
        line.key = key;
        line.income = false;
        line.cents = cents;
        line.cat = cat;
        line.desc = desc;
        out.add(line);
    }

    private static String paymentCategory(String payment) {
        if ("pix".equals(payment)) return "Vendas no Pix";
        if ("cartao".equals(payment)) return "Vendas no cartão";
        if ("fiado".equals(payment)) return "Vendas no fiado";
        return "Vendas em dinheiro";
    }

    private static String paymentLabel(String payment) {
        if ("pix".equals(payment)) return "Pix";
        if ("cartao".equals(payment)) return "cartão";
        if ("fiado".equals(payment)) return "fiado";
        return "dinheiro";
    }

    private static String salesWord(Summary s) {
        return s.salesCount + (s.salesCount == 1 ? " venda" : " vendas");
    }

    private static String closingDesc(Summary s) {
        if ("venda".equals(s.kind)) {
            return "venda das " + new SimpleDateFormat("HH:mm", PT)
                    .format(new Date(s.periodEnd));
        }
        if ("mes".equals(s.kind)) {
            return "fechamento de " + new SimpleDateFormat("MMMM 'de' yyyy", PT)
                    .format(new Date(s.periodStart));
        }
        return "fechamento de " + new SimpleDateFormat("dd/MM/yyyy", PT)
                .format(new Date(s.periodStart));
    }

    private static String salesDesc(Summary s, String payment) {
        if ("venda".equals(s.kind)) {
            return "Venda das " + new SimpleDateFormat("HH:mm", PT)
                    .format(new Date(s.periodEnd)) + " · " + paymentLabel(payment);
        }
        String base = closingDesc(s);
        base = Character.toUpperCase(base.charAt(0)) + base.substring(1);
        return base + " · " + salesWord(s) + " · " + paymentLabel(payment);
    }

    private static String resultDesc(Summary s) {
        if ("venda".equals(s.kind)) {
            return "Resultado da venda das " + new SimpleDateFormat("HH:mm", PT)
                    .format(new Date(s.periodEnd));
        }
        String base = closingDesc(s);
        base = Character.toUpperCase(base.charAt(0)) + base.substring(1);
        return "Resultado · " + base.toLowerCase(PT) + " · " + salesWord(s);
    }

    /** Categorias que a importação precisa criar, uma única vez cada. */
    public static List<String> categoriesOf(List<Line> lines) {
        List<String> out = new ArrayList<String>();
        for (Line line : lines) {
            if (!out.contains(line.cat)) out.add(line.cat);
        }
        return out;
    }

    // ---------- sincronização sem duplicar ----------

    /**
     * Compara as linhas desejadas com os lançamentos gerados que já
     * existem para este summary_id. Linha igual não mexe; valor mudado
     * atualiza no mesmo Tx; linha que zerou ou sumiu é removida; linha
     * nova é criada. Lançamento manual dele nunca é tocado, porque só
     * entra na comparação quem tem kind da integração e refId do resumo.
     */
    public static Plan plan(Summary s, List<Line> desired, List<Existing> existing,
                            String profileId, String accountId) {
        Plan plan = new Plan();
        plan.totalLines = desired.size();
        String prefix = s.summaryId + ":";
        Map<String, Existing> byRef = new LinkedHashMap<String, Existing>();
        for (Existing e : existing) {
            if (KIND.equals(e.kind) && e.refId != null && e.refId.startsWith(prefix)) {
                byRef.put(e.refId, e);
            }
        }
        for (Line line : desired) {
            Existing current = byRef.remove(line.refId);
            if (current == null) {
                plan.create.add(line);
            } else if (sameLine(current, line, profileId, accountId)) {
                plan.unchanged++;
            } else {
                plan.update.add(line);
                plan.updateTxIds.add(current.txId);
            }
        }
        for (Existing leftover : byRef.values()) {
            plan.removeTxIds.add(leftover.txId);
        }
        return plan;
    }

    private static boolean sameLine(Existing e, Line line, String profileId,
                                    String accountId) {
        return e.income == line.income
                && e.cents == line.cents
                && equals(e.desc, line.desc)
                && equals(e.cat, line.cat)
                && e.ts == line.ts
                && equals(e.profileId, profileId)
                && equals(e.accountId, accountId)
                && equals(e.tags, line.tags);
    }

    private static boolean equals(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    // ---------- leitura dos extras ----------

    private static String str(Map<String, Object> extras, String key) {
        Object v = extras.get(key);
        return v == null ? null : String.valueOf(v);
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static long num(Map<String, Object> extras, String key, long fallback) {
        Object v = extras.get(key);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v != null) {
            try {
                return Long.parseLong(String.valueOf(v).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static long amount(Map<String, Object> extras, String key) {
        long v = num(extras, key, -1);
        return v > MAX_CENTS ? -1 : v;
    }

    private static long optionalAmount(Map<String, Object> extras, String key) {
        long v = num(extras, key, -1);
        return v < 0 || v > MAX_CENTS ? -1 : v;
    }

    /** JSON simples {"pix":123,...} da quebra; null se estiver quebrado. */
    static Map<String, Long> parseBreakdown(String json) {
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        if (json == null || json.trim().isEmpty()) return out;
        String body = json.trim();
        if (!body.startsWith("{") || !body.endsWith("}")) return null;
        body = body.substring(1, body.length() - 1).trim();
        if (body.isEmpty()) return out;
        for (String part : body.split(",")) {
            String[] kv = part.split(":", 2);
            if (kv.length != 2) return null;
            String key = kv[0].trim().replace("\"", "");
            boolean known = false;
            for (String p : PAYMENTS) if (p.equals(key)) known = true;
            if (!known) return null;
            try {
                out.put(key, Long.parseLong(kv[1].trim()));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }
}
