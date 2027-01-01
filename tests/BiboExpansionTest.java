package br.com.fernandothedev.exemplo;

import java.io.FileInputStream;
import java.util.Calendar;
import java.util.TimeZone;

/**
 * Expansão do Bibo (1.5.0): modelo de intenções novo, poderes de
 * análise e calculadoras. Dezembro de referência precisa continuar
 * batendo: recebido R$ 2.981,75, gasto R$ 2.346,15, sobra R$ 635,60.
 */
public class BiboExpansionTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FALHOU " + name + " :: " + detail); }
    }

    static long ts(int day) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("America/Sao_Paulo"));
        c.set(2026, Calendar.DECEMBER, day, 12, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static void main(String[] args) throws Exception {
        String asset = args.length > 0 ? args[0]
                : "assets/model/bibo_intents.bin";
        BiboIntentEngine engine = new BiboIntentEngine(new FileInputStream(asset));
        check("modelo carrega", engine.loaded, "loaded=false");
        check("205 intencoes novas", engine.intentCount() == 205,
                "count=" + engine.intentCount());
        check("exemplos de treino > 100 milhoes",
                engine.trainingExamples > 100_000_000L,
                "examples=" + engine.trainingExamples);

        String[][] cases = {
            {"qual minha media de gasto por dia", "media_diaria_gasto"},
            {"quais assinaturas eu tenho escondidas", "assinaturas_detectadas"},
            {"o que e juros compostos", "conceito_juros_compostos"},
            {"juros sobre juros de 1000 a 1 por cento", "calc_juros_compostos"},
            {"vale a pena consorcio", "conceito_consorcio"},
            {"me conta uma piada", "social_piada_nova"},
            {"como exporto csv", "ajuda_exportar_csv"},
            {"qual meu maior gasto formiga", "gasto_formiga"},
            {"quanto sobra do meu orcamento", "orcamento_restante"},
            {"to triste hoje", "social_estou_triste"},
            {"quanto e 15% de 800", "calc_porcentagem"},
            {"qual categoria mais subiu", "categoria_que_subiu"},
        };
        for (String[] c : cases) {
            BiboIntentEngine.Intent hit = engine.classify(c[0]);
            check("classifica: " + c[0],
                    hit != null && hit.name.equals(c[1]),
                    hit == null ? "null" : hit.name + " score=" + hit.score
                            + " margin=" + hit.margin);
        }

        // Fixture de dezembro: totais exatos do banco.
        BiboPowers.Context ctx = new BiboPowers.Context();
        ctx.now = ts(31);
        ctx.entries.add(new BiboPowers.Entry(true, 298175, ts(5),
                "Entradas de terceiros", "Renda", "Fernando", TxKind.NORMAL, true));
        ctx.entries.add(new BiboPowers.Entry(false, 169164, ts(6),
                "Outros gastos", "Outros", "Fernando", TxKind.NORMAL, true));
        ctx.entries.add(new BiboPowers.Entry(false, 25765, ts(7),
                "Mercado", "Mercado", "Fernando", TxKind.NORMAL, true));
        ctx.entries.add(new BiboPowers.Entry(false, 20790, ts(8),
                "Fatura externa", "Dívidas e financiamentos", "Fernando",
                TxKind.NORMAL, true));
        ctx.entries.add(new BiboPowers.Entry(false, 18896, ts(9),
                "Resto do mes", "Contas", "Fernando", TxKind.NORMAL, true));
        // fora do fluxo nao pode entrar em nenhum total
        ctx.entries.add(new BiboPowers.Entry(false, 999999, ts(10),
                "Cofrinho", "Outros", "Fernando", TxKind.NORMAL, false));

        String health = BiboPowers.answer(PowerKey.SAUDE_RESUMO, ctx, "como ta minha saude");
        check("dezembro bate exato", health != null
                && health.contains("R$ 2.981,75")
                && health.contains("R$ 2.346,15")
                && health.contains("R$ 635,60"), String.valueOf(health));
        String others = BiboPowers.answer(PowerKey.OUTROS_PCT, ctx, "quanto em outros");
        check("outros 72%", others != null && others.contains("72,1%"),
                String.valueOf(others));
        String avg = BiboPowers.answer(PowerKey.MEDIA_DIARIA, ctx, "media por dia");
        check("media diaria", avg != null && avg.contains("R$ 75,68"),
                String.valueOf(avg));
        String conc = BiboPowers.answer(PowerKey.CONCENTRACAO, ctx, "concentracao");
        check("concentracao outros", conc != null && conc.contains("Outros"),
                String.valueOf(conc));
        String empty = BiboPowers.answer(PowerKey.MEDIA_DIARIA,
                new BiboPowers.Context(), "media");
        check("sem dados nao inventa", empty != null && empty.contains("R$ 0,00"),
                String.valueOf(empty));

        String pct = BiboCalc.answer(CalcKey.PORCENTAGEM, "quanto e 15% de 800");
        check("calc porcentagem", pct != null && pct.contains("R$ 120,00"),
                String.valueOf(pct));
        String comp = BiboCalc.answer(CalcKey.JUROS_COMPOSTOS,
                "1000 a 1% ao mes por 12 meses");
        check("calc juros compostos", comp != null && comp.contains("R$ 1.126,83"),
                String.valueOf(comp));
        String missing = BiboCalc.answer(CalcKey.PORCENTAGEM, "calcula porcentagem");
        check("calc sem numero pede numero",
                missing != null && missing.contains("Me passa"),
                String.valueOf(missing));
        String split = BiboCalc.answer(CalcKey.DIVIDIR, "divide 240 entre 4");
        check("calc dividir", split != null && split.contains("R$ 60,00"),
                String.valueOf(split));

        // auditoria 1.8.2: formato brasileiro e papel pelo contexto
        String[][] calcCases = {
            {"DESCONTO", "1.691,64 com 10% de desconto", "R$ 1.522,48"},
            {"DESCONTO", "50 com 60% de desconto", "R$ 20,00"},
            {"ACRESCIMO", "50 com 200% de acrescimo", "R$ 150,00"},
            {"PARCELA", "1.200 em 10 vezes", "R$ 120,00"},
            {"PARCELA", "2 mil em 10 vezes", "R$ 200,00"},
            {"PORCENTAGEM", "15% de 2 mil", "R$ 300,00"},
            {"DIVIDIR", "divide 4 reais entre 10 pessoas", "R$ 0,40"},
            {"MARGEM", "custo 120, vendo por 100", "-20"},
            {"REGRA72", "regra dos 72 a 1% ao mes", "72"},
            {"JUROS_COMPOSTOS", "1% ao mes sobre 1000 por 12 meses", "R$ 1.126,83"},
            {"JUROS_COMPOSTOS", "1000 a 12% ao ano durante 24 meses", "R$ 1.254,40"},
        };
        for (String[] cc : calcCases) {
            String ans = BiboCalc.answer(CalcKey.valueOf(cc[0]), cc[1]);
            check("calc auditoria " + cc[1],
                    ans != null && ans.contains(cc[2]), String.valueOf(ans));
        }
        String overflow = BiboCalc.answer(CalcKey.JUROS_COMPOSTOS,
                "1000 a 100% ao mes por 10000 meses");
        check("calc overflow nao inventa",
                overflow != null && !overflow.contains("92.233"),
                String.valueOf(overflow));

        System.out.println("BiboExpansionTest: " + pass + "/" + (pass + fail) + " ok");
        if (fail > 0) System.exit(1);
    }
}
