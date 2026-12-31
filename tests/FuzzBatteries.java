package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

/**
 * Geradores reproduzíveis das baterias de fuzz da linguagem
 * financeira, com seeds fixas registradas aqui. Qualquer pessoa
 * roda e obtém exatamente os mesmos casos:
 *
 *   javac -encoding UTF-8 -d build/tests \
 *     src/br/com/fernandothedev/exemplo/Types.java \
 *     src/br/com/fernandothedev/exemplo/Money.java \
 *     src/br/com/fernandothedev/exemplo/FinanceTime.java \
 *     src/br/com/fernandothedev/exemplo/FinanceProjection.java \
 *     src/br/com/fernandothedev/exemplo/InformalFinance.java \
 *     tests/FuzzBatteries.java
 *   java -cp build/tests br.com.fernandothedev.exemplo.FuzzBatteries
 *   java -cp build/tests br.com.fernandothedev.exemplo.FuzzBatteries 100000
 *
 * Sem argumento roda a bateria de regressão (contagens abaixo);
 * com argumento N roda N casos em cada bateria aleatória. A
 * bateria temporal combinatória é exaustiva nas permutações de
 * posição do marcador (antes/depois de cada ação) e sempre roda
 * inteira. Esperado é conhecido por construção do gerador, nunca
 * derivado do parser; a validação vai até o timestamp final de
 * FinanceProjection.pendingEntry(), não só até a extração.
 */
public class FuzzBatteries {
    // Seeds fixas das baterias executadas na 1.8.2/1.8.3.
    static final long SEED_TEMPORAL = 20261231L;
    static final long SEED_INFORMAL = 424242L;
    static final long SEED_IDENTITY = 777001L;
    static final long SEED_NUMERIC = 13579L;

    static int passed = 0, failed = 0;

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            if (failed <= 20) System.out.println("FALHOU: " + name);
        }
    }

    static long ts(int y, int m, int d, int h) {
        Calendar c = Calendar.getInstance(FinanceTime.TZ);
        c.set(y, m - 1, d, h, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static int dayOf(long ms) {
        Calendar c = Calendar.getInstance(FinanceTime.TZ);
        c.setTimeInMillis(ms);
        return c.get(Calendar.DAY_OF_MONTH);
    }

    public static void main(String[] args) {
        int randomCases = args.length > 0
                ? Integer.parseInt(args[0]) : 5000;
        long now = ts(2026, 12, 31, 15);
        int temporal = temporalPermutations(now);
        int informal = informalRandom(now, randomCases);
        int identity = identityRandom(now, randomCases);
        int numeric = numericRandom(now, randomCases);
        System.out.println("FuzzBatteries: temporal combinatoria "
                + temporal + " casos (seed " + SEED_TEMPORAL + "), "
                + "informal " + informal + " (seed " + SEED_INFORMAL
                + "), identidade " + identity + " (seed "
                + SEED_IDENTITY + "), numerico " + numeric
                + " (seed " + SEED_NUMERIC + ")");
        System.out.println("FuzzBatteries: " + passed + " ok, "
                + failed + " falhas");
        if (failed > 0) System.exit(1);
    }

    /**
     * Todas as permutações de posição do marcador temporal:
     * antes/depois de cada uma das duas ações, verbos de entrada
     * e saída, pares de períodos e conectores (e, vírgula, nada).
     * 3x3 verbos x 6 pares x 3 conectores x 4 posições = 648.
     */
    static int temporalPermutations(long now) {
        String[] inVerbs = {"recebi", "ganhei", "vendi"};
        String[] outVerbs = {"paguei", "gastei", "comprei"};
        String[][] pairs = {
            {"ontem", "hoje"}, {"hoje", "ontem"}, {"anteontem", "hoje"},
            {"ontem", "anteontem"}, {"hoje", "amanha"}, {"amanha", "hoje"}
        };
        String[] connectors = {" e ", ", ", " "};
        int cases = 0;
        for (String iv : inVerbs) {
            for (String ov : outVerbs) {
                for (String[] pair : pairs) {
                    for (String conn : connectors) {
                        for (int pos = 0; pos < 4; pos++) {
                            cases++;
                            boolean firstBefore = (pos & 1) == 0;
                            boolean secondBefore = (pos & 2) == 0;
                            String first = firstBefore
                                    ? pair[0] + " " + iv + " 500"
                                    : iv + " 500 " + pair[0];
                            String second = secondBefore
                                    ? pair[1] + " " + ov + " 200"
                                    : ov + " 200 " + pair[1];
                            String phrase = first + conn + second;
                            InformalFinance.Result r = InformalFinance
                                    .parse(phrase, ResolveMode.NONE, now);
                            boolean ok = r.actions.size() == 2;
                            if (ok) {
                                long ts0 = FinanceProjection.pendingEntry(
                                        r.actions.get(0), now, "p1", null).ts;
                                long ts1 = FinanceProjection.pendingEntry(
                                        r.actions.get(1), now, "p1", null).ts;
                                ok = dayOf(ts0) == expectedDay(pair[0])
                                        && dayOf(ts1) == expectedDay(pair[1])
                                        && r.actions.get(0).income
                                        && !r.actions.get(1).income;
                            }
                            check("temporal " + phrase, ok);
                        }
                    }
                }
            }
        }
        return cases;
    }

    static String strip(String s) {
        return java.text.Normalizer.normalize(s,
                java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    static int expectedDay(String period) {
        // referência 31/12/2026
        if (period.equals("ontem")) return 30;
        if (period.equals("anteontem")) return 29;
        if (period.equals("amanha")) return 1;
        return 31;
    }

    /**
     * Mensagens informais aleatórias com esperado por construção:
     * 1 a 4 ações (entrada/saída, valor, categoria), conector
     * aleatório ou nenhum, abreviação e cortesia opcionais.
     */
    static int informalRandom(long now, int cases) {
        Random rnd = new Random(SEED_INFORMAL);
        String[] cats = {"mercado", "farmacia", "padaria", "uber",
            "aluguel", "internet", "almoco", "gasolina"};
        String[] outVerbs = {"gastei", "paguei", "comprei"};
        String[] connectors = {" e ", ", ", " ", " e mais "};
        for (int i = 0; i < cases; i++) {
            int n = 1 + rnd.nextInt(4);
            StringBuilder phrase = new StringBuilder();
            List<Long> expected = new ArrayList<Long>();
            if (rnd.nextBoolean()) phrase.append("bibo ");
            for (int a = 0; a < n; a++) {
                if (a > 0) phrase.append(connectors[rnd.nextInt(connectors.length)]);
                boolean income = rnd.nextInt(4) == 0;
                int value = 5 + rnd.nextInt(900);
                expected.add(value * 100L);
                if (income) {
                    phrase.append("recebi ").append(value);
                } else {
                    phrase.append(outVerbs[rnd.nextInt(outVerbs.length)])
                            .append(' ').append(value)
                            .append(" no ").append(cats[rnd.nextInt(cats.length)]);
                }
            }
            if (rnd.nextBoolean()) phrase.append(" obg");
            InformalFinance.Result r = InformalFinance.parse(
                    phrase.toString(), ResolveMode.NONE, now);
            boolean ok = r.actions.size() == n;
            if (ok) {
                for (int a = 0; a < n; a++) {
                    if (r.actions.get(a).cents != expected.get(a)) ok = false;
                }
            }
            check("informal " + phrase, ok);
        }
        return cases;
    }

    /**
     * Identidade semântica: duas ações, exclusividade ou negação
     * mirando um rótulo; o outro rótulo sobrevive mesmo quando os
     * dois caem na mesma categoria normalizada (mercado/padaria).
     */
    static int identityRandom(long now, int cases) {
        Random rnd = new Random(SEED_IDENTITY);
        String[][] labelPairs = {
            {"mercado", "padaria"}, {"padaria", "mercado"},
            {"mercado", "farmacia"}, {"almoco", "janta"},
            {"uber", "gasolina"}, {"cafe", "lanche"}
        };
        for (int i = 0; i < cases; i++) {
            String[] pair = labelPairs[rnd.nextInt(labelPairs.length)];
            int v1 = 10 + rnd.nextInt(200);
            int v2 = 10 + rnd.nextInt(200);
            if (v1 == v2) v2++;
            boolean exclusive = rnd.nextBoolean();
            boolean targetFirst = rnd.nextBoolean();
            String target = targetFirst ? pair[0] : pair[1];
            String other = targetFirst ? pair[1] : pair[0];
            long targetCents = (targetFirst ? v1 : v2) * 100L;
            long otherCents = (targetFirst ? v2 : v1) * 100L;
            String phrase = "paguei " + v1 + " no " + pair[0]
                    + " e " + v2 + " no " + pair[1]
                    + (exclusive
                            ? " mas so registra o " + target
                            : ", nao lanca o " + target);
            InformalFinance.Result r = InformalFinance.parse(
                    phrase, ResolveMode.NONE, now);
            long keptCents = exclusive ? targetCents : otherCents;
            String keptLabel = exclusive ? target : other;
            boolean ok = r.actions.size() == 1
                    && r.actions.get(0).cents == keptCents
                    && strip(r.actions.get(0).description)
                            .equalsIgnoreCase(keptLabel);
            check("identidade " + phrase, ok);
        }
        return cases;
    }

    /**
     * Entidades numéricas: quantidade, horário e parcela nunca
     * viram dinheiro; o valor financeiro é o esperado.
     */
    static int numericRandom(long now, int cases) {
        Random rnd = new Random(SEED_NUMERIC);
        String[] items = {"cafes", "camisetas", "livros", "ingressos"};
        for (int i = 0; i < cases; i++) {
            int qty = 2 + rnd.nextInt(8);
            int value = 5 + rnd.nextInt(500);
            int kind = rnd.nextInt(3);
            String phrase;
            long expectedCents;
            if (kind == 0) {
                phrase = "comprei " + qty + " " + items[rnd.nextInt(items.length)]
                        + " por " + value + " reais";
                expectedCents = value * 100L;
            } else if (kind == 1) {
                phrase = "gastei " + value + " no mercado as "
                        + (8 + rnd.nextInt(12)) + ":30";
                expectedCents = value * 100L;
            } else {
                phrase = "gastei " + value + " com " + qty + " pessoas";
                expectedCents = value * 100L;
            }
            InformalFinance.Result r = InformalFinance.parse(
                    phrase, ResolveMode.NONE, now);
            boolean ok = r.actions.size() == 1
                    && r.actions.get(0).cents == expectedCents;
            check("numerico " + phrase, ok);
        }
        return cases;
    }
}
