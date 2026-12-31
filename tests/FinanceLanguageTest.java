package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Regressão 1.8.2: correção estrutural da linguagem financeira.
 * Bateria combinatória temporal, projeção com relógio controlado,
 * datas estritas, negação/correção, entidades numéricas, hipótese e
 * devolução. Resultado financeiro final e fila, não só extração.
 */
public class FinanceLanguageTest {
    static int passed = 0, failed = 0;

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FALHOU: " + name); }
    }

    static long ts(int y, int m, int d, int h) {
        Calendar c = Calendar.getInstance(FinanceTime.TZ);
        c.set(y, m - 1, d, h, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static InformalFinance.Result p(String s, long now) {
        return InformalFinance.parse(s, ResolveMode.NONE, now);
    }

    /** Soma projetada (confirmados vazios + pendentes) num período. */
    static long projected(String phrase, long now, PeriodKind period,
            boolean income) {
        InformalFinance.Result r = p(phrase, now);
        List<FinanceProjection.Entry> entries =
                new ArrayList<FinanceProjection.Entry>();
        for (InformalFinance.Action a : r.actions) {
            entries.add(FinanceProjection.pendingEntry(a, now, "p1", null));
        }
        FinanceProjection.Criteria c = new FinanceProjection.Criteria()
                .period(FinanceTime.periodRange(period, 0, now));
        return income ? FinanceProjection.sumIn(entries, c)
                : FinanceProjection.sumOut(entries, c);
    }

    public static void main(String[] args) {
        long dec31 = ts(2026, 12, 31, 15);
        long jan01 = ts(2027, 1, 1, 10);

        // ---- 1) bateria combinatória temporal: 162 combinações ----
        String[] inVerbs = {"recebi", "ganhei", "vendi"};
        String[] outVerbs = {"paguei", "gastei", "comprei"};
        String[][] periodPairs = {
            {"ontem", "hoje"}, {"hoje", "ontem"}, {"anteontem", "hoje"},
            {"ontem", "anteontem"}, {"hoje", "amanha"}, {"amanha", "hoje"}
        };
        int[] offsets = {-1, 0, -2, 1};
        String[] periodNames = {"ontem", "hoje", "anteontem", "amanha"};
        String[] connectors = {" e ", ", ", " "};
        int combos = 0;
        for (String iv : inVerbs) {
            for (String ov : outVerbs) {
                for (String[] pair : periodPairs) {
                    for (String conn : connectors) {
                        combos++;
                        String phrase = pair[0] + " " + iv + " 500" + conn
                                + pair[1] + " " + ov + " 200";
                        InformalFinance.Result r = p(phrase, dec31);
                        int e0 = 0, e1 = 0;
                        for (int i = 0; i < periodNames.length; i++) {
                            if (periodNames[i].equals(pair[0])) e0 = offsets[i];
                            if (periodNames[i].equals(pair[1])) e1 = offsets[i];
                        }
                        check("combo " + phrase,
                                r.actions.size() == 2
                                && r.actions.get(0).income
                                && !r.actions.get(1).income
                                && r.actions.get(0).hasDayOffset
                                && r.actions.get(0).dayOffset == e0
                                && r.actions.get(1).hasDayOffset
                                && r.actions.get(1).dayOffset == e1);
                    }
                }
            }
        }
        check("combinatoria 162", combos == 162);

        // marcador no fim da cláusula continua fechando a anterior
        InformalFinance.Result r = p(
                "paguei 20 no mercado ontem e gastei 40 na farmacia hoje", dec31);
        check("tempo fim clausula", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);
        r = p("ontem mercado 50 hoje farmacia 30", dec31);
        check("tempo implicito marcador antes", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);

        // ---- 2) projeção filtrada por período (histórico zerado) ----
        check("projecao hoje so hoje", projected(
                "gastei 20 ontem e 40 hoje quanto gastei hoje?",
                dec31, PeriodKind.HOJE, false) == 4000);
        check("projecao ontem so ontem", projected(
                "recebi 500 ontem e 100 hoje quanto recebi ontem?",
                dec31, PeriodKind.ONTEM, true) == 50000);
        check("projecao virada de ano mes", projected(
                "gastei 20 ontem e 30 hoje quanto gastei esse mes?",
                jan01, PeriodKind.MES, false) == 3000);
        check("projecao dezembro nao alimenta janeiro", projected(
                "recebi 500 ontem quanto recebi esse mes?",
                jan01, PeriodKind.MES, true) == 0);
        check("projecao mes dezembro inteiro", projected(
                "recebi 500 ontem e 100 hoje quanto recebi esse mes?",
                dec31, PeriodKind.MES, true) == 60000);
        // categoria filtra pendente igual confirmado
        r = p("gastei 25 no mercado e 30 na farmacia quanto gastei com mercado?",
                dec31);
        List<FinanceProjection.Entry> entries =
                new ArrayList<FinanceProjection.Entry>();
        for (InformalFinance.Action a : r.actions) {
            entries.add(FinanceProjection.pendingEntry(a, dec31, "p1", null));
        }
        FinanceProjection.Criteria byCat = new FinanceProjection.Criteria()
                .period(FinanceTime.periodRange(PeriodKind.MES, 0, dec31));
        byCat.category = "Mercado";
        check("projecao por categoria",
                FinanceProjection.sumOut(entries, byCat) == 2500);
        FinanceProjection.Criteria byProfile = new FinanceProjection.Criteria()
                .period(FinanceTime.periodRange(PeriodKind.MES, 0, dec31));
        byProfile.profileId = "outro";
        check("projecao por perfil isola",
                FinanceProjection.sumOut(entries, byProfile) == 0);
        // fila: ordem da frase e timestamp por ação
        r = p("ontem recebi 500 hoje paguei 200", dec31);
        List<FinanceProjection.PlannedAction> plan =
                FinanceProjection.planQueue(r.actions, dec31);
        check("fila ordem e datas", plan.size() == 2
                && plan.get(0).order == 0 && plan.get(1).order == 1
                && plan.get(0).ts < FinanceTime.startOfDay(dec31)
                && plan.get(1).ts >= FinanceTime.startOfDay(dec31));

        // ---- 3) datas estritas e calendário ----
        check("29/02/2024 valido", FinanceTime.isValidDate(2024, 2, 29));
        check("29/02/2026 invalido", !FinanceTime.isValidDate(2026, 2, 29));
        check("31/04 invalido", !FinanceTime.isValidDate(2026, 4, 31));
        check("1900 nao bissexto", !FinanceTime.isValidDate(1900, 2, 29));
        check("2000 bissexto", FinanceTime.isValidDate(2000, 2, 29));
        check("2100 nao bissexto", !FinanceTime.isValidDate(2100, 2, 29));
        r = p("gastei 50 no mercado dia 29/02/2026", dec31);
        check("parser data invalida pergunta", r.hasAmbiguity()
                && r.ambiguityKind == AmbiguityKind.DATA_INVALIDA
                && r.actions.isEmpty());
        r = p("paguei 50 dia 31/04", dec31);
        check("parser 31/04 pergunta", r.hasAmbiguity()
                && r.ambiguityKind == AmbiguityKind.DATA_INVALIDA);
        r = p("gastei 50 no mercado dia 29/02/2024", dec31);
        check("parser 29/02/2024 aceita", r.actions.size() == 1
                && r.actions.get(0).explicitDay == 29
                && r.actions.get(0).explicitYear == 2024);
        // últimos 30 dias: [hoje-29, amanhã), 30 dias de calendário
        long[] range30 = FinanceTime.periodRange(PeriodKind.DIAS_30, 0, dec31);
        check("30 dias inicio inclusivo",
                range30[0] == FinanceTime.startOfDay(ts(2026, 12, 2, 0)));
        check("30 dias fim exclusivo",
                range30[1] == FinanceTime.startOfDay(ts(2027, 1, 1, 0)));
        check("30 dias nao 31",
                (range30[1] - range30[0]) / 86400000L == 30);
        // mês passado sem dia não vira hoje
        r = p("paguei 200 de aluguel mes passado", dec31);
        check("mes passado impreciso", r.actions.size() == 1
                && r.actions.get(0).dateImprecise
                && FinanceTime.actionTimestamp(r.actions.get(0), dec31)
                        == FinanceTime.INVALID);
        r = p("paguei 200 de aluguel mes passado dia 5", dec31);
        check("mes passado com dia resolve", r.actions.size() == 1
                && !r.actions.get(0).dateImprecise
                && r.actions.get(0).explicitMonth == 11
                && r.actions.get(0).explicitDay == 5);

        // ---- 4) negação, exclusividade, autocorreção ----
        r = p("nao registra nada, gastei 50 no mercado e 30 na farmacia", dec31);
        check("global nenhuma pendente", r.actions.isEmpty()
                && r.suppressedCount == 2 && r.cancelled);
        r = p("paguei 25 na farmacia e 30 no mercado mas so registra a farmacia",
                dec31);
        check("exclusividade so farmacia", r.actions.size() == 1
                && r.actions.get(0).cents == 2500
                && r.actions.get(0).category.equals("Saúde")
                && r.suppressedCount == 1);
        r = p("paguei 50 no mercado, quer dizer 35", dec31);
        check("autocorrecao valor", r.actions.size() == 1
                && r.actions.get(0).cents == 3500
                && r.actions.get(0).category.equals("Mercado")
                && r.corrected);
        r = p("nao foi 50 no mercado, foi 30", dec31);
        check("correcao preserva categoria", r.actions.size() == 1
                && r.actions.get(0).cents == 3000
                && r.actions.get(0).category.equals("Mercado"));
        r = p("gastei 50 no mercado e 30 na farmacia nao registre nenhum dos dois",
                dec31);
        check("nenhum dos dois cancela tudo", r.actions.isEmpty()
                && r.suppressedCount == 2);

        // ---- 5) entidades numéricas ----
        r = p("comprei 2 cafes por 12 reais", dec31);
        check("quantidade cafe", r.actions.size() == 1
                && r.actions.get(0).cents == 1200);
        r = p("gastei 50 com 2 camisetas", dec31);
        check("quantidade camisetas", r.actions.size() == 1
                && r.actions.get(0).cents == 5000);
        r = p("paguei 3 parcelas de 50", dec31);
        check("parcela pergunta nunca 3", r.hasAmbiguity()
                && r.ambiguityKind == AmbiguityKind.PARCELAS
                && r.actions.isEmpty()
                && !r.allValues.contains(300L));
        r = InformalFinance.parse("paguei 3 parcelas de 50",
                ResolveMode.SUM, dec31);
        check("parcela total resolvido", r.actions.size() == 1
                && r.actions.get(0).cents == 15000
                && r.actions.get(0).installments == 3);
        r = InformalFinance.parse("paguei 3 parcelas de 50",
                ResolveMode.SEPARATE, dec31);
        check("parcela uma resolvida", r.actions.size() == 1
                && r.actions.get(0).cents == 5000);
        r = p("gastei 10 no mercado as 14:30", dec31);
        check("horario nao e dinheiro", r.actions.size() == 1
                && r.actions.get(0).cents == 1000
                && r.allValues.size() == 1);
        r = p("gastei 90 com desconto de 10% no mercado", dec31);
        check("percentual nao e dinheiro", r.actions.size() == 1
                && r.actions.get(0).cents == 9000);

        // ---- 6) hipótese e direção ----
        r = p("se eu gastar 50 quanto sobra?", dec31);
        check("simulacao se eu", r.simulation && r.actions.size() == 1
                && r.questions.size() == 1);
        r = p("simula se eu gastar 50 de uber", dec31);
        check("simulacao explicita", r.simulation
                && r.actions.size() == 1
                && r.actions.get(0).category.equals("Transporte"));
        r = p("recebi 500 mas devolvi 100", dec31);
        check("devolucao nao e segunda entrada", r.actions.size() == 2
                && r.actions.get(0).income && !r.actions.get(1).income
                && r.actions.get(1).cents == 10000);
        r = p("me devolveram 100 do mercado", dec31);
        check("devolveram e entrada", r.actions.size() == 1
                && r.actions.get(0).income);
        r = p("recebi reembolso de 80", dec31);
        check("reembolso entrada", r.actions.size() == 1
                && r.actions.get(0).income
                && r.actions.get(0).cents == 8000);

        // ---- auditoria profunda: regressões ----
        r = p("ontem recebi 500 no mercado hoje paguei 200 no uber", dec31);
        check("tempo com categoria no meio", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);
        r = p("gastei vinte e cinco e cinquenta no mercado", dec31);
        check("extenso reais e centavos", r.actions.size() == 1
                && r.actions.get(0).cents == 2550);
        r = p("recebi mil e meio", dec31);
        check("mil e meio", r.actions.size() == 1
                && r.actions.get(0).cents == 150000);
        r = p("recebi 2 milhoes", dec31);
        check("milhoes nao e quantidade", r.actions.size() == 1
                && r.actions.get(0).cents == 200000000L);
        r = p("comprei 2 camisetas de 30 cada", dec31);
        check("preco unitario vezes quantidade", r.actions.size() == 1
                && r.actions.get(0).cents == 6000);
        r = p("gastei 1000.50 no mercado", dec31);
        check("decimal com ponto", r.actions.size() == 1
                && r.actions.get(0).cents == 100050);
        r = p("paguei metade da divida de 1000", dec31);
        check("metade de valor citado", r.actions.size() == 1
                && r.actions.get(0).cents == 50000);
        r = p("paguei 30% de 1500 da divida", dec31);
        check("percentual de valor citado", r.actions.size() == 1
                && r.actions.get(0).cents == 45000);
        r = p("gastei 50 dos 200 que tinha", dec31);
        check("contexto de saldo nao duplica", r.actions.size() == 1
                && r.actions.get(0).cents == 5000);
        r = p("gastei 50 depois de amanha", dec31);
        check("depois de amanha", r.actions.size() == 1
                && r.actions.get(0).dayOffset == 2);
        r = p("paguei 50 no mercado, nao, 90, quer dizer 80", dec31);
        check("cadeia de correcao", r.actions.size() == 1
                && r.actions.get(0).cents == 8000
                && r.actions.get(0).category.equals("Mercado"));
        r = p("gastei 50 no mercado e 30 na farmacia cancela so o ultimo",
                dec31);
        check("cancela so o ultimo", r.actions.size() == 1
                && r.actions.get(0).cents == 5000);
        r = p("gastei 50 no mercado e 30 de aluguel, tudo menos aluguel",
                dec31);
        check("tudo menos categoria", r.actions.size() == 1
                && r.actions.get(0).cents == 5000);
        r = p("gasteeei 50 no mercadooo", dec31);
        check("letras repetidas", r.actions.size() == 1
                && r.actions.get(0).cents == 5000);
        r = p("tira 100 da caixinha", dec31);
        check("tira da caixinha", r.actions.size() == 1
                && r.actions.get(0).type == ActionType.BOX_WITHDRAW);
        r = p("gastei 50 semana retrasada", dec31);
        check("semana retrasada imprecisa", r.actions.size() == 1
                && r.actions.get(0).dateImprecise);
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 3000; i++) big.append("gastei 10 no mercado e ");
        r = p(big.toString(), dec31);
        check("mensagem gigante nao estoura", r.hasAmbiguity()
                && r.actions.isEmpty());

        // ---- 9) regressão 1.8.3: assimetria temporal ----
        // Marcador depois do valor/categoria fecha a cláusula
        // anterior; antes do verbo abre a seguinte. Todas as
        // permutações de posição, validando o timestamp final de
        // FinanceProjection.pendingEntry(), não só o parser.
        String[] inV = {"recebi", "ganhei", "vendi"};
        String[] outV = {"paguei", "gastei", "comprei"};
        String[][] pp = {
            {"ontem", "hoje"}, {"hoje", "ontem"}, {"anteontem", "hoje"},
            {"ontem", "anteontem"}, {"hoje", "amanha"}, {"amanha", "hoje"}
        };
        int[] dayFor = {-1, 0, -2, 1};
        String[] dayNames = {"ontem", "hoje", "anteontem", "amanha"};
        int permCombos = 0;
        for (String iv : inV) {
            for (String ov : outV) {
                for (String[] pair : pp) {
                    for (String conn : connectors) {
                        for (int pos = 0; pos < 4; pos++) {
                            permCombos++;
                            String first = (pos & 1) == 0
                                    ? pair[0] + " " + iv + " 500"
                                    : iv + " 500 " + pair[0];
                            String second = (pos & 2) == 0
                                    ? pair[1] + " " + ov + " 200"
                                    : ov + " 200 " + pair[1];
                            String phrase = first + conn + second;
                            InformalFinance.Result pr = p(phrase, dec31);
                            int e0 = 0, e1 = 0;
                            for (int i = 0; i < dayNames.length; i++) {
                                if (dayNames[i].equals(pair[0])) e0 = dayFor[i];
                                if (dayNames[i].equals(pair[1])) e1 = dayFor[i];
                            }
                            boolean ok = pr.actions.size() == 2;
                            if (ok) {
                                long t0 = FinanceProjection.pendingEntry(
                                        pr.actions.get(0), dec31, "p1", null).ts;
                                long t1 = FinanceProjection.pendingEntry(
                                        pr.actions.get(1), dec31, "p1", null).ts;
                                long day0 = FinanceTime.startOfDay(dec31)
                                        + e0 * 86400000L;
                                long day1 = FinanceTime.startOfDay(dec31)
                                        + e1 * 86400000L;
                                ok = t0 >= day0 && t0 < day0 + 86400000L
                                        && t1 >= day1
                                        && t1 < day1 + 86400000L;
                            }
                            check("permutacao " + phrase, ok);
                        }
                    }
                }
            }
        }
        check("permutacoes 648", permCombos == 648);
        r = p("recebi 500 ontem e paguei 200 hoje", dec31);
        check("invertido com e", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);
        r = p("recebi 1000 ontem paguei 250 de aluguel hoje", dec31);
        check("invertido com categoria nao inverte", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0
                && r.actions.get(1).category.equals("Moradia"));
        r = p("paguei 20 no mercado ontem gastei 40 na farmacia hoje", dec31);
        check("invertido implicito categoria", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);
        r = p("mercado 50 ontem farmacia 30 hoje", dec31);
        check("par implicito invertido", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);

        // ---- 10) regressão 1.8.3: identidade semântica ----
        // Padaria e mercado caem na mesma categoria normalizada;
        // exclusividade/negação resolvem pelo rótulo textual.
        r = p("paguei 45 no mercado e 20 na padaria mas so registra a padaria",
                dec31);
        check("so padaria mantem so padaria", r.actions.size() == 1
                && r.actions.get(0).cents == 2000
                && r.actions.get(0).description.equals("Padaria")
                && r.suppressedCount == 1);
        r = p("paguei 45 no mercado e 20 na padaria, nao lanca o mercado",
                dec31);
        check("nao lanca mercado mantem padaria", r.actions.size() == 1
                && r.actions.get(0).cents == 2000
                && r.actions.get(0).description.equals("Padaria"));
        r = p("paguei 45 no mercado e 20 na padaria, nao lanca a padaria",
                dec31);
        check("nao lanca padaria mantem mercado", r.actions.size() == 1
                && r.actions.get(0).cents == 4500
                && r.actions.get(0).description.equals("Mercado"));
        r = p("paguei 45 no mercado e 20 na padaria, tudo menos padaria",
                dec31);
        check("tudo menos padaria", r.actions.size() == 1
                && r.actions.get(0).cents == 4500);
        r = p("paguei 45 no mercado mas so registra o supermercado", dec31);
        check("sinonimo cai para categoria", r.actions.size() == 1
                && r.actions.get(0).cents == 4500);

        r = p("paguei 45 no mercado e 20 na padaria, quer dizer 50 no mercado",
                dec31);
        check("correcao mira rotulo nao ultima", r.actions.size() == 2
                && r.actions.get(0).cents == 5000
                && r.actions.get(0).description.equals("Mercado")
                && r.actions.get(1).cents == 2000);
        r = p("paguei 45 no mercado e 20 na padaria mas so a padaria", dec31);
        check("exclusividade sem verbo", r.actions.size() == 1
                && r.actions.get(0).cents == 2000);
        r = p("paguei 45 no mercado e 20 na padaria, registra so os 20",
                dec31);
        check("exclusividade por valor", r.actions.size() == 1
                && r.actions.get(0).cents == 2000
                && r.suppressedCount == 1);
        r = p("gastei 50 no mercado mes passado", dec31);
        List<FinanceProjection.Entry> imprecise =
                new ArrayList<FinanceProjection.Entry>();
        for (InformalFinance.Action a : r.actions) {
            imprecise.add(FinanceProjection.pendingEntry(a, dec31, "p1", null));
        }
        check("impreciso fora do saldo projetado",
                FinanceProjection.pendingBalanceDelta(imprecise, "p1", null) == 0);

        System.out.println("FinanceLanguageTest: " + passed + " ok, "
                + failed + " falhas");
        if (failed > 0) System.exit(1);
    }
}
