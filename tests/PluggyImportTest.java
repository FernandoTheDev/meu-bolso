package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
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
        ac.type = "BANK";
        return ac;
    }

    private static PluggyImport.Account creditAccount() {
        PluggyImport.Account ac = new PluggyImport.Account();
        ac.id = "acc-card";
        ac.type = "CREDIT";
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
        check("pagamento de fatura marcado", page.txs.get(3).cardPayment
                && page.txs.get(3).tags.contains("pagamento-fatura"));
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
