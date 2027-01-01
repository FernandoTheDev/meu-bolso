package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Testes headless do Open Finance pessoal (Pluggy Passport).
 * JSON fictício, sem rede, sem Android, sem credencial real.
 */
public final class PluggyImportTest {

    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        testAuth();
        testItemIds();
        testAccounts();
        testBankTransactions();
        testCreditTransactions();
        testCursor();
        testDates();
        testPlanIdempotent();
        testProfileSeparation();
        testHttpErrors();
        testDecemberFixture();
        testInternalAndPending();
        testCategoryByDescription();
        testMonthBoundary();
        testCheckpoint();
        testResidualDecember();
        testEntriesDecember();
        testRefundDevolucao();
        testRefundOneToOneAndRepair();
        testPullStates();
        testStoredFlowMigration();
        testDebtInvoiceLogic();
        testRevenueAuditAndSettings();
        testYieldResidualDecember();
        testAuditRegressions();
        System.out.println("PluggyImport: " + checks + " verificações, "
                + failures + " falhas");
        if (failures > 0) System.exit(1);
    }

    private static void testAuth() {
        checkEq("auth apiKey", "chave1",
                PluggyImport.parseAuthToken("{\"apiKey\":\"chave1\"}"));
        checkEq("auth accessToken", "chave2",
                PluggyImport.parseAuthToken("{\"accessToken\":\"chave2\"}"));
        check("auth sem chave", PluggyImport.parseAuthToken("{}") == null);
        check("auth json quebrado", PluggyImport.parseAuthToken("{oops") == null);
        String body = PluggyImport.authBody("id\"x", "seg\\redo");
        check("authBody escapa aspas", body.contains("id\\\"x"));
        check("authBody escapa barra", body.contains("seg\\\\redo"));
    }

    private static void testItemIds() {
        String uuid = "123e4567-e89b-12d3-a456-426614174000";
        PluggyImport.ItemIds ok = PluggyImport.parseItemIds(uuid + "\n" + uuid);
        check("itemIds dedupe", ok.error == null && ok.ids.size() == 1);
        PluggyImport.ItemIds comma = PluggyImport.parseItemIds(
                uuid + ", 123e4567e89b12d3a456426614174001");
        check("itemIds vírgula e sem hífen", comma.error == null && comma.ids.size() == 2);
        check("itemId inválido", PluggyImport.parseItemIds("nao-e-uuid").error != null);
        check("itemIds vazio", PluggyImport.parseItemIds("  ").error != null);
        StringBuilder six = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            six.append("123e4567-e89b-12d3-a456-42661417400").append(i).append('\n');
        }
        check("mais de 5 itemIds", PluggyImport.parseItemIds(six.toString()).error != null);
    }

    private static void testAccounts() {
        String json = "{\"results\":["
                + "{\"id\":\"acc-bank\",\"type\":\"BANK\",\"subtype\":\"CHECKING_ACCOUNT\","
                + "\"number\":\"12345-6\",\"name\":\"Conta Corrente\","
                + "\"marketingName\":\"Banco Exemplo\",\"balance\":1234.56,"
                + "\"currencyCode\":\"BRL\"},"
                + "{\"id\":\"acc-card\",\"type\":\"CREDIT\",\"number\":\"4111111111111111\","
                + "\"marketingName\":\"Cartão Exemplo\",\"balance\":890.10,"
                + "\"currencyCode\":\"BRL\",\"creditData\":{\"creditLimit\":5000,"
                + "\"balanceDueDate\":\"2027-01-10\",\"balanceCloseDate\":\"2027-01-03\"}}"
                + "]}";
        List<PluggyImport.Account> accounts = PluggyImport.parseAccounts(json);
        checkEq("duas contas", 2, accounts.size());
        checkEq("saldo banco em centavos", 123456L, accounts.get(0).balanceCents);
        check("nome com final mascarado",
                accounts.get(0).displayName.equals("Banco Exemplo ••3456"));
        check("número completo não aparece",
                !accounts.get(1).displayName.contains("411111111111"));
        check("cartão identificado", accounts.get(1).isCredit());
        checkEq("limite do creditData", 500000L, accounts.get(1).creditLimitCents);
        checkEq("vencimento do creditData", 10, accounts.get(1).dueDay);
        checkEq("fechamento do creditData", 3, accounts.get(1).closingDay);
    }

    private static PluggyImport.Account bankAccount() {
        PluggyImport.Account ac = new PluggyImport.Account();
        ac.id = "acc-bank";
        ac.type = PluggyAccountKind.BANK;
        return ac;
    }

    private static PluggyImport.Account creditAccount() {
        PluggyImport.Account ac = new PluggyImport.Account();
        ac.id = "acc-card";
        ac.type = PluggyAccountKind.CREDIT;
        return ac;
    }

    private static void testBankTransactions() {
        String json = "{\"results\":["
                + "{\"id\":\"t1\",\"date\":\"2026-12-01T10:00:00.000Z\","
                + "\"description\":\"Salário\",\"amount\":3000,\"type\":\"CREDIT\","
                + "\"category\":\"Salary\",\"currencyCode\":\"BRL\"},"
                + "{\"id\":\"t2\",\"date\":\"2026-12-02\",\"description\":\"Mercado\","
                + "\"amount\":-250.75,\"type\":\"DEBIT\",\"category\":\"Groceries\"},"
                + "{\"id\":\"t3\",\"date\":\"2026-12-03\",\"description\":\"Pix recebido\","
                + "\"amount\":100},"
                + "{\"id\":\"t4\",\"date\":\"2026-12-04\","
                + "\"description\":\"Pagamento de fatura cartão\",\"amount\":-890.10,"
                + "\"type\":\"DEBIT\"},"
                + "{\"id\":\"t5\",\"date\":\"2026-12-05\",\"description\":\"Zero\","
                + "\"amount\":0,\"type\":\"DEBIT\"}"
                + "],\"next\":\"?accountId=acc-bank&after=cursor1\"}";
        PluggyImport.Page page = PluggyImport.parseTransactions(json, bankAccount(), "p1");
        checkEq("quatro lançamentos, zero fora", 4, page.txs.size());
        checkEq("zero contado", 1, page.skippedZero);
        check("salário entra", page.txs.get(0).income
                && page.txs.get(0).cents == 300000);
        checkEq("categoria salário", "Salário/Freela", page.txs.get(0).cat);
        check("mercado sai", !page.txs.get(1).income
                && page.txs.get(1).cents == 25075);
        checkEq("categoria mercado", "Mercado", page.txs.get(1).cat);
        check("sem type usa sinal do amount", page.txs.get(2).income);
        check("fatura sem compras no app é dívida externa contando",
                page.txs.get(3).countsFlow && !page.txs.get(3).cardPayment
                && PluggyImport.CAT_DEBT.equals(page.txs.get(3).cat)
                && page.txs.get(3).tags.contains("divida-externa"));
        checkEq("refId estável com perfil", "pluggy:p1:t1", page.txs.get(0).externalId);
        checkEq("conta vinculada", "pluggy:p1:acc-bank",
                page.txs.get(0).accountExternalId);
        check("next vira URL da API",
                "https://api.pluggy.ai/v2/transactions?accountId=acc-bank&after=cursor1"
                        .equals(page.next));
    }

    private static void testCreditTransactions() {
        String json = "{\"results\":["
                + "{\"id\":\"c1\",\"date\":\"2026-12-02\",\"description\":\"Loja\","
                + "\"amount\":199.90,\"type\":\"DEBIT\",\"category\":\"Shopping\"},"
                + "{\"id\":\"c2\",\"date\":\"2026-12-10\","
                + "\"description\":\"Pagamento recebido\",\"amount\":-890.10,"
                + "\"type\":\"CREDIT\"},"
                + "{\"id\":\"c3\",\"date\":\"2026-12-11\",\"description\":\"Estorno loja\","
                + "\"amount\":-50,\"type\":\"CREDIT\"}"
                + "],\"next\":null}";
        PluggyImport.Page page = PluggyImport.parseTransactions(json, creditAccount(), "p2");
        checkEq("três lançamentos de cartão", 3, page.txs.size());
        check("compra no cartão é gasto", !page.txs.get(0).income
                && page.txs.get(0).cents == 19990);
        check("pagamento abate fatura sem virar renda contável",
                page.txs.get(1).income && page.txs.get(1).cardPayment
                && page.txs.get(1).tags.contains("pagamento-fatura"));
        check("estorno entra sem marca de fatura", page.txs.get(2).income
                && !page.txs.get(2).cardPayment);
        check("next null encerra", page.next == null);
    }

    private static void testCursor() {
        check("next query", PluggyImport.validateNextUrl("?after=x") != null);
        check("next caminho", PluggyImport.validateNextUrl(
                "/v2/transactions?after=x") != null);
        check("next URL da API", PluggyImport.validateNextUrl(
                "https://api.pluggy.ai/v2/transactions?after=x") != null);
        check("next host estranho recusado", PluggyImport.validateNextUrl(
                "https://exemplo.com/v2/transactions?after=x") == null);
        check("next outro caminho recusado", PluggyImport.validateNextUrl(
                "https://api.pluggy.ai/accounts") == null);
        check("next vazio", PluggyImport.validateNextUrl("") == null);
        check("next null texto", PluggyImport.validateNextUrl("null") == null);
    }

    private static void testDates() {
        long dateOnly = PluggyImport.parseDate("2026-12-02");
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("America/Sao_Paulo"));
        cal.setTimeInMillis(dateOnly);
        check("data sem hora cai no dia certo ao meio-dia",
                cal.get(Calendar.YEAR) == 2026 && cal.get(Calendar.MONTH) == 11
                        && cal.get(Calendar.DAY_OF_MONTH) == 2
                        && cal.get(Calendar.HOUR_OF_DAY) == 12);
        long zulu = PluggyImport.parseDate("2026-12-01T03:00:00.000Z");
        long offset = PluggyImport.parseDate("2026-12-01T00:00:00-03:00");
        checkEq("Z e -03:00 são o mesmo instante", zulu, offset);
        check("data inválida", PluggyImport.parseDate("ontem") == 0);
    }

    private static PluggyImport.Tx tx(String externalId) {
        PluggyImport.Tx t = new PluggyImport.Tx();
        t.externalId = externalId;
        t.cents = 1000;
        return t;
    }

    private static void testPlanIdempotent() {
        List<PluggyImport.Tx> incoming = new ArrayList<PluggyImport.Tx>();
        incoming.add(tx("pluggy:p1:t1"));
        incoming.add(tx("pluggy:p1:t2"));
        incoming.add(tx("pluggy:p1:t2")); // duplicado no mesmo payload
        incoming.add(tx("pluggy:p1:t3"));
        Set<String> existing = new HashSet<String>();
        existing.add("pluggy:p1:t1");
        Set<String> tombstones = new HashSet<String>();
        tombstones.add("pluggy:p1:t3");
        PluggyImport.Plan plan = PluggyImport.plan(incoming, existing, tombstones);
        checkEq("um novo", 1, plan.toCreate.size());
        checkEq("um atualizado, sem duplicar", 1, plan.toUpdate.size());
        checkEq("excluído na mão respeitado", 1, plan.skippedTombstone);
        checkEq("duplicado no payload contado", 1, plan.duplicatesInPayload);

        // Re-sincronizar o mesmo payload com tudo já existente: nada novo.
        Set<String> allExisting = new HashSet<String>();
        allExisting.add("pluggy:p1:t1");
        allExisting.add("pluggy:p1:t2");
        PluggyImport.Plan again = PluggyImport.plan(incoming, allExisting, tombstones);
        checkEq("re-sync não cria de novo", 0, again.toCreate.size());
    }

    private static void testProfileSeparation() {
        String json = "{\"results\":[{\"id\":\"mesma\",\"date\":\"2026-12-02\","
                + "\"description\":\"Pix\",\"amount\":10,\"type\":\"CREDIT\"}]}";
        PluggyImport.Page p1 = PluggyImport.parseTransactions(json, bankAccount(), "p1");
        PluggyImport.Page p2 = PluggyImport.parseTransactions(json, bankAccount(), "p2");
        check("mesma transação, perfis separados",
                !p1.txs.get(0).externalId.equals(p2.txs.get(0).externalId));
        check("contas separadas por perfil",
                !p1.txs.get(0).accountExternalId.equals(p2.txs.get(0).accountExternalId));
        String hash1 = PluggyImport.txExternalId("p1", "", "acc", 1000, 500, "Pix");
        String hash2 = PluggyImport.txExternalId("p1", "", "acc", 1000, 500, "Pix");
        checkEq("sem id, hash estável", hash1, hash2);
    }

    private static void testAuditRegressions() {
        // auditoria 1.8.2: direção no hash sem id
        String debit = PluggyImport.txExternalId("p1", "", "acc", 1000, -500, "Pix");
        String credit = PluggyImport.txExternalId("p1", "", "acc", 1000, 500, "Pix");
        check("hash sem id separa debito e credito", !debit.equals(credit));
        // data inexistente não rola de mês; ISO sem segundos com offset
        check("data invalida nao rola",
                PluggyImport.parseDate("2026-02-31") == 0);
        check("mes invalido nao rola",
                PluggyImport.parseDate("2026-13-01") == 0);
        check("iso sem segundos respeita offset",
                PluggyImport.parseDate("2026-12-10T12:00-03:00")
                        == PluggyImport.parseDate("2026-12-10T12:00:00-03:00"));
        // overflow e JSON profundo não derrubam
        check("centsOf infinito vira zero",
                PluggyImport.centsOf(Double.POSITIVE_INFINITY) == 0);
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 5000; i++) deep.append('[');
        check("json profundo rejeitado sem stack overflow",
                PluggyImport.parseJson(deep.toString()) == null);
        // estorno parcial entra na categoria do gasto
        PluggyImport.Tx expense = new PluggyImport.Tx();
        expense.income = false; expense.cents = 10000;
        expense.ts = 1000000; expense.profileId = "p1";
        expense.desc = "Loja Central"; expense.setCat("Compras online");
        expense.countsFlow = true;
        PluggyImport.Tx refund = new PluggyImport.Tx();
        refund.income = true; refund.cents = 3000;
        refund.ts = 1000000; refund.profileId = "p1";
        refund.desc = "Estorno Loja Central";
        refund.setTags("open-finance,estorno");
        refund.countsFlow = false;
        java.util.List<PluggyImport.Tx> pair =
                new java.util.ArrayList<PluggyImport.Tx>();
        pair.add(expense); pair.add(refund);
        PluggyImport.markRefundPairs(pair);
        check("estorno parcial conta liquido certo",
                expense.countsFlow && refund.countsFlow
                        && "Compras online".equals(refund.cat));
    }

    private static void testHttpErrors() {
        check("401 fala de credencial",
                PluggyImport.httpErrorMessage(401).contains("credenciais"));
        check("404 fala de itemId",
                PluggyImport.httpErrorMessage(404).contains("itemId"));
        check("429 fala de esperar",
                PluggyImport.httpErrorMessage(429).contains("esperar"));
        check("500 preserva dados locais",
                PluggyImport.httpErrorMessage(500).contains("ficaram como estavam"));
    }

    /**
     * Regressão do print de 30/12/2026: o banco dizia gastos de dezembro
     * de R$ 2.346,15 e o Bolso R$ 3.721,11, diferença de R$ 1.374,96 de
     * movimentação interna contada como gasto (e a volta, como entrada).
     * Fixture fictícia no formato Pluggy, sem category (como no Passport).
     */
    private static void testDecemberFixture() {
        String json = "{\"results\":["
                + txJson("d1", "2026-12-03", "Pix enviado para loja desconhecida", -1073.00, "DEBIT", "POSTED", "PIX") + ","
                + txJson("d2", "2026-12-05", "Aposta Pixbet", -609.00, "DEBIT", "POSTED", "PIX") + ","
                + txJson("d3", "2026-12-07", "Tarifa pacote de servicos", -207.00, "DEBIT", "POSTED", "PACOTE_TARIFA_SERVICOS") + ","
                + txJson("d4", "2026-12-09", "Supermercado Exemplo", -300.00, "DEBIT", "POSTED", "CARTAO") + ","
                + txJson("d5", "2026-12-11", "Droga Raia Exemplo", -157.15, "DEBIT", "POSTED", "CARTAO") + ","
                // movimentação interna: sai para a reserva e volta depois
                + txJson("i1", "2026-12-04", "Dinheiro reservado", -1374.96, "DEBIT", "POSTED", "OUTROS") + ","
                + txJson("i2", "2026-12-20", "Resgate aplicacao financeira", 1374.96, "CREDIT", "POSTED", "RESGATE_APLIC_FINANCEIRA") + ","
                + txJson("r1", "2026-12-29", "Rendimentos", 0.13, "CREDIT", "POSTED", "RENDIMENTO_APLIC_FINANCEIRA")
                + "]}";
        long now = PluggyImport.parseDate("2026-12-30");
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bankAccount(), "p1", "Fernando Exemplo", now);
        long flowOut = 0, flowIn = 0, outros = 0;
        for (PluggyImport.Tx t : page.txs) {
            if (!t.countsFlow) continue;
            if (t.income) flowIn += t.cents;
            else {
                flowOut += t.cents;
                if ("Outros".equals(t.cat)) outros += t.cents;
            }
        }
        checkEq("dezembro fecha com o banco: gastos 2.346,15", 234615L, flowOut);
        checkEq("resgate não vira entrada do mês", 13L, flowIn);
        checkEq("Outros deixa de ser 89%: só o não identificado", 107300L, outros);
        checkEq("jogos de azar pela descrição", "Jogos de azar", page.txs.get(1).cat);
        checkEq("taxas pelo operationType", "Taxas", page.txs.get(2).cat);
        checkEq("mercado pela descrição", "Mercado", page.txs.get(3).cat);
        checkEq("saúde pela descrição", "Saúde", page.txs.get(4).cat);
        check("reserva fora do fluxo, dentro do extrato",
                !page.txs.get(5).countsFlow
                        && page.txs.get(5).tags.contains("movimentacao-interna"));
        check("resgate fora do fluxo", !page.txs.get(6).countsFlow);
        checkEq("rendimento categorizado", "Rendimentos", page.txs.get(7).cat);

        // Re-sincronizar reclassifica o que já estava importado como Outros.
        Set<String> existing = new HashSet<String>();
        for (PluggyImport.Tx t : page.txs) existing.add(t.externalId);
        PluggyImport.Plan plan = PluggyImport.plan(
                page.txs, existing, new HashSet<String>());
        checkEq("re-sync não cria de novo", 0, plan.toCreate.size());
        checkEq("re-sync atualiza todos (reclassifica)",
                page.txs.size(), plan.toUpdate.size());
    }

    private static String txJson(String id, String date, String desc, double amount,
                                 String type, String status, String operationType) {
        return "{\"id\":\"" + id + "\",\"date\":\"" + date + "\""
                + ",\"description\":\"" + desc + "\""
                + ",\"amount\":" + amount
                + ",\"type\":\"" + type + "\""
                + ",\"status\":\"" + status + "\""
                + ",\"operationType\":\"" + operationType + "\""
                + ",\"category\":null}";
    }

    private static void testInternalAndPending() {
        long now = PluggyImport.parseDate("2026-12-30");
        String json = "{\"results\":["
                // agendado futuro: fora do mês
                + txJson("f1", "2027-01-05", "Boleto agendado", -500, "DEBIT", "PENDING", "BOLETO") + ","
                // compra pendente já realizada: conta
                + txJson("f2", "2026-12-28", "Loja Exemplo", -80, "DEBIT", "PENDING", "CARTAO") + ","
                // PENDING e POSTED do mesmo fato, ids diferentes
                + txJson("f3", "2026-12-27", "Pix enviado para Maria Exemplo", -120, "DEBIT", "PENDING", "PIX") + ","
                + txJson("f4", "2026-12-28", "Pix enviado para Maria Exemplo", -120, "DEBIT", "POSTED", "PIX") + ","
                // Pix para outra pessoa no mesmo banco NÃO é interno
                + txJson("f5", "2026-12-26", "Pix enviado para Joao Exemplo", -200, "DEBIT", "POSTED", "TRANSFERENCIA_MESMA_INSTITUICAO") + ","
                // Pix para si mesmo, nome completo
                + txJson("f6", "2026-12-25", "Pix enviado para Fernando Exemplo", -300, "DEBIT", "POSTED", "PIX")
                + "]}";
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bankAccount(), "p1", "Fernando Exemplo", now);
        check("agendado futuro fora do fluxo", !page.txs.get(0).countsFlow
                && page.txs.get(0).tags.contains("pendente-futuro"));
        check("pendente já realizado conta", page.txs.get(1).countsFlow);
        check("pix para outra pessoa conta", page.txs.get(4).countsFlow);
        check("pix para si mesmo é interno", !page.txs.get(5).countsFlow);

        // Dedupe: sem existir no aparelho, só o POSTED é criado.
        PluggyImport.Plan plan = PluggyImport.plan(page.txs,
                new HashSet<String>(), new HashSet<String>());
        boolean pendingCreated = false;
        for (PluggyImport.Tx t : plan.toCreate) {
            if (t.externalId.endsWith(":f3")) pendingCreated = true;
        }
        check("PENDING duplicado não é criado", !pendingCreated);
        checkEq("duplicado contado", 1, plan.duplicatesInPayload);

        // Dedupe: PENDING já importado antes vira update fora do fluxo.
        String json2 = "{\"results\":["
                + txJson("f3", "2026-12-27", "Pix enviado para Maria Exemplo", -120, "DEBIT", "PENDING", "PIX") + ","
                + txJson("f4", "2026-12-28", "Pix enviado para Maria Exemplo", -120, "DEBIT", "POSTED", "PIX")
                + "]}";
        PluggyImport.Page page2 = PluggyImport.parseTransactions(
                json2, bankAccount(), "p1", "Fernando Exemplo", now);
        Set<String> existing = new HashSet<String>();
        existing.add("pluggy:p1:f3");
        PluggyImport.Plan plan2 = PluggyImport.plan(
                page2.txs, existing, new HashSet<String>());
        boolean pendingReclassified = false;
        for (PluggyImport.Tx t : plan2.toUpdate) {
            if (t.externalId.endsWith(":f3") && !t.countsFlow
                    && t.tags.contains("duplicado-pendente")) {
                pendingReclassified = true;
            }
        }
        check("PENDING antigo reclassificado fora do fluxo", pendingReclassified);

        // Par entre contas vinculadas: sai de uma, entra na outra.
        PluggyImport.Account other = new PluggyImport.Account();
        other.id = "acc-other";
        other.type = PluggyAccountKind.BANK;
        String outJson = "{\"results\":[" + txJson("x1", "2026-12-15",
                "Transferencia enviada", -700, "DEBIT", "POSTED", "TED") + "]}";
        String inJson = "{\"results\":[" + txJson("x2", "2026-12-15",
                "Transferencia recebida", 700, "CREDIT", "POSTED", "TED") + "]}";
        List<PluggyImport.Tx> pair = new ArrayList<PluggyImport.Tx>();
        pair.addAll(PluggyImport.parseTransactions(outJson, bankAccount(), "p1").txs);
        pair.addAll(PluggyImport.parseTransactions(inJson, other, "p1").txs);
        PluggyImport.plan(pair, new HashSet<String>(), new HashSet<String>());
        check("par entre contas próprias fora do fluxo",
                !pair.get(0).countsFlow && !pair.get(1).countsFlow);
    }

    private static void testCategoryByDescription() {
        checkEq("bet vira jogos", "Jogos de azar",
                PluggyImport.mapCategory("", "Betano aposta", false));
        checkEq("juros vira taxas", "Taxas",
                PluggyImport.mapCategory("", "Juros cheque especial", false));
        checkEq("uber vira transporte", "Transporte",
                PluggyImport.mapCategory("", "Uber viagem", false));
        // Palavra genérica é sugestão (confiança média), não categoria
        // automática: mapCategory só devolve alta confiança.
        checkEq("aluguel é sugestão, não automática", "Outros",
                PluggyImport.mapCategory("", "Aluguel dezembro", false));
        checkEq("restaurante é sugestão, não automática", "Outros",
                PluggyImport.mapCategory("", "Restaurante Exemplo", false));
        checkEq("salario pela descricao", "Salário/Freela",
                PluggyImport.mapCategory("", "Salario empresa", true));
        checkEq("mercado pago não é mercado", "Outros",
                PluggyImport.mapCategory("", "Pagamento Mercado Pago", false));
    }

    /** Mês é split ano/mês da data local do lançamento, em
        America/Sao_Paulo. A diferença restante é classificação, não mês. */
    private static void testMonthBoundary() {
        long dec = PluggyImport.parseDate("2026-12-30T12:00:00-03:00");
        check("01/12 00:30 -03 é dezembro", PluggyImport.sameMonth(
                PluggyImport.parseDate("2026-12-01T00:30:00-03:00"), dec));
        check("30/11 23:30 -03 não é dezembro", !PluggyImport.sameMonth(
                PluggyImport.parseDate("2026-11-30T23:30:00-03:00"), dec));
        check("01/12 02:30 UTC ainda é 30/11 no Brasil", !PluggyImport.sameMonth(
                PluggyImport.parseDate("2026-12-01T02:30:00.000Z"), dec));
        check("01/01 00:30 -03 não é dezembro", !PluggyImport.sameMonth(
                PluggyImport.parseDate("2027-01-01T00:30:00-03:00"), dec));
        checkEq("monthIndex dezembro", 2026 * 12 + 11,
                PluggyImport.monthIndex(dec));
        check("monthStart é 01/12 local",
                PluggyImport.monthStart(dec)
                        == PluggyImport.parseDate("2026-12-01T00:00:00-03:00"));
        check("nextMonthStart é 01/01 local",
                PluggyImport.nextMonthStart(dec)
                        == PluggyImport.parseDate("2027-01-01T00:00:00-03:00"));
        // Lançamento de novembro sincronizado em dezembro não entra em
        // dezembro: quem manda é a data dele.
        String json = "{\"results\":["
                + txJson("n1", "2026-11-15", "Supermercado Exemplo", -500,
                        "DEBIT", "POSTED", "CARTAO") + ","
                + txJson("n2", "2026-12-15", "Supermercado Exemplo", -300,
                        "DEBIT", "POSTED", "CARTAO")
                + "]}";
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bankAccount(), "p1", "Fernando Exemplo", dec);
        long decOut = 0;
        for (PluggyImport.Tx t : page.txs) {
            if (t.countsFlow && !t.income && PluggyImport.sameMonth(t.ts, dec)) {
                decOut += t.cents;
            }
        }
        checkEq("novembro sincronizado em dezembro fica fora", 30000L, decOut);
    }

    /** Checkpoint: segunda sincronização busca o mínimo, falha não avança. */
    private static void testCheckpoint() {
        long sync1 = PluggyImport.parseDate("2026-12-30T11:40:00-03:00");
        PluggyImport.Tx old = new PluggyImport.Tx();
        old.ts = PluggyImport.parseDate("2026-12-29");
        old.status = PluggyStatus.POSTED;
        java.util.List<PluggyImport.Tx> fetched =
                new ArrayList<PluggyImport.Tx>();
        fetched.add(old);
        PluggyImport.Checkpoint cp = PluggyImport.advanceCheckpoint(
                null, fetched, sync1, true);
        checkEq("checkpoint guarda maior data processada", old.ts, cp.lastTxTs);
        checkEq("checkpoint guarda instante do sucesso", sync1, cp.lastSyncTs);
        long since = PluggyImport.fetchSince(cp);
        checkEq("janela é checkpoint menos sobreposição",
                old.ts - PluggyImport.CHECKPOINT_OVERLAP_MS, since);

        PluggyImport.Tx ancient = new PluggyImport.Tx();
        ancient.ts = PluggyImport.parseDate("2026-11-01");
        ancient.status = PluggyStatus.POSTED;
        java.util.List<PluggyImport.Tx> oldPage =
                new ArrayList<PluggyImport.Tx>();
        oldPage.add(ancient);
        check("página antiga para a paginação",
                PluggyImport.pageBeforeWindow(oldPage, since));
        check("lançamento antigo fora da janela",
                !PluggyImport.inFetchWindow(ancient, since));
        PluggyImport.Tx pending = new PluggyImport.Tx();
        pending.ts = ancient.ts;
        pending.status = PluggyStatus.PENDING;
        check("pendente entra na janela para virar postado",
                PluggyImport.inFetchWindow(pending, since));
        PluggyImport.Tx fresh = new PluggyImport.Tx();
        fresh.ts = PluggyImport.parseDate("2026-12-30");
        fresh.status = PluggyStatus.POSTED;
        check("lançamento novo depois do checkpoint entra",
                PluggyImport.inFetchWindow(fresh, since));

        PluggyImport.Checkpoint failed = PluggyImport.advanceCheckpoint(
                cp, fetched, sync1 + 1000, false);
        checkEq("falha não avança checkpoint", cp.lastTxTs, failed.lastTxTs);
        checkEq("falha não muda último sucesso", cp.lastSyncTs, failed.lastSyncTs);

        // Virada do mês: checkpoint de dezembro continua valendo em janeiro.
        long jan = PluggyImport.parseDate("2027-01-02T10:00:00-03:00");
        PluggyImport.Tx janTx = new PluggyImport.Tx();
        janTx.ts = PluggyImport.parseDate("2027-01-01");
        java.util.List<PluggyImport.Tx> janFetched =
                new ArrayList<PluggyImport.Tx>();
        janFetched.add(janTx);
        PluggyImport.Checkpoint cpJan = PluggyImport.advanceCheckpoint(
                cp, janFetched, jan, true);
        check("checkpoint atravessa a virada do mês",
                cpJan.lastTxTs == janTx.ts && cpJan.lastTxTs > cp.lastTxTs);

        java.util.Map<String, PluggyImport.Checkpoint> map =
                new java.util.LinkedHashMap<String, PluggyImport.Checkpoint>();
        map.put("pluggy:p1:acc-bank", cpJan);
        java.util.Map<String, PluggyImport.Checkpoint> back =
                PluggyImport.decodeCheckpoints(PluggyImport.encodeCheckpoints(map));
        check("checkpoint sobrevive a encode/decode",
                back.get("pluggy:p1:acc-bank").lastTxTs == janTx.ts);
    }

    /** Fatura parcial de cartão com compras já no app não duplica;
        parcela de empréstimo é saída de dívida; estorno com par sai
        dos dois lados. */
    private static void testResidualDecember() {
        long now = PluggyImport.parseDate("2026-12-30");
        String json = "{\"results\":["
                + txJson("g1", "2026-12-03", "Pix enviado para loja desconhecida", -1073.00, "DEBIT", "POSTED", "PIX") + ","
                + txJson("g2", "2026-12-05", "Aposta Pixbet", -609.00, "DEBIT", "POSTED", "PIX") + ","
                + txJson("g3", "2026-12-07", "Tarifa pacote de servicos", -207.00, "DEBIT", "POSTED", "PACOTE_TARIFA_SERVICOS") + ","
                + txJson("g4", "2026-12-09", "Supermercado Exemplo", -300.00, "DEBIT", "POSTED", "CARTAO") + ","
                + txJson("g5", "2026-12-11", "Droga Raia Exemplo", -157.15, "DEBIT", "POSTED", "CARTAO") + ","
                // resíduo de 137,30 que o banco não conta como gasto
                + txJson("x1", "2026-12-12", "Pagamento parcial fatura Cartão Exemplo", -80.00, "DEBIT", "POSTED", "OUTROS") + ","
                + txJson("x2", "2026-12-13", "Parcela emprestimo", -37.30, "DEBIT", "POSTED", "OPERACAO_CREDITO") + ","
                + txJson("x3", "2026-12-14", "Compra loja exemplo", -20.00, "DEBIT", "POSTED", "CARTAO") + ","
                + txJson("x4", "2026-12-16", "Estorno compra loja exemplo", 20.00, "CREDIT", "POSTED", "ESTORNO")
                + "]}";
        PluggyImport.DebtContext ctx = new PluggyImport.DebtContext();
        PluggyImport.CardEvidence ev = new PluggyImport.CardEvidence();
        ev.profileId = "p1";
        ev.name = "Cartão Exemplo";
        ev.hasPurchases = true;
        ev.purchaseCents = 100000;
        ev.invoiceCents = 100000;
        ctx.cards.add(ev);
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bankAccount(), "p1", "Fernando Exemplo", now, null, ctx);
        PluggyImport.plan(page.txs, new HashSet<String>(),
                new HashSet<String>(), "Fernando Exemplo");
        long flowOut = 0, flowIn = 0;
        for (PluggyImport.Tx t : page.txs) {
            if (!t.countsFlow) continue;
            if (t.income) flowIn += t.cents; else flowOut += t.cents;
        }
        checkEq("dezembro: consumo 2.346,15 + parcela de dívida 37,30",
                238345L, flowOut);
        checkEq("estorno não vira entrada", 0L, flowIn);
        check("pagamento parcial de fatura vinculada fora do fluxo",
                !page.txs.get(5).countsFlow && page.txs.get(5).cardPayment);
        check("parcela de empréstimo conta como dívida",
                page.txs.get(6).countsFlow
                && PluggyImport.CAT_DEBT.equals(page.txs.get(6).cat));
        check("gasto estornado sai do fluxo com o par",
                !page.txs.get(7).countsFlow && !page.txs.get(8).countsFlow);
        check("empréstimo pela descrição",
                PluggyImport.isLoanMovement("Credito pessoal liberado", 0));
        check("pix para conta própria com banco citado é interno",
                PluggyImport.isInternalMovement(
                        "Pix enviado para Fernando Exemplo conta Mercado Pago",
                        PluggyImport.opFlags("PIX"), "Fernando"));
        check("pix para parente sem banco citado conta",
                !PluggyImport.isInternalMovement(
                        "Pix enviado para Fernando Exemplo", PluggyImport.opFlags("PIX"), "Fernando"));
    }

    /** Entradas simétricas às saídas: só renda real conta. Transferência
        própria entrando, empréstimo, estorno e resgate ficam fora. */
    private static void testEntriesDecember() {
        long now = PluggyImport.parseDate("2026-12-30");
        String json = "{\"results\":["
                + txJson("e1", "2026-12-05", "Salario empresa exemplo", 2000.00, "CREDIT", "POSTED", "FOLHA_PAGAMENTO") + ","
                + txJson("e2", "2026-12-06", "Pix recebido de Maria Exemplo", 300.00, "CREDIT", "POSTED", "PIX") + ","
                + txJson("e3", "2026-12-07", "Rendimentos", 10.00, "CREDIT", "POSTED", "RENDIMENTO_APLIC_FINANCEIRA") + ","
                + txJson("e4", "2026-12-08", "Pix recebido de Fernando Exemplo conta Mercado Pago", 900.00, "CREDIT", "POSTED", "PIX") + ","
                + txJson("e5", "2026-12-09", "Emprestimo liberado", 500.00, "CREDIT", "POSTED", "OPERACAO_CREDITO") + ","
                + txJson("e6", "2026-12-10", "Estorno compra loja exemplo", 25.00, "CREDIT", "POSTED", "ESTORNO") + ","
                + txJson("e7", "2026-12-11", "Resgate aplicacao financeira", 400.00, "CREDIT", "POSTED", "RESGATE_APLIC_FINANCEIRA")
                + "]}";
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bankAccount(), "p1", "Fernando", now);
        PluggyImport.plan(page.txs, new HashSet<String>(),
                new HashSet<String>(), "Fernando");
        long flowIn = 0;
        for (PluggyImport.Tx t : page.txs) {
            if (t.countsFlow && t.income) flowIn += t.cents;
        }
        checkEq("entradas de dezembro só com renda real", 231000L, flowIn);
        check("salário continua entrada", page.txs.get(0).countsFlow);
        check("pix de outra pessoa continua entrada", page.txs.get(1).countsFlow);
        check("rendimento continua entrada", page.txs.get(2).countsFlow);
        check("transferência própria entrando fora do fluxo",
                !page.txs.get(3).countsFlow);
        check("empréstimo não é renda", !page.txs.get(4).countsFlow
                && PluggyImport.CAT_DEBT.equals(page.txs.get(4).cat));
        check("estorno não vira entrada", !page.txs.get(5).countsFlow);
        check("resgate voltando fora do fluxo", !page.txs.get(6).countsFlow);
    }

    /** Print real de 30/12/2026: devolução ZAMP e gasto ZAMP no mesmo
        dia contavam os dois; terceiro com o mesmo valor não pode casar. */
    private static void testRefundDevolucao() {
        long now = PluggyImport.parseDate("2026-12-30");
        String json = "{\"results\":["
                + txJson("z1", "2026-12-07", "Pix enviado ZAMP S.A.", -172.60, "DEBIT", "POSTED", "PIX") + ","
                + txJson("z2", "2026-12-07", "Devolução de Pix enviado ZAMP S.A.", 172.60, "CREDIT", "POSTED", "PIX") + ","
                + txJson("z3", "2026-12-07", "Pix enviado Vitor Silva Santos", -172.60, "DEBIT", "POSTED", "PIX")
                + "]}";
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bankAccount(), "p1", "Fernando", now);
        PluggyImport.plan(page.txs, new HashSet<String>(),
                new HashSet<String>(), "Fernando");
        check("devolução é estorno, não entrada",
                !page.txs.get(1).countsFlow
                        && "Estorno".equals(page.txs.get(1).cat)
                        && page.txs.get(1).tags.contains("estorno"));
        check("gasto devolvido sai do fluxo com o par",
                !page.txs.get(0).countsFlow
                        && page.txs.get(0).tags.contains("estorno-par"));
        check("terceiro de mesmo valor continua contando",
                page.txs.get(2).countsFlow);
        long flowIn = 0, flowOut = 0;
        for (PluggyImport.Tx t : page.txs) {
            if (!t.countsFlow) continue;
            if (t.income) flowIn += t.cents; else flowOut += t.cents;
        }
        checkEq("par de devolução fora dos dois lados (entrada)", 0L, flowIn);
        checkEq("par de devolução fora dos dois lados (saída)", 17260L, flowOut);
    }

    private static PluggyImport.Tx manualTx(String desc, boolean income,
            long cents, String date, String account, String tags) {
        PluggyImport.Tx t = new PluggyImport.Tx();
        t.desc = desc;
        t.income = income;
        t.cents = cents;
        t.ts = PluggyImport.parseDate(date);
        t.accountExternalId = account;
        t.setTags(tags);
        t.catKey = Categorizer.extractKey(desc);
        t.catSource = CatSource.AUTO;
        return t;
    }

    /**
     * Print de 30/12/2026 12:22: a 1.3.2 tirou DOIS gastos de
     * R$ 172,60 (ZAMP devolvido e Pix do Vitor), quando só o ZAMP
     * devia sair. Par é um para um, conta diferente sozinha não casa
     * contraparte diferente, e marca errada antiga volta ao fluxo.
     */
    private static void testRefundOneToOneAndRepair() {
        // Cenário exato: devolução ZAMP, gasto ZAMP e gasto Vitor,
        // mesmo valor e mesmo dia, contas diferentes.
        List<PluggyImport.Tx> txs = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx zampOut = manualTx("Pix enviado ZAMP S.A.", false,
                17260, "2026-12-07", "acc-a", "open-finance");
        PluggyImport.Tx refund = manualTx("Devolução de Pix enviado ZAMP S.A.",
                true, 17260, "2026-12-07", "acc-b", "open-finance,estorno");
        refund.setCat("Estorno");
        refund.countsFlow = false;
        PluggyImport.Tx vitor = manualTx("Pix enviado Vitor Silva Santos",
                false, 17260, "2026-12-07", "acc-a", "open-finance");
        txs.add(zampOut); txs.add(refund); txs.add(vitor);
        PluggyImport.markInternalPairs(txs, "Fernando");
        PluggyImport.markRefundPairs(txs);
        check("devolução fora das entradas", !refund.countsFlow);
        check("gasto ZAMP devolvido fora dos gastos", !zampOut.countsFlow);
        check("Pix do Vitor continua contando nos gastos", vitor.countsFlow);

        // Duas devoluções iguais casam com dois gastos distintos,
        // nunca o mesmo gasto duas vezes nem um terceiro.
        List<PluggyImport.Tx> two = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx g1 = manualTx("Pix enviado ZAMP S.A.", false,
                10000, "2026-12-05", "acc-a", "open-finance");
        PluggyImport.Tx g2 = manualTx("Pix enviado ZAMP S.A.", false,
                10000, "2026-12-20", "acc-a", "open-finance");
        PluggyImport.Tx third = manualTx("Pix enviado Vitor Silva Santos",
                false, 10000, "2026-12-06", "acc-a", "open-finance");
        PluggyImport.Tx r1 = manualTx("Devolução de Pix enviado ZAMP S.A.",
                true, 10000, "2026-12-06", "acc-a", "open-finance,estorno");
        PluggyImport.Tx r2 = manualTx("Devolução de Pix enviado ZAMP S.A.",
                true, 10000, "2026-12-21", "acc-a", "open-finance,estorno");
        r1.countsFlow = false; r2.countsFlow = false;
        two.add(g1); two.add(g2); two.add(third); two.add(r1); two.add(r2);
        PluggyImport.markRefundPairs(two);
        check("duas devoluções casam com dois gastos distintos",
                !g1.countsFlow && !g2.countsFlow);
        check("terceiro de mesmo valor não casa", third.countsFlow);

        // Lançamento antigo marcado errado pela 1.3.2 volta ao fluxo
        // sem sincronizar: Vitor como movimentação interna automática
        // e como par de estorno são desfeitos, o par certo é refeito.
        List<PluggyImport.Tx> old = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx oldZamp = manualTx("Pix enviado ZAMP S.A.", false,
                17260, "2026-12-07", "acc-a", "open-finance,estorno-par");
        oldZamp.countsFlow = false;
        PluggyImport.Tx oldRefund = manualTx(
                "Devolução de Pix enviado ZAMP S.A.", true, 17260,
                "2026-12-07", "acc-b", "open-finance,estorno");
        oldRefund.setCat("Estorno");
        oldRefund.countsFlow = false;
        PluggyImport.Tx oldVitor = manualTx("Pix enviado Vitor Silva Santos",
                false, 17260, "2026-12-07", "acc-a",
                "open-finance,movimentacao-interna");
        oldVitor.setCat("Movimentação interna");
        oldVitor.countsFlow = false;
        old.add(oldZamp); old.add(oldRefund); old.add(oldVitor);
        PluggyImport.repairWrongInternal(old, "Fernando");
        PluggyImport.recomputeRefundPairs(old);
        check("Pix do Vitor marcado errado volta ao fluxo", oldVitor.countsFlow
                && !oldVitor.tags.contains("movimentacao-interna"));
        check("par certo refeito do zero", !oldZamp.countsFlow
                && oldZamp.tags.contains("estorno-par"));
        check("devolução continua fora das entradas", !oldRefund.countsFlow);

        // Aprendizado do usuário não é desfeito pela varredura.
        PluggyImport.Tx learned = manualTx("Pix enviado Vitor Silva Santos",
                false, 17260, "2026-12-07", "acc-a",
                "open-finance,movimentacao-interna");
        learned.setCat("Movimentação interna");
        learned.catSource = CatSource.LEARNED;
        learned.countsFlow = false;
        List<PluggyImport.Tx> keep = new ArrayList<PluggyImport.Tx>();
        keep.add(learned);
        PluggyImport.repairWrongInternal(keep, "Fernando");
        check("movimentação interna aprendida é respeitada", !learned.countsFlow);
    }


    /**
     * Print de 30/12/2026 12:38: na 1.3.3 os gastos continuaram
     * R$ 2.138,25, o Pix do Vitor não voltou. A migração da 1.3.4
     * recalcula do zero o formato gravado antigo, inclusive com
     * perna oposta da mesma contraparte e origem ausente, preserva
     * manual/aprendido e é idempotente.
     */
    private static void testStoredFlowMigration() {
        List<PluggyImport.Tx> stored = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx vitor = manualTx("Pix enviado Vitor Silva Santos",
                false, 17260, "2026-12-07", "acc-a",
                "open-finance,movimentacao-interna");
        vitor.setCat("Movimentação interna");
        vitor.catSource = CatSource.NONE; // origem ausente, formato antigo
        vitor.countsFlow = false;
        vitor.profileId = "p1";
        // Perna oposta da mesma contraparte: a varredura antiga
        // desistia aqui e o gasto ficava fora para sempre.
        PluggyImport.Tx vitorIn = manualTx("Pix recebido Vitor Silva Santos",
                true, 5000, "2026-12-20", "acc-a", "open-finance");
        vitorIn.profileId = "p1";
        PluggyImport.Tx zampOut = manualTx("Pix enviado ZAMP S.A.", false,
                17260, "2026-12-07", "acc-a", "open-finance,estorno-par");
        zampOut.countsFlow = false;
        zampOut.profileId = "p1";
        PluggyImport.Tx refund = manualTx(
                "Devolução de Pix enviado ZAMP S.A.", true, 17260,
                "2026-12-07", "acc-b", "open-finance,estorno");
        refund.setCat("Estorno");
        refund.countsFlow = false;
        refund.profileId = "p1";
        PluggyImport.Tx manualInternal = manualTx(
                "Pix enviado Maria Oliveira", false, 9000, "2026-12-10",
                "acc-a", "open-finance,movimentacao-interna");
        manualInternal.setCat("Movimentação interna");
        manualInternal.catSource = CatSource.MANUAL;
        manualInternal.countsFlow = false;
        manualInternal.profileId = "p1";
        PluggyImport.Tx learnedInternal = manualTx(
                "Pix enviado Conta Reserva Exemplo", false, 7000,
                "2026-12-11", "acc-a", "open-finance,movimentacao-interna");
        learnedInternal.setCat("Movimentação interna");
        learnedInternal.catSource = CatSource.NONE;
        learnedInternal.countsFlow = false;
        learnedInternal.profileId = "p1";
        stored.add(vitor); stored.add(vitorIn); stored.add(zampOut);
        stored.add(refund); stored.add(manualInternal);
        stored.add(learnedInternal);
        Map<String, String> owners = new HashMap<String, String>();
        owners.put("p1", "Fernando");
        Set<String> learnedKeys = new HashSet<String>();
        learnedKeys.add("p1|out|" + learnedInternal.catKey);
        int changed = PluggyImport.migrateStoredFlow(
                stored, owners, learnedKeys);
        check("migração mexeu no gravado antigo", changed > 0);
        check("Pix do Vitor volta aos gastos", vitor.countsFlow
                && !"Movimentação interna".equals(vitor.cat)
                && !vitor.tags.contains("movimentacao-interna"));
        check("par ZAMP fora dos dois lados", !zampOut.countsFlow
                && zampOut.tags.contains("estorno-par")
                && !refund.countsFlow);
        check("manual interno intacto", !manualInternal.countsFlow
                && "Movimentação interna".equals(manualInternal.cat));
        check("aprendido interno intacto", !learnedInternal.countsFlow);
        int again = PluggyImport.migrateStoredFlow(
                stored, owners, learnedKeys);
        checkEq("migração idempotente", 0, again);
        check("idempotente mantém Vitor contando", vitor.countsFlow);
    }


    /**
     * Caso real de 30/12/2026: Mercado Pago dizia R$ 2.346,15 de
     * gastos em dezembro e o Bolso R$ 2.138,25. A diferença exata de
     * R$ 207,90 era um Pix para Nu Pagamentos S.A., fatura atrasada
     * renegociada de cartão externo, excluído como se as compras já
     * estivessem no app. Não estavam.
     */
    private static void testDebtInvoiceLogic() {
        long now = PluggyImport.parseDate("2026-12-30");
        String nuJson = "{\"results\":["
                + txJson("nu1", "2026-12-15",
                        "Pix enviado Nu Pagamentos S.A. fatura atrasada renegociada",
                        -207.90, "DEBIT", "POSTED", "PIX")
                + "]}";
        // Sem cartão Nubank vinculado e sem compras no app: dívida externa.
        PluggyImport.Page external = PluggyImport.parseTransactions(
                nuJson, bankAccount(), "p1", "Fernando Exemplo", now);
        PluggyImport.Tx nu = external.txs.get(0);
        check("caso real R$ 207,90 conta como saída do mês", nu.countsFlow);
        checkEq("caso real cai em Dívidas e financiamentos",
                PluggyImport.CAT_DEBT, nu.cat);
        check("caso real não é perna de fatura vinculada",
                !nu.cardPayment && nu.tags.contains("divida-externa"));

        // Mesmo pagamento com cartão vinculado e compras já no app:
        // fora do fluxo, sem duplicar o gasto das compras.
        PluggyImport.DebtContext tracked = new PluggyImport.DebtContext();
        PluggyImport.CardEvidence nubank = new PluggyImport.CardEvidence();
        nubank.profileId = "p1";
        nubank.name = "Nubank";
        nubank.hasPurchases = true;
        nubank.purchaseCents = 50000;
        nubank.invoiceCents = 20790;
        tracked.cards.add(nubank);
        PluggyImport.Page linked = PluggyImport.parseTransactions(
                nuJson, bankAccount(), "p1", "Fernando Exemplo", now,
                null, tracked);
        check("fatura vinculada com compras fora do fluxo",
                !linked.txs.get(0).countsFlow
                && linked.txs.get(0).cardPayment
                && linked.txs.get(0).tags.contains("pagamento-fatura"));

        // Cartão local com compras lançadas também prova duplicação.
        PluggyImport.DebtContext local = new PluggyImport.DebtContext();
        PluggyImport.CardEvidence localCard = new PluggyImport.CardEvidence();
        localCard.name = "Nubank Roxinho";
        localCard.hasPurchases = true;
        localCard.purchaseCents = 30000;
        local.cards.add(localCard);
        PluggyImport.Page localPage = PluggyImport.parseTransactions(
                nuJson, bankAccount(), "p1", "Fernando Exemplo", now,
                null, local);
        check("fatura de cartão local com compras fora do fluxo",
                !localPage.txs.get(0).countsFlow);

        // Pagamento maior que tudo que foi comprado no app é dívida
        // de fora, mesmo com cartão vinculado.
        nubank.purchaseCents = 10000;
        nubank.invoiceCents = 10000;
        PluggyImport.Page bigger = PluggyImport.parseTransactions(
                nuJson, bankAccount(), "p1", "Fernando Exemplo", now,
                null, tracked);
        check("pagamento maior que compras no app conta como dívida",
                bigger.txs.get(0).countsFlow
                && PluggyImport.CAT_DEBT.equals(bigger.txs.get(0).cat));

        // Contraparte é o dono: transferência própria, mesmo citando
        // instituição financeira.
        String ownJson = "{\"results\":["
                + txJson("own1", "2026-12-15",
                        "Pix enviado para Fernando Exemplo Nu Pagamentos",
                        -500.00, "DEBIT", "POSTED", "PIX")
                + "]}";
        PluggyImport.Page own = PluggyImport.parseTransactions(
                ownJson, bankAccount(), "p1", "Fernando Exemplo", now);
        PluggyImport.plan(own.txs, new HashSet<String>(),
                new HashSet<String>(), "Fernando Exemplo");
        check("pix para o dono em instituição é conta própria",
                !own.txs.get(0).countsFlow
                && "Movimentação interna".equals(own.txs.get(0).cat));

        // Só o nome da instituição, sem sinal de fatura/dívida: não
        // classifica como fatura sozinho. Conta em Outros e sugere.
        String ambJson = "{\"results\":["
                + txJson("amb1", "2026-12-15", "Pix enviado Nu Pagamentos S.A.",
                        -207.90, "DEBIT", "POSTED", "PIX")
                + "]}";
        PluggyImport.Page amb = PluggyImport.parseTransactions(
                ambJson, bankAccount(), "p1", "Fernando Exemplo", now);
        check("instituição sozinha não vira fatura automática",
                amb.txs.get(0).countsFlow
                && "Outros".equals(amb.txs.get(0).cat)
                && PluggyImport.CAT_DEBT.equals(amb.txs.get(0).suggestedCat)
                && amb.txs.get(0).tags.contains("confirmar-divida"));

        // Renegociação/quitação sai como dívida; empréstimo entrando
        // não é renda.
        String loanJson = "{\"results\":["
                + txJson("l1", "2026-12-10", "Renegociacao emprestimo Banco Exemplo",
                        -350.00, "DEBIT", "POSTED", "RENEGOCIACAO") + ","
                + txJson("l2", "2026-12-11", "Quitacao financiamento veiculo",
                        -1200.00, "DEBIT", "POSTED", "QUITACAO") + ","
                + txJson("l3", "2026-12-12", "Emprestimo liberado",
                        2000.00, "CREDIT", "POSTED", "OPERACAO_CREDITO")
                + "]}";
        PluggyImport.Page loans = PluggyImport.parseTransactions(
                loanJson, bankAccount(), "p1", "Fernando Exemplo", now);
        check("renegociação conta em Dívidas e financiamentos",
                loans.txs.get(0).countsFlow
                && PluggyImport.CAT_DEBT.equals(loans.txs.get(0).cat));
        check("quitação conta em Dívidas e financiamentos",
                loans.txs.get(1).countsFlow
                && PluggyImport.CAT_DEBT.equals(loans.txs.get(1).cat));
        check("entrada de empréstimo fora da renda",
                !loans.txs.get(2).countsFlow);

        // Lançamento antigo gravado excluído como fatura (só a marca
        // antiga guarda o sinal) volta como dívida externa na
        // migração; correção manual fica; rodar de novo não muda.
        List<PluggyImport.Tx> stored = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx oldNu = manualTx("Pix enviado Nu Pagamentos S.A.",
                false, 20790, "2026-12-15", "acc-a",
                "open-finance,pagamento-fatura");
        oldNu.setCat("Cartão de crédito");
        oldNu.cardPayment = true;
        oldNu.countsFlow = false;
        oldNu.profileId = "p1";
        PluggyImport.Tx manual = manualTx("Pix enviado Nu Pagamentos S.A.",
                false, 10000, "2026-12-16", "acc-a",
                "open-finance,pagamento-fatura");
        manual.setCat("Outros");
        manual.catSource = CatSource.MANUAL;
        manual.cardPayment = true;
        manual.countsFlow = false;
        manual.profileId = "p1";
        PluggyImport.Tx oldLoan = manualTx("Parcela emprestimo",
                false, 3730, "2026-12-13", "acc-a",
                "open-finance,movimentacao-interna,financiamento");
        oldLoan.setCat("Financiamento");
        oldLoan.countsFlow = false;
        oldLoan.profileId = "p1";
        stored.add(oldNu); stored.add(manual); stored.add(oldLoan);
        Map<String, String> owners = new HashMap<String, String>();
        owners.put("p1", "Fernando Exemplo");
        int changed = PluggyImport.migrateStoredFlow(
                stored, owners, new HashSet<String>(), null, null);
        check("migração reprocessa fatura antiga excluída", changed > 0);
        check("Pix Nu antigo volta como dívida externa",
                oldNu.countsFlow && !oldNu.cardPayment
                && PluggyImport.CAT_DEBT.equals(oldNu.cat)
                && oldNu.tags.contains("divida-externa"));
        check("parcela antiga volta como saída de dívida",
                oldLoan.countsFlow
                && PluggyImport.CAT_DEBT.equals(oldLoan.cat));
        check("correção manual preservada na migração",
                !manual.countsFlow && "Outros".equals(manual.cat));
        int again = PluggyImport.migrateStoredFlow(
                stored, owners, new HashSet<String>(), null, null);
        checkEq("migração de dívida idempotente", 0, again);
        check("idempotente mantém Nu contando", oldNu.countsFlow);

        // Aprendizado por contraparte: Nu como dívida ou conta
        // própria manda na sincronização seguinte.
        List<Categorizer.Association> learned =
                new ArrayList<Categorizer.Association>();
        Categorizer.learn(learned, "p1",
                Categorizer.extractKey("Pix enviado Nu Pagamentos S.A."),
                "Nu", PluggyImport.CAT_DEBT, false, true, now);
        PluggyImport.Page learnedPage = PluggyImport.parseTransactions(
                ambJson, bankAccount(), "p1", "Fernando Exemplo", now,
                learned, null);
        check("aprendido Nu dívida aplica sozinho",
                learnedPage.txs.get(0).countsFlow
                && PluggyImport.CAT_DEBT.equals(learnedPage.txs.get(0).cat)
                && 
                        learnedPage.txs.get(0).catSource == CatSource.LEARNED);
        List<Categorizer.Association> learnedInternal =
                new ArrayList<Categorizer.Association>();
        Categorizer.learn(learnedInternal, "p1",
                Categorizer.extractKey("Pix enviado Nu Pagamentos S.A."),
                "Nu", "Movimentação interna", false, true, now);
        PluggyImport.Page learnedIntPage = PluggyImport.parseTransactions(
                ambJson, bankAccount(), "p1", "Fernando Exemplo", now,
                learnedInternal, null);
        check("aprendido Nu conta própria sai do fluxo",
                !learnedIntPage.txs.get(0).countsFlow
                && "Movimentação interna".equals(
                        learnedIntPage.txs.get(0).cat));

        // Ambiguidade com volta do mesmo valor em outra conta vira
        // transferência própria pelo par, e a sugestão some.
        List<PluggyImport.Tx> pair = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx outAmb = manualTx("Pix enviado Nu Pagamentos S.A.",
                false, 20790, "2026-12-15", "acc-a",
                "open-finance,instituicao-financeira,confirmar-divida");
        outAmb.setCat("Outros");
        outAmb.suggestedCat = PluggyImport.CAT_DEBT;
        outAmb.profileId = "p1";
        PluggyImport.Tx inAmb = manualTx("Pix recebido Nu Pagamentos S.A.",
                true, 20790, "2026-12-16", "acc-b", "open-finance");
        inAmb.profileId = "p1";
        pair.add(outAmb); pair.add(inAmb);
        PluggyImport.markInternalPairs(pair, "Fernando Exemplo");
        check("ambíguo com volta vira transferência própria",
                !outAmb.countsFlow && !inAmb.countsFlow
                && outAmb.suggestedCat.isEmpty());
    }

    /** Estados curtos do swipe para sincronizar na home. */
    private static void testPullStates() {
        checkEq("puxando pouco", "Puxe para sincronizar",
                PluggyImport.pullLabel(30f, 80f, false, true));
        checkEq("passou do limiar", "Solte para sincronizar",
                PluggyImport.pullLabel(90f, 80f, false, true));
        checkEq("sincronizando", "Sincronizando...",
                PluggyImport.pullLabel(90f, 80f, true, true));
        checkEq("sem configurar não finge", "Configure o Open Finance no Perfil",
                PluggyImport.pullLabel(90f, 80f, false, false));
        checkEq("atualizou com novidade", "Atualizado agora",
                PluggyImport.syncDoneLabel(2, 0, true, true));
        checkEq("atualizou com correção", "Atualizado agora",
                PluggyImport.syncDoneLabel(0, 3, true, true));
        checkEq("nada mudou", "Já estava atualizado",
                PluggyImport.syncDoneLabel(0, 0, true, true));
        checkEq("falhou sem mudar nada", "Não deu para sincronizar",
                PluggyImport.syncDoneLabel(0, 0, false, true));
        checkEq("fim sem configurar", "Configure o Open Finance no Perfil",
                PluggyImport.syncDoneLabel(0, 0, true, false));
    }


    /**
     * Dezembro batendo exato com o banco: R$ 2.981,10 de terceiros
     * + R$ 0,65 de rendimento do saldo = R$ 2.981,75 de entradas.
     * Os R$ 0,09 de rendimento do Cofrinho "Casa" ficam fora das
     * entradas, igual ao banco (o assistente do Mercado Pago somou
     * os 0,09 por engano), e os R$ 9,36 de resgates também fora.
     */
    private static void testRevenueAuditAndSettings() {
        long now = PluggyImport.parseDate("2026-12-30");
        String json = "{\"results\":["
                + txJson("r1", "2026-12-05", "Pix recebido de Maria Exemplo", 2981.10, "CREDIT", "POSTED", "PIX") + ","
                + txJson("r2", "2026-12-06", "Rendimento do Cofrinho", 0.09, "CREDIT", "POSTED", "") + ","
                + txJson("r3", "2026-12-07", "Rendimentos", 0.65, "CREDIT", "POSTED", "RENDIMENTO_APLIC_FINANCEIRA") + ","
                + txJson("r4", "2026-12-08", "Dinheiro retirado do Cofrinho", 5.00, "CREDIT", "POSTED", "") + ","
                + txJson("r5", "2026-12-09", "Resgate do Cofrinho", 4.36, "CREDIT", "POSTED", "") + ","
                + txJson("r6", "2026-12-10", "Dinheiro guardado no Cofrinho", -20.00, "DEBIT", "POSTED", "") + ","
                + txJson("r7", "2026-12-11", "Estorno compra loja exemplo", 25.00, "CREDIT", "POSTED", "ESTORNO") + ","
                + txJson("r8", "2026-12-12", "Saque Banco24Horas", -100.00, "DEBIT", "POSTED", "SAQUE") + ","
                + txJson("r9", "2026-12-13", "Pix enviado para Fernando Exemplo conta Mercado Pago", -300.00, "DEBIT", "POSTED", "PIX")
                + "]}";
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bankAccount(), "p1", "Fernando", now);
        PluggyImport.FlowSettings off = new PluggyImport.FlowSettings();
        long flowIn = 0, flowOut = 0;
        for (PluggyImport.Tx t : page.txs) {
            if (!PluggyImport.countsInFlow(t.income, t.catKind, TxKind.NORMAL, t.tagMask,
                    t.ts, now, off)) continue;
            if (t.income) flowIn += t.cents; else flowOut += t.cents;
        }
        checkEq("receitas dezembro batem exato com o banco",
                298175L, flowIn);
        checkEq("aplicação, saque e conta própria fora dos gastos",
                0L, flowOut);
        check("rendimento do cofrinho fora das entradas, igual ao banco",
                !page.txs.get(1).countsFlow
                        && page.txs.get(1).tags.contains(
                                "rendimento-cofrinho")
                        && page.txs.get(1).suggestedCat.isEmpty());
        check("rendimento do saldo conta uma vez em Rendimentos",
                page.txs.get(2).countsFlow
                        && "Rendimentos".equals(page.txs.get(2).cat));
        check("resgate genérico fora das receitas",
                !page.txs.get(3).countsFlow
                        && page.txs.get(3).tags.contains("resgate-cofrinho"));
        check("resgate nomeado fora das receitas",
                !page.txs.get(4).countsFlow);
        check("estorno fora das receitas", !page.txs.get(6).countsFlow);
        checkEq("motivo resgate na auditoria",
                "Resgate de cofrinho: movimentação interna, fora das receitas",
                PluggyImport.auditReason(true, page.txs.get(3).catKind, TxKind.NORMAL, page.txs.get(3).tagMask, page.txs.get(3).ts, now,
                        off, page.txs.get(3).catSource));
        checkEq("motivo rendimento do cofrinho na auditoria",
                "Rendimento do cofrinho: fora das entradas, igual ao banco",
                PluggyImport.auditReason(true, page.txs.get(1).catKind, TxKind.NORMAL, page.txs.get(1).tagMask, page.txs.get(1).ts, now,
                        off, page.txs.get(1).catSource));
        checkEq("motivo rendimento do saldo na auditoria", "Rendimento",
                PluggyImport.auditReason(true, page.txs.get(2).catKind, TxKind.NORMAL, page.txs.get(2).tagMask, page.txs.get(2).ts, now,
                        off, page.txs.get(2).catSource));

        // Interruptores: ligados incluem, com motivo de configuração.
        PluggyImport.FlowSettings on = new PluggyImport.FlowSettings();
        on.includeOwnTransfers = true;
        on.includeWithdrawals = true;
        PluggyImport.Tx saque = page.txs.get(7);
        PluggyImport.Tx propria = page.txs.get(8);
        check("saque fora por padrão", !PluggyImport.countsInFlow(
                false, saque.catKind, TxKind.NORMAL, saque.tagMask, saque.ts, now, off));
        check("saque dentro quando ligado", PluggyImport.countsInFlow(
                false, saque.catKind, TxKind.NORMAL, saque.tagMask, saque.ts, now, on));
        check("conta própria fora por padrão",
                !PluggyImport.countsInFlow(false, propria.catKind, TxKind.NORMAL, propria.tagMask, propria.ts, now, off));
        check("conta própria dentro quando ligada",
                PluggyImport.countsInFlow(false, propria.catKind, TxKind.NORMAL, propria.tagMask, propria.ts, now, on));
        check("motivo saque ligado cita configuração",
                PluggyImport.auditReason(false, saque.catKind, TxKind.NORMAL, saque.tagMask,
                        saque.ts, now, on, saque.catSource)
                        .contains("sua configuração"));
        check("motivo conta própria ligada cita configuração",
                PluggyImport.auditReason(false, propria.catKind, TxKind.NORMAL, propria.tagMask, propria.ts, now, on,
                        propria.catSource).contains("sua configuração"));
        // Resgate não entra nem com interruptor de conta própria.
        check("resgate fora mesmo com conta própria ligada",
                !PluggyImport.countsInFlow(true, page.txs.get(3).catKind, TxKind.NORMAL, page.txs.get(3).tagMask, page.txs.get(3).ts, now, on));

        // Migração: resgate antigo gravado como receita sai,
        // rendimento do cofrinho contado pela 1.3.7 volta para fora
        // das entradas, manual fica.
        List<PluggyImport.Tx> old = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx oldRescue = manualTx(
                "Dinheiro retirado do Cofrinho", true, 936,
                "2026-12-08", "acc-a", "open-finance");
        oldRescue.setCat("Rendimentos");
        oldRescue.profileId = "p1";
        PluggyImport.Tx oldYield = manualTx("Rendimento do Cofrinho",
                true, 9, "2026-12-06", "acc-a",
                "open-finance,rendimento");
        oldYield.setCat("Rendimentos");
        oldYield.countsFlow = true;
        oldYield.profileId = "p1";
        PluggyImport.Tx manual = manualTx("Resgate do Cofrinho", true,
                500, "2026-12-09", "acc-a", "open-finance");
        manual.setCat("Outros");
        manual.catSource = CatSource.MANUAL;
        manual.profileId = "p1";
        PluggyImport.Tx oldSaque = manualTx("Saque terminal 24h", false,
                10000, "2026-12-12", "acc-a", "open-finance");
        oldSaque.setCat("Outros");
        oldSaque.profileId = "p1";
        old.add(oldRescue); old.add(oldYield); old.add(manual);
        old.add(oldSaque);
        Map<String, String> owners = new HashMap<String, String>();
        owners.put("p1", "Fernando");
        PluggyImport.migrateStoredFlow(old, owners,
                new HashSet<String>(), null, null);
        check("resgate antigo sai das receitas na migração",
                !oldRescue.countsFlow
                        && oldRescue.tags.contains("resgate-cofrinho"));
        check("rendimento do cofrinho da 1.3.7 volta para fora",
                !oldYield.countsFlow
                        && oldYield.tags.contains("rendimento-cofrinho"));
        check("manual preservado na migração",
                manual.countsFlow && "Outros".equals(manual.cat));
        check("saque antigo identificado e fora dos gastos",
                !oldSaque.countsFlow && oldSaque.tags.contains("saque"));
        int again = PluggyImport.migrateStoredFlow(old, owners,
                new HashSet<String>(), null, null);
        checkEq("migração de receitas idempotente", 0, again);
    }

    /**
     * Decisão do Fernando: bater exato com as entradas do banco.
     * O assistente do Mercado Pago admitiu que somou os R$ 0,09 do
     * Cofrinho "Casa" nas entradas por engano; o Bolso na 1.3.6 já
     * estava consistente em R$ 2.981,75 recebidos, R$ 2.346,15
     * gastos e R$ 635,60 de sobra. A 1.3.7 contou o rendimento do
     * cofrinho como receita; a migração devolve para fora, manual
     * e aprendido de Rendimentos vencem, e crédito genérico de
     * cofrinho fica fora sem sugestão para contar.
     */
    private static void testYieldResidualDecember() {
        long now = PluggyImport.parseDate("2026-12-30");
        List<PluggyImport.Tx> old = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx terceiros = manualTx(
                "Pix recebido de Maria Exemplo", true, 298110,
                "2026-12-05", "acc-a", "open-finance");
        terceiros.profileId = "p1";
        PluggyImport.Tx yield65 = manualTx("Rendimentos", true, 65,
                "2026-12-07", "acc-a", "open-finance,rendimento");
        yield65.setCat("Rendimentos");
        yield65.profileId = "p1";
        PluggyImport.Tx yield9 = manualTx("Rendimento do Cofrinho",
                true, 9, "2026-12-06", "acc-a",
                "open-finance,rendimento");
        yield9.setCat("Rendimentos");
        yield9.catSource = CatSource.AUTO;
        yield9.catKey = "cofrinho";
        yield9.countsFlow = true;
        yield9.profileId = "p1";
        PluggyImport.Tx rescue1 = manualTx(
                "Dinheiro retirado do Cofrinho", true, 500,
                "2026-12-08", "acc-a", "open-finance");
        rescue1.profileId = "p1";
        PluggyImport.Tx rescue2 = manualTx("Resgate do Cofrinho",
                true, 436, "2026-12-09", "acc-a", "open-finance");
        rescue2.profileId = "p1";
        PluggyImport.Tx gasto = manualTx("Pix enviado Nu Pagamentos",
                false, 234615, "2026-12-10", "acc-a",
                "open-finance,divida-externa");
        gasto.setCat(PluggyImport.CAT_DEBT);
        gasto.profileId = "p1";
        old.add(terceiros); old.add(yield65); old.add(yield9);
        old.add(rescue1); old.add(rescue2); old.add(gasto);
        Map<String, String> owners = new HashMap<String, String>();
        owners.put("p1", "Fernando");
        Set<String> learnedInternal = new HashSet<String>();
        learnedInternal.add("p1|in|cofrinho");
        PluggyImport.migrateStoredFlow(old, owners, learnedInternal,
                null, null);
        PluggyImport.FlowSettings off = new PluggyImport.FlowSettings();
        long flowIn = 0, flowOut = 0;
        for (PluggyImport.Tx t : old) {
            if (!PluggyImport.countsInFlow(t.income, t.catKind, TxKind.NORMAL, t.tagMask,
                    t.ts, now, off)) continue;
            if (t.income) flowIn += t.cents; else flowOut += t.cents;
        }
        checkEq("recebido bate exato com o banco em 2.981,75",
                298175L, flowIn);
        checkEq("gasto intacto em 2.346,15", 234615L, flowOut);
        checkEq("sobrou 635,60", 63560L, flowIn - flowOut);
        check("rendimento de 0,09 fora das entradas",
                !yield9.countsFlow
                        && yield9.tags.contains("rendimento-cofrinho")
                        && yield9.suggestedCat.isEmpty());
        checkEq("auditoria do 0,09 mostra fora igual ao banco",
                "Rendimento do cofrinho: fora das entradas, igual ao banco",
                PluggyImport.auditReason(true, yield9.catKind, TxKind.NORMAL, yield9.tagMask, yield9.ts, now, off, yield9.catSource));
        check("resgates de 9,36 continuam fora",
                !rescue1.countsFlow && !rescue2.countsFlow);
        int again = PluggyImport.migrateStoredFlow(old, owners,
                learnedInternal, null, null);
        checkEq("migração do resíduo idempotente", 0, again);

        // Variantes prováveis de descrição real do Mercado Pago.
        String[] yieldDescs = {
                "Rendimento", "Rendimentos", "Rendimento da conta",
                "Rendimento diário", "Crédito de rendimento",
                "Seu dinheiro rendeu", "Cofrinho rendeu",
                "Reserva rendeu", "Remuneração da conta",
                "Juros sobre saldo", "Juros creditados",
                "Rendimento da Reserva", "Rendimento da Caixinha"
        };
        for (String d : yieldDescs) {
            check("variante de rendimento: " + d,
                    PluggyImport.isYield(d, 0));
        }
        check("rendimento do cofrinho é de cofrinho",
                PluggyImport.isSavingsYield("Rendimento do Cofrinho", 0)
                        && PluggyImport.isSavingsYield("Cofrinho rendeu", 0)
                        && PluggyImport.isSavingsYield(
                                "Rendimento da Reserva", 0));
        check("rendimento do saldo não é de cofrinho",
                !PluggyImport.isSavingsYield("Rendimentos", 0)
                        && !PluggyImport.isSavingsYield(
                                "Seu dinheiro rendeu", 0)
                        && !PluggyImport.isSavingsYield(
                                "Juros sobre saldo", 0));
        check("operationType INTEREST é rendimento",
                PluggyImport.isYield("Mercado Pago", PluggyImport.opFlags("INTEREST")));
        check("operationType YIELD é rendimento",
                PluggyImport.isYield("Mercado Pago", PluggyImport.opFlags("YIELD")));

        // Crédito genérico pequeno de cofrinho: fora, sem sugestão.
        List<PluggyImport.Tx> amb = new ArrayList<PluggyImport.Tx>();
        PluggyImport.Tx generic = manualTx("Cofrinho", true, 9,
                "2026-12-06", "acc-a",
                "open-finance,movimentacao-interna");
        generic.setCat("Movimentação interna");
        generic.countsFlow = false;
        generic.profileId = "p1";
        PluggyImport.Tx genericBig = manualTx("Cofrinho", true, 50000,
                "2026-12-06", "acc-a", "open-finance");
        genericBig.profileId = "p1";
        PluggyImport.Tx manualYield = manualTx(
                "Rendimento do Cofrinho", true, 9, "2026-12-06",
                "acc-a", "open-finance,rendimento");
        manualYield.setCat("Rendimentos");
        manualYield.catSource = CatSource.MANUAL;
        manualYield.countsFlow = true;
        manualYield.profileId = "p1";
        PluggyImport.Tx learnedYield = manualTx(
                "Rendimento da Reserva", true, 9, "2026-12-06",
                "acc-a", "open-finance,rendimento");
        learnedYield.setCat("Rendimentos");
        learnedYield.catSource = CatSource.LEARNED;
        learnedYield.countsFlow = true;
        learnedYield.profileId = "p1";
        amb.add(generic); amb.add(genericBig); amb.add(manualYield);
        amb.add(learnedYield);
        PluggyImport.migrateStoredFlow(amb, owners,
                new HashSet<String>(), null, null);
        check("cofrinho genérico de 0,09 fora sem sugestão",
                !generic.countsFlow
                        && generic.suggestedCat.isEmpty()
                        && !generic.tags.contains("confirmar-rendimento"));
        check("auditoria do ambíguo mostra fora igual ao banco",
                PluggyImport.auditReason(true, generic.catKind, TxKind.NORMAL, generic.tagMask, generic.ts, now, off,
                        generic.catSource).contains("igual ao banco"));
        check("cofrinho genérico grande sem sugestão, interno",
                !genericBig.countsFlow
                        && genericBig.suggestedCat.isEmpty()
                        && genericBig.tags.contains(
                                "movimentacao-interna"));
        check("rendimento manual preservado contando",
                manualYield.countsFlow
                        && "Rendimentos".equals(manualYield.cat));
        check("rendimento aprendido preservado contando",
                learnedYield.countsFlow
                        && "Rendimentos".equals(learnedYield.cat));
        int ambAgain = PluggyImport.migrateStoredFlow(amb, owners,
                new HashSet<String>(), null, null);
        checkEq("migração do ambíguo idempotente", 0, ambAgain);

        // Falso positivo de cofrinho (relatório externo conferido):
        // Pix de terceiro com "reserva" no nome ou na observação é
        // receita, não movimentação interna. Sinal forte do banco
        // ("Rendimento do cofrinho", "Cofrinho" genérico) continua
        // fora das entradas, igual ao banco.
        String[][] fiveCases = {
            {"Pix recebido de Maria", "receita"},
            {"Rendimentos", "receita"},
            {"Rendimento do cofrinho", "interna"},
            {"Pix recebido de Reserva Restaurante", "receita"},
            {"Pix recebido de Maria - reserva de mesa", "receita"}
        };
        for (String[] c : fiveCases) {
            PluggyImport.Tx t = manualTx(c[0], true, 500,
                    "2026-12-11", "acc-a", "open-finance");
            t.profileId = "p1";
            PluggyImport.applyStrongMovement(t, c[0], "Fernando");
            boolean internal = !t.countsFlow
                    || PluggyImport.isInternalMovement(c[0], 0, "Fernando");
            check("cofrinho x terceiro: " + c[0] + " countsFlow="
                    + t.countsFlow + " cat=" + t.cat,
                    internal == c[1].equals("interna"));
        }
        check("ambiguo exige sinal forte",
                PluggyImport.isAmbiguousYieldCredit("Cofrinho", 9)
                        && PluggyImport.isAmbiguousYieldCredit("Cofrinho Casa", 9)
                        && !PluggyImport.isAmbiguousYieldCredit(
                                "Pix recebido de Reserva Restaurante", 500)
                        && !PluggyImport.isAmbiguousYieldCredit(
                                "Pix recebido de Maria - reserva de mesa", 500));
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FALHOU: " + name);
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
