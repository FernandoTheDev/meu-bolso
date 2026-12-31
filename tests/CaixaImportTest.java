package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Testes headless da integração Meu Caixa -> Meu Bolso.
 * Sem Android, sem emulador: javac + java, como no Meu Caixa.
 */
public final class CaixaImportTest {

    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        testSchema2Detailed();
        testSchema1Accepted();
        testSummaryMode();
        testNegativeProfitSummary();
        testTwoStoresSeparate();
        testResendIdentical();
        testResendChanged();
        testZeroLinesIgnored();
        testInvalidRejected();
        testDecisionPinAndLink();
        testStoreNameSanitized();
        System.out.println("CaixaImport: " + checks + " verificações, "
                + failures + " falhas");
        if (failures > 0) System.exit(1);
    }

    // ---------- cenários ----------

    private static void testSchema2Detailed() {
        long now = ts(2026, 12, 29, 18, 0);
        CaixaImport.Summary s = CaixaImport.parse(dayExtras(now), now);
        check("schema2 válido", s != null);
        if (s == null) return;
        checkEq("lucro realizado", 30000 - 12000 - 5000 - 300 - 200, s.realizedNetCents);
        CaixaImport.Config cfg = config(true);
        List<CaixaImport.Line> lines = CaixaImport.lines(s, cfg);
        checkEq("linhas detalhadas", 6, lines.size());
        checkEq("categoria dinheiro por loja", "Minha loja/Vendas em dinheiro", lines.get(0).cat);
        check("descrição do fechamento",
                lines.get(0).desc.startsWith("Fechamento de 29/12/2026"));
        check("descrição com vendas e forma", lines.get(0).desc.contains("vendas"));
        checkEq("refId estável", "meu_caixa_1_dia_2026-12-29:dinheiro", lines.get(0).refId);
        check("tags com meu-caixa e loja", lines.get(0).tags.contains("meu-caixa"));
        List<String> cats = CaixaImport.categoriesOf(lines);
        checkEq("categorias criadas uma vez", 6, cats.size());
        check("categoria custo", cats.contains("Minha loja/Custo da mercadoria"));
        check("categoria imposto", cats.contains("Minha loja/Imposto estimado"));
    }

    private static void testSchema1Accepted() {
        long now = ts(2026, 12, 29, 18, 0);
        Map<String, Object> extras = dayExtras(now);
        extras.put("schema_version", 1);
        extras.remove("store_id");
        extras.remove("summary_kind");
        extras.remove("period_label");
        extras.remove("items_count");
        extras.remove("realized_net_cents");
        CaixaImport.Summary s = CaixaImport.parse(extras, now);
        check("schema1 do Caixa 0.2.4 aceito", s != null);
        if (s != null) checkEq("tipo inferido dia", CaixaSummaryKind.DAY, s.kind);
    }

    private static void testSummaryMode() {
        long now = ts(2026, 12, 29, 18, 0);
        CaixaImport.Summary s = CaixaImport.parse(dayExtras(now), now);
        CaixaImport.Config cfg = config(false);
        List<CaixaImport.Line> lines = CaixaImport.lines(s, cfg);
        checkEq("resumido tem uma linha", 1, lines.size());
        check("resumido positivo é entrada", lines.get(0).income);
        checkEq("resumido valor é o lucro", 12500, lines.get(0).cents);
        checkEq("categoria resultado", "Minha loja/Resultado da loja", lines.get(0).cat);
    }

    private static void testNegativeProfitSummary() {
        long now = ts(2026, 12, 29, 18, 0);
        Map<String, Object> extras = dayExtras(now);
        extras.put("expenses_cents", 40000L);
        extras.put("realized_net_cents", 30000L - 12000 - 40000 - 300 - 200);
        CaixaImport.Summary s = CaixaImport.parse(extras, now);
        check("prejuízo válido", s != null);
        List<CaixaImport.Line> lines = CaixaImport.lines(s, config(false));
        checkEq("resumido prejuízo uma linha", 1, lines.size());
        check("prejuízo vira saída", !lines.get(0).income);
        checkEq("prejuízo valor absoluto", 22500, lines.get(0).cents);
    }

    private static void testTwoStoresSeparate() {
        long now = ts(2026, 12, 29, 18, 0);
        Map<String, Object> a = dayExtras(now);
        Map<String, Object> b = dayExtras(now);
        b.put("store_id", 2L);
        b.put("store_name", "Loja da praia");
        b.put("summary_id", "meu_caixa_2_dia_2026-12-29");
        CaixaImport.Summary sa = CaixaImport.parse(a, now);
        CaixaImport.Summary sb = CaixaImport.parse(b, now);
        List<String> catsA = CaixaImport.categoriesOf(CaixaImport.lines(sa, config(true)));
        List<String> catsB = CaixaImport.categoriesOf(CaixaImport.lines(sb, config(true)));
        check("loja A separada", catsA.get(0).startsWith("Minha loja/"));
        check("loja B separada", catsB.get(0).startsWith("Loja da praia/"));
    }

    private static void testResendIdentical() {
        long now = ts(2026, 12, 29, 18, 0);
        CaixaImport.Summary s = CaixaImport.parse(dayExtras(now), now);
        List<CaixaImport.Line> lines = CaixaImport.lines(s, config(true));
        List<CaixaImport.Existing> existing = existingFrom(lines, 100);
        // Lançamento manual dele no meio: nunca é tocado.
        CaixaImport.Existing manual = new CaixaImport.Existing();
        manual.txId = 999;
        manual.kind = TxKind.NORMAL;
        manual.refId = "";
        existing.add(manual);
        CaixaImport.Plan plan = CaixaImport.plan(s, lines, existing, "p1", "principal");
        check("reenvio idêntico não muda nada", !plan.changed());
        checkEq("reenvio idêntico status", SyncStatus.JA_EXISTIA, plan.status());
        checkEq("todas inalteradas", lines.size(), plan.unchanged);
    }

    private static void testResendChanged() {
        long now = ts(2026, 12, 29, 18, 0);
        CaixaImport.Summary first = CaixaImport.parse(dayExtras(now), now);
        List<CaixaImport.Line> firstLines = CaixaImport.lines(first, config(true));
        List<CaixaImport.Existing> existing = existingFrom(firstLines, 100);

        Map<String, Object> changed = dayExtras(now);
        changed.put("net_sales_cents", 35000L);
        changed.put("gross_cents", 35000L);
        changed.put("discount_cents", 0L);
        changed.put("payment_breakdown",
                "{\"dinheiro\":10000,\"pix\":25000,\"cartao\":0,\"fiado\":0}");
        changed.put("estimated_tax_cents", 0L);
        changed.put("realized_net_cents", 35000L - 12000 - 5000 - 300);
        CaixaImport.Summary second = CaixaImport.parse(changed, now);
        List<CaixaImport.Line> secondLines = CaixaImport.lines(second, config(true));
        CaixaImport.Plan plan = CaixaImport.plan(second, secondLines, existing,
                "p1", "principal");
        checkEq("pix atualizado no mesmo Tx", 1, plan.update.size());
        checkEq("imposto zerado removido", 1, plan.removeTxIds.size());
        checkEq("status atualizado", SyncStatus.ATUALIZADO, plan.status());
        check("sem duplicar criação", plan.create.isEmpty());
    }

    private static void testZeroLinesIgnored() {
        long now = ts(2026, 12, 29, 18, 0);
        Map<String, Object> extras = dayExtras(now);
        extras.put("payment_breakdown",
                "{\"dinheiro\":0,\"pix\":30000,\"cartao\":0,\"fiado\":0}");
        CaixaImport.Summary s = CaixaImport.parse(extras, now);
        List<CaixaImport.Line> lines = CaixaImport.lines(s, config(true));
        boolean hasZero = false;
        for (CaixaImport.Line line : lines) if (line.cents <= 0) hasZero = true;
        check("nenhuma linha zerada", !hasZero);
        checkEq("só pix + 4 saídas", 5, lines.size());
    }

    private static void testInvalidRejected() {
        long now = ts(2026, 12, 29, 18, 0);
        Map<String, Object> wrongSource = dayExtras(now);
        wrongSource.put("source", "outro_app");
        check("origem errada rejeitada", CaixaImport.parse(wrongSource, now) == null);

        Map<String, Object> negative = dayExtras(now);
        negative.put("cogs_cents", -5L);
        check("valor negativo rejeitado", CaixaImport.parse(negative, now) == null);

        Map<String, Object> future = dayExtras(now);
        future.put("period_end", now + 7L * 24 * 3600 * 1000);
        check("período futuro rejeitado", CaixaImport.parse(future, now) == null);

        Map<String, Object> badBreakdown = dayExtras(now);
        badBreakdown.put("payment_breakdown", "{\"pix\":100}");
        check("quebra que não soma rejeitada",
                CaixaImport.parse(badBreakdown, now) == null);

        Map<String, Object> badSchema = dayExtras(now);
        badSchema.put("schema_version", 9);
        check("schema desconhecido rejeitado", CaixaImport.parse(badSchema, now) == null);
    }

    private static void testDecisionPinAndLink() {
        checkEq("primeira vez pede ligação", CaixaImport.Decision.NEED_LINK,
                CaixaImport.decide(true, false, true, false));
        checkEq("com PIN espera desbloqueio", CaixaImport.Decision.NEED_UNLOCK,
                CaixaImport.decide(true, true, true, true));
        checkEq("ligado e desbloqueado importa", CaixaImport.Decision.IMPORT,
                CaixaImport.decide(true, true, true, false));
        checkEq("automático desligado não importa", CaixaImport.Decision.DISABLED,
                CaixaImport.decide(true, true, false, false));
        checkEq("inválido não importa", CaixaImport.Decision.INVALID,
                CaixaImport.decide(false, true, true, false));
    }

    private static void testStoreNameSanitized() {
        checkEq("barra não quebra Pai/Sub", "Loja A-B",
                CaixaImport.storeCategoryName("Loja A/B"));
        checkEq("nome vazio vira Minha loja", "Minha loja",
                CaixaImport.storeCategoryName("  "));
    }

    // ---------- apoio ----------

    private static CaixaImport.Config config(boolean detailed) {
        CaixaImport.Config cfg = new CaixaImport.Config();
        cfg.linked = true;
        cfg.auto = true;
        cfg.detailed = detailed;
        cfg.separateByStore = true;
        cfg.profileId = "p1";
        cfg.accountId = "principal";
        return cfg;
    }

    private static List<CaixaImport.Existing> existingFrom(List<CaixaImport.Line> lines,
                                                           long firstId) {
        List<CaixaImport.Existing> out = new ArrayList<CaixaImport.Existing>();
        long id = firstId;
        for (CaixaImport.Line line : lines) {
            CaixaImport.Existing e = new CaixaImport.Existing();
            e.txId = id++;
            e.kind = CaixaImport.KIND;
            e.refId = line.refId;
            e.income = line.income;
            e.cents = line.cents;
            e.desc = line.desc;
            e.setCat(line.cat);
            e.ts = line.ts;
            e.profileId = "p1";
            e.accountId = "principal";
            e.tags = line.tags;
            out.add(e);
        }
        return out;
    }

    private static Map<String, Object> dayExtras(long now) {
        Map<String, Object> extras = new LinkedHashMap<String, Object>();
        extras.put("source", "meu_caixa");
        extras.put("schema_version", 2);
        extras.put("summary_id", "meu_caixa_1_dia_2026-12-29");
        extras.put("store_id", 1L);
        extras.put("store_name", "Minha loja");
        extras.put("summary_kind", "dia");
        extras.put("period_label", "29/12/2026");
        extras.put("period_start", ts(2026, 12, 29, 0, 0));
        extras.put("period_end", now);
        extras.put("sales_count", 12);
        extras.put("items_count", 20);
        extras.put("gross_cents", 31000L);
        extras.put("discount_cents", 1000L);
        extras.put("net_sales_cents", 30000L);
        extras.put("cogs_cents", 12000L);
        extras.put("expenses_cents", 5000L);
        extras.put("fixed_expenses_cents", 4000L);
        extras.put("one_off_expenses_cents", 1000L);
        extras.put("payment_fees_cents", 300L);
        extras.put("estimated_tax_cents", 200L);
        extras.put("realized_net_cents", 12500L);
        extras.put("projected_net_cents", 13000L);
        extras.put("currency", "BRL");
        extras.put("payment_breakdown",
                "{\"dinheiro\":10000,\"pix\":20000,\"cartao\":0,\"fiado\":0}");
        return extras;
    }

    private static long ts(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(year, month - 1, day, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FALHOU: " + name);
        }
    }

    private static void checkEq(String name, long expected, long actual) {
        checks++;
        if (expected != actual) {
            failures++;
            System.out.println("FALHOU: " + name + " esperado=" + expected
                    + " obtido=" + actual);
        }
    }

    private static void checkEq(String name, String expected, String actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            failures++;
            System.out.println("FALHOU: " + name + " esperado=" + expected
                    + " obtido=" + actual);
        }
    }

    private static void checkEq(String name, Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            failures++;
            System.out.println("FALHOU: " + name + " esperado=" + expected
                    + " obtido=" + actual);
        }
    }
}
