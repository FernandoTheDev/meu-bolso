package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Testes headless da categorização inteligente e adaptativa.
 * Offline, sem Android: dicionário, confiança, aprendizado por perfil,
 * intermediário financeiro, movimentação interna e re-sync.
 */
public final class CategorizerTest {

    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        testDictionary();
        testKeyExtraction();
        testConfidence();
        testLearning();
        testInternalLearningAndResync();
        testPartialNamePair();
        testManualPreserved();
        System.out.println("Categorizer: " + checks + " verificações, "
                + failures + " falhas");
        if (failures > 0) System.exit(1);
    }

    private static Categorizer.Result classify(String desc, boolean income) {
        return Categorizer.classify(desc, "", "", 0, income, "p1", null);
    }

    private static void testDictionary() {
        checkEq("iFood delivery", "Alimentação/Delivery",
                classify("MP *IFOOD", false).cat);
        checkEq("iFood alta confiança", CatConfidence.HIGH,
                classify("Pagamento Pix iFood.com Agencia", false).confidence);
        checkEq("Uber transporte", "Transporte",
                classify("UBER *TRIP SAO PAULO BR", false).cat);
        checkEq("99 transporte", "Transporte",
                classify("99 Tecnologia Ltda", false).cat);
        checkEq("Shopee compras", "Compras online",
                classify("PAG*SHOPEE", false).cat);
        checkEq("Amazon compras", "Compras online",
                classify("AMAZON MKTPLACE", false).cat);
        checkEq("Amazon Prime streaming, não compra", "Streaming/Assinaturas",
                classify("AMAZON PRIME VIDEO", false).cat);
        checkEq("Mercado Livre compras", "Compras online",
                classify("MP *MERCADOLIVRE", false).cat);
        checkEq("Netflix streaming", "Streaming/Assinaturas",
                classify("NETFLIX.COM", false).cat);
        checkEq("Spotify streaming", "Streaming/Assinaturas",
                classify("SPOTIFY BR", false).cat);
        checkEq("Droga Raia saúde", "Saúde",
                classify("DROGA RAIA 1234 LINHARES ES", false).cat);
        checkEq("Drogasil saúde", "Saúde",
                classify("DROGASIL SA", false).cat);
        checkEq("Supermercado mercado", "Mercado",
                classify("EXTRABOM SUPERMERCADO", false).cat);
        checkEq("marca de gasto não categoriza entrada", "Outros",
                classify("Pix recebido de IFOOD", true).cat);
    }

    private static void testKeyExtraction() {
        checkEq("chave Pix pessoa", "maria oliveira",
                Categorizer.extractKey("Pix enviado para Maria Oliveira"));
        checkEq("intermediário não é destinatário", "maria oliveira",
                Categorizer.extractKey(
                        "Pagamento via Mercado Pago para Maria Oliveira"));
        checkEq("PagSeguro sai da frente", "padaria central",
                Categorizer.extractKey("PAGSEGURO*PADARIA CENTRAL"));
        checkEq("Stone sai da frente", "salao ana",
                Categorizer.extractKey("STONE*SALAO DA ANA LTDA"));
        checkEq("cidade/UF e sufixo fora", "droga raia",
                Categorizer.extractKey("DROGA RAIA LTDA LINHARES ES"));
        checkEq("CPF mascarado fora", "maria oliveira",
                Categorizer.extractKey("Pix para Maria Oliveira ***123456**"));
        checkEq("só intermediário não tem chave", "",
                Categorizer.extractKey("Pagamento Mercado Pago"));
        checkEq("Pix recebido remetente", "joao silva",
                Categorizer.extractKey("Pix recebido de Joao Silva"));
        // Pix via Mercado Pago para pessoa não vira compra no Mercado Livre.
        Categorizer.Result r = classify(
                "Pagamento via Mercado Pago para Maria Oliveira", false);
        checkEq("Pix via MP para pessoa fica Outros", "Outros", r.cat);
        checkEq("chave aprendível é a pessoa", "maria oliveira", r.key);
    }

    private static void testConfidence() {
        Categorizer.Result medium = classify("Salao Exemplo", false);
        checkEq("palavra genérica sugere Beleza", "Beleza", medium.cat);
        checkEq("confiança média", CatConfidence.MEDIUM, medium.confidence);
        checkEq("origem sugerida", CatSource.SUGGESTED, medium.source);
        Categorizer.Result low = classify("Pix enviado para Maria Oliveira", false);
        checkEq("sem informação fica Outros", "Outros", low.cat);
        checkEq("confiança baixa", CatConfidence.NONE, low.confidence);
        Categorizer.Result rent = classify("Aluguel dezembro", false);
        checkEq("aluguel sugere Moradia", "Moradia", rent.cat);
        checkEq("aluguel é média", CatConfidence.MEDIUM, rent.confidence);
    }

    private static void testLearning() {
        List<Categorizer.Association> learned =
                new ArrayList<Categorizer.Association>();
        // Exemplo do Fernando: Pix para Maria Oliveira é Beleza.
        Categorizer.learn(learned, "p1", "maria oliveira", "Maria Oliveira",
                "Beleza", false, true, 1000);
        Categorizer.Result next = Categorizer.classify(
                "Pix enviado para MARIA OLIVEIRA", "", "", 0, false, "p1", learned);
        checkEq("aprendido aplica nas próximas", "Beleza", next.cat);
        checkEq("aprendido alta confiança", CatConfidence.HIGH, next.confidence);
        checkEq("origem aprendida", CatSource.LEARNED, next.source);

        // Modo só sugerir.
        Categorizer.learn(learned, "p1", "maria oliveira", "Maria Oliveira",
                "Beleza", false, false, 2000);
        Categorizer.Result suggest = Categorizer.classify(
                "Pix enviado para Maria Oliveira", "", "", 0, false, "p1", learned);
        checkEq("modo sugerir é média", CatConfidence.MEDIUM, suggest.confidence);
        checkEq("modo sugerir sugere Beleza", "Beleza", suggest.cat);

        // Perfis separados não misturam aprendizado.
        Categorizer.Result otherProfile = Categorizer.classify(
                "Pix enviado para Maria Oliveira", "", "", 0, false, "p2", learned);
        checkEq("outro perfil não herda", "Outros", otherProfile.cat);

        // Direção separada: entrada da Maria não vira Beleza.
        Categorizer.Result income = Categorizer.classify(
                "Pix recebido de Maria Oliveira", "", "", 0, true, "p1", learned);
        checkEq("entrada não herda gasto aprendido", "Outros", income.cat);

        // Editar e remover.
        Categorizer.learn(learned, "p1", "maria oliveira", "Maria Oliveira",
                "Saúde", false, true, 3000);
        checkEq("editar troca categoria", "Saúde", Categorizer.classify(
                "Pix enviado para Maria Oliveira", "", "", 0, false, "p1",
                learned).cat);
        check("remover associação",
                Categorizer.remove(learned, "p1", "maria oliveira", false));
        checkEq("removida volta a Outros", "Outros", Categorizer.classify(
                "Pix enviado para Maria Oliveira", "", "", 0, false, "p1",
                learned).cat);

        // Persistência JSON ida e volta.
        Categorizer.learn(learned, "p1", "maria oliveira", "Maria Oliveira",
                "Beleza", false, true, 4000);
        List<Categorizer.Association> restored =
                Categorizer.decode(Categorizer.encode(learned));
        checkEq("encode/decode preserva", 1, restored.size());
        checkEq("decode categoria", "Beleza", restored.get(0).cat);
        check("decode modo automático", restored.get(0).auto);
        checkEq("decode lixo é lista vazia", 0,
                Categorizer.decode("não é json").size());
    }

    private static PluggyImport.Account bank() {
        PluggyImport.Account ac = new PluggyImport.Account();
        ac.id = "acc-bank";
        ac.type = PluggyAccountKind.BANK;
        ac.subtype = "CHECKING_ACCOUNT";
        return ac;
    }

    private static String txJson(String id, String date, String desc,
                                 double amount, String type) {
        return "{\"id\":\"" + id + "\",\"date\":\"" + date + "\""
                + ",\"description\":\"" + desc + "\""
                + ",\"amount\":" + amount
                + ",\"type\":\"" + type + "\""
                + ",\"status\":\"POSTED\",\"operationType\":null"
                + ",\"category\":null}";
    }

    /**
     * Marcar contraparte como movimentação interna: sai do fluxo nas
     * anteriores (re-sync reclassifica o antigo gravado como Outros) e
     * nas próximas, sobrevivendo a re-sync.
     */
    private static void testInternalLearningAndResync() {
        List<Categorizer.Association> learned =
                new ArrayList<Categorizer.Association>();
        Categorizer.learn(learned, "p1",
                Categorizer.extractKey("Pix enviado para Conta Reserva Exemplo"),
                "Conta Reserva Exemplo", "Movimentação interna",
                false, true, 1000);
        String json = "{\"results\":["
                + txJson("m1", "2026-12-10",
                        "Pix enviado para Conta Reserva Exemplo", -500, "DEBIT")
                + "]}";
        long now = PluggyImport.parseDate("2026-12-30");
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bank(), "p1", "Fernando", now, learned);
        PluggyImport.Tx incoming = page.txs.get(0);
        checkEq("interna aprendida categoriza", "Movimentação interna",
                incoming.cat);
        check("interna aprendida fora do fluxo", !incoming.countsFlow);
        check("interna aprendida com tag",
                incoming.tags.contains("movimentacao-interna"));

        // Lançamento antigo já gravado como Outros é reclassificado.
        Set<String> existing = new HashSet<String>();
        existing.add(incoming.externalId);
        PluggyImport.Plan plan = PluggyImport.plan(
                page.txs, existing, new HashSet<String>(), "Fernando");
        checkEq("re-sync atualiza o antigo", 1, plan.toUpdate.size());
        PluggyImport.MergedCategory merged = PluggyImport.mergeCategory(
                "Outros", CatSource.NONE, "", false, plan.toUpdate.get(0));
        checkEq("antigo Outros vira interna no re-sync",
                "Movimentação interna", merged.cat);
        check("antigo ganha tag interna no re-sync",
                merged.tags.contains("movimentacao-interna"));
    }

    /**
     * Regressão do bug confirmado na 1.2.1: Pix ida/volta de mesmo valor
     * para contraparte com nome parcial do dono, sem operationType e sem
     * palavra reserva/aplicação. O mês fecha só com o gasto real.
     */
    private static void testPartialNamePair() {
        String json = "{\"results\":["
                + txJson("g1", "2026-12-05", "MP *IFOOD", -100, "DEBIT") + ","
                + txJson("g2", "2026-12-08",
                        "Pix enviado para Fernando Ferreira Reis Cabral",
                        -1374.96, "DEBIT") + ","
                + txJson("g3", "2026-12-12",
                        "Pix recebido de Fernando Ferreira Reis Cabral",
                        1374.96, "CREDIT")
                + "]}";
        long now = PluggyImport.parseDate("2026-12-30");
        // Perfil se chama só "Fernando"; o Pix traz o nome completo.
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bank(), "p1", "Fernando", now, null);
        PluggyImport.plan(page.txs, new HashSet<String>(),
                new HashSet<String>(), "Fernando");
        long flowOut = 0, flowIn = 0;
        for (PluggyImport.Tx t : page.txs) {
            if (!t.countsFlow) continue;
            if (t.income) flowIn += t.cents;
            else flowOut += t.cents;
        }
        checkEq("mês fecha só com gasto real", 10000L, flowOut);
        checkEq("volta não vira entrada", 0L, flowIn);
        check("ida marcada interna", !page.txs.get(1).countsFlow
                && "Movimentação interna".equals(page.txs.get(1).cat));
        check("volta marcada interna", !page.txs.get(2).countsFlow);

        // Valores diferentes nos dois sentidos também são conta própria.
        String json2 = "{\"results\":["
                + txJson("h1", "2026-12-08",
                        "Pix enviado para Fernando Ferreira Reis Cabral",
                        -1000, "DEBIT") + ","
                + txJson("h2", "2026-12-20",
                        "Pix recebido de Fernando Ferreira Reis Cabral",
                        900, "CREDIT")
                + "]}";
        PluggyImport.Page page2 = PluggyImport.parseTransactions(
                json2, bank(), "p1", "Fernando", now, null);
        PluggyImport.plan(page2.txs, new HashSet<String>(),
                new HashSet<String>(), "Fernando");
        check("ida/volta valores diferentes fora do fluxo",
                !page2.txs.get(0).countsFlow && !page2.txs.get(1).countsFlow);

        // Pix para outra pessoa, um sentido só, continua gasto.
        String json3 = "{\"results\":["
                + txJson("k1", "2026-12-08",
                        "Pix enviado para Maria Oliveira", -200, "DEBIT")
                + "]}";
        PluggyImport.Page page3 = PluggyImport.parseTransactions(
                json3, bank(), "p1", "Fernando", now, null);
        PluggyImport.plan(page3.txs, new HashSet<String>(),
                new HashSet<String>(), "Fernando");
        check("Pix para outra pessoa conta", page3.txs.get(0).countsFlow);
    }

    private static void testManualPreserved() {
        String json = "{\"results\":["
                + txJson("n1", "2026-12-10",
                        "Pix enviado para Maria Oliveira", -150, "DEBIT")
                + "]}";
        long now = PluggyImport.parseDate("2026-12-30");
        PluggyImport.Page page = PluggyImport.parseTransactions(
                json, bank(), "p1", "Fernando", now, null);
        PluggyImport.Tx incoming = page.txs.get(0);
        // Correção manual sobrevive ao re-sync com valor/descrição novos.
        PluggyImport.MergedCategory merged = PluggyImport.mergeCategory(
                "Beleza", CatSource.MANUAL, "", false, incoming);
        checkEq("manual preservada no re-sync", "Beleza", merged.cat);
        checkEq("origem manual preservada", CatSource.MANUAL,
                merged.source);
        // Sugestão dispensada para a mesma categoria é respeitada.
        String json2 = "{\"results\":["
                + txJson("n2", "2026-12-10", "Salao Exemplo", -80, "DEBIT")
                + "]}";
        PluggyImport.Page page2 = PluggyImport.parseTransactions(
                json2, bank(), "p1", "Fernando", now, null);
        PluggyImport.Tx sug = page2.txs.get(0);
        checkEq("sugestão guardada", "Beleza", sug.suggestedCat);
        checkEq("sugestão mantém Outros", "Outros", sug.cat);
        PluggyImport.MergedCategory dismissed = PluggyImport.mergeCategory(
                "Outros", CatSource.SUGGESTED, "Beleza", true, sug);
        check("dispensada continua dispensada",
                dismissed.suggestionDismissed);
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
