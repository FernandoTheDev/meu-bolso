package br.com.fernandothedev.exemplo;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Múltiplas intenções por mensagem (1.6.0). Antes, a mensagem inteira
 * era classificada uma vez só e as outras intenções eram ignoradas.
 * Aqui: segmentação, continuação, não-quebra de intenção única e
 * validação amostrada de combinações sintéticas de intenções reais.
 */
public class MultiIntentTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FALHOU " + name + " :: " + detail); }
    }

    static void parts(String msg, int expected) {
        MultiIntent.Segmentation seg = MultiIntent.segment(msg);
        check("segmenta " + expected + ": " + msg,
                seg.parts.size() == expected, seg.parts.toString());
    }

    public static void main(String[] args) throws Exception {
        // 2, 3 e 4 intenções
        parts("quanto gastei esse mês e qual minha maior categoria?", 2);
        parts("me fala meu saldo, quanto falta pra meta e me lembra de pagar o aluguel", 3);
        parts("adiciona 50 de mercado e quanto sobrou?", 2);
        parts("quanto entrou esse mês, quanto saiu, quanto sobrou e qual minha média por dia?", 4);
        parts("qual minha média por dia e quais assinaturas eu tenho escondidas?", 2);
        parts("quanto é 15% de 800 e o que é juros compostos?", 2);
        parts("oi bibo, quanto gastei hoje e quem gastou mais?", 3);
        parts("me conta uma piada e qual meu maior gasto formiga?", 2);
        parts("quanto gastei hoje? e ontem? qual meu saldo?", 3);
        parts("gastei 50 no mercado também quanto sobrou", 2);
        parts("adiciona 50 de mercado depois guarda 100 na caixinha", 2);

        // sem vírgula e multi: o conteúdo corta, não a pontuação
        parts("quanto gastei esse mês qual minha maior categoria e quanto sobrou", 3);
        parts("adiciona 50 de mercado guarda 100 na caixinha quanto ficou meu saldo", 3);
        parts("quanto entrou quanto saiu quanto sobrou", 3);
        parts("me fala meu saldo quanto falta pra meta", 2);
        // com vírgula e única: pausa, lista e aposto não cortam
        parts("quanto gastei com mercado, padaria e farmácia esse mês?", 1);
        parts("me fala, por favor, quanto sobrou esse mês", 1);
        parts("me fala quanto sobrou esse mês", 1);
        parts("oi bibo, quanto gastei hoje?", 2);

        // intenção única não quebra nem vira lista falsa
        parts("quanto gastei com mercado e padaria esse mês?", 1);
        parts("qual minha maior categoria?", 1);
        parts("gastei 1.691,64 no mercado", 1);
        parts("me fala de entrada e saída", 1);

        // continuação curta expande com o molde anterior
        MultiIntent.Segmentation cont =
                MultiIntent.segment("quanto gastei hoje e ontem?");
        check("continuacao ontem segmenta", cont.parts.size() == 2,
                cont.parts.toString());
        String expanded = MultiIntent.expandContinuation(
                cont.parts.get(0), cont.parts.get(1));
        check("continuacao ontem expande",
                MultiIntent.norm(expanded).contains("ontem")
                        && MultiIntent.norm(expanded).contains("gastei"),
                expanded);
        String accented = MultiIntent.expandContinuation(
                "quanto gastei esse mês", "ontem");
        check("continuacao acentuada troca periodo",
                MultiIntent.norm(accented).contains("ontem")
                        && !MultiIntent.norm(accented).contains("esse mes"),
                accented);
        check("continuacao pessoa detecta",
                MultiIntent.isContinuation("a Rayssa"), "a Rayssa");
        String person = MultiIntent.expandContinuation(
                "quem gastou mais", "a Rayssa");
        check("continuacao pessoa expande", person.contains("Rayssa"), person);

        // limite de partes com aviso
        MultiIntent.Segmentation many = MultiIntent.segment(
                "quanto gastei, qual meu saldo, quanto sobrou, "
                + "qual minha média por dia, me conta uma piada, "
                + "quanto entrou e quem gastou mais?");
        check("limite de partes", many.parts.size() <= MultiIntent.MAX_PARTS
                && many.truncated, many.parts.toString());

        // composição organizada sem perder parte
        List<String> answers = new ArrayList<String>();
        answers.add("Você gastou R$ 2.346,15.");
        answers.add("Maior categoria: Outros.");
        String composed = MultiIntent.compose(answers, false);
        check("compose conversa sem perder parte",
                composed.contains("- Você gastou")
                        && composed.contains("- Maior categoria")
                        && !composed.contains("1. Você"), composed);

        // Cada parte dos exemplos classifica em algum cérebro com
        // confiança, que é o critério de validação no aparelho.
        String base = args.length > 0 ? args[0] : "assets/model/";
        AssistantBrain brain = new AssistantBrain(
                new FileInputStream(base + "bolso_model.bin"));
        BiboIntentEngine engine = new BiboIntentEngine(
                new FileInputStream(base + "bibo_intents.bin"));
        String[] examples = {
            "quanto gastei esse mês e qual minha maior categoria?",
            "qual minha média por dia e quais assinaturas eu tenho escondidas?",
            "quanto é 15% de 800 e o que é juros compostos?",
            "me conta uma piada e qual meu maior gasto formiga?"
        };
        int partOk = 0, partTotal = 0;
        for (String ex : examples) {
            for (String part : MultiIntent.segment(ex).parts) {
                partTotal++;
                boolean ok = MultiIntent.looksIntentful(part);
                if (!ok) {
                    AssistantBrain.Result r = brain.classify(part);
                    ok = r != null && r.confidence >= 0.40;
                }
                if (!ok) {
                    BiboIntentEngine.Intent hit = engine.classify(part);
                    ok = hit != null && hit.score >= 1.2 && hit.margin >= 0.35;
                }
                if (ok) partOk++;
                else System.out.println("parte fraca: " + part);
            }
        }
        check("partes dos exemplos validadas", partOk == partTotal,
                partOk + "/" + partTotal);

        // Valor com milhar/decimal nunca quebra na segmentação
        // (bug conferido: "Adiciona R$ 1.691,64 de mercado e guarda
        // 100 na caixinha." extraía R$ 691,64).
        String[][] moneyCases = {
            {"1.691,64", "169164"}, {"1691,64", "169164"},
            {"2.000,00", "200000"}, {"2.000", "200000"},
            {"1.000", "100000"}, {"10.000,50", "1000050"},
            {"1.234.567,89", "123456789"}
        };
        for (String[] mc : moneyCases) {
            long expected = Long.parseLong(mc[1]);
            String single = "Adiciona R$ " + mc[0] + " de mercado.";
            MultiIntent.Segmentation segSingle = MultiIntent.segment(single);
            AssistantBrain.Entities eSingle = brain.extract(
                    segSingle.parts.get(0), new ArrayList<String>(),
                    new ArrayList<String>(), new ArrayList<String>());
            check("milhar unico R$ " + mc[0],
                    segSingle.parts.size() == 1
                            && eSingle.moneyCents == expected,
                    segSingle.parts + " cents=" + eSingle.moneyCents);
            String multi = "Adiciona R$ " + mc[0]
                    + " de mercado e guarda 100 na caixinha.";
            MultiIntent.Segmentation segMulti = MultiIntent.segment(multi);
            AssistantBrain.Entities eMulti = brain.extract(
                    segMulti.parts.get(0), new ArrayList<String>(),
                    new ArrayList<String>(), new ArrayList<String>());
            check("milhar multi R$ " + mc[0],
                    segMulti.parts.size() == 2
                            && eMulti.moneyCents == expected,
                    segMulti.parts + " cents=" + eMulti.moneyCents);
            String noSymbol = "adiciona " + mc[0]
                    + " de mercado guarda 100 na caixinha";
            MultiIntent.Segmentation segNo = MultiIntent.segment(noSymbol);
            AssistantBrain.Entities eNo = brain.extract(
                    segNo.parts.get(0), new ArrayList<String>(),
                    new ArrayList<String>(), new ArrayList<String>());
            check("milhar sem R$ " + mc[0],
                    segNo.parts.size() == 2
                            && eNo.moneyCents == expected,
                    segNo.parts + " cents=" + eNo.moneyCents);
        }

        // Validação amostrada sintética: combina intenções reais em
        // mensagens de 2 e 3 partes e mede a segmentação exata.
        String[] phrases = {
            "quanto gastei esse mês", "qual minha maior categoria",
            "qual meu saldo", "quanto sobrou", "qual minha média por dia",
            "quais assinaturas eu tenho", "me conta uma piada",
            "quanto entrou esse mês", "quem gastou mais",
            "o que é juros compostos", "quanto é 15% de 800",
            "adiciona 50 de mercado", "guarda 100 na caixinha",
            "quanto falta pra meta", "qual meu gasto formiga",
            "como tá minha saúde financeira", "lista as categorias",
            "qual dia eu mais gasto", "posso gastar 200 reais",
            "me lembra de pagar o aluguel"
        };
        String[] joiners = {" e ", ", ", "? ", " também "};
        Random rnd = new Random(42);
        int total = 0, exact = 0;
        for (int i = 0; i < 20000; i++) {
            int n = 2 + rnd.nextInt(2);
            StringBuilder msg = new StringBuilder();
            for (int j = 0; j < n; j++) {
                if (j > 0) msg.append(joiners[rnd.nextInt(joiners.length)]);
                msg.append(phrases[rnd.nextInt(phrases.length)]);
            }
            msg.append("?");
            total++;
            if (MultiIntent.segment(msg.toString()).parts.size() == n) exact++;
        }
        double acc = 100.0 * exact / total;
        System.out.printf("sintetico multi-intencao: %d/%d = %.2f%%%n",
                exact, total, acc);
        check("segmentacao sintetica >= 95%", acc >= 95.0, acc + "%");

        System.out.println("MultiIntentTest: " + pass + "/" + (pass + fail) + " ok");
        if (fail > 0) System.exit(1);
    }
}
