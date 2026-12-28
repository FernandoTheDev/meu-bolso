import br.com.fernandothedev.exemplo.AssistantBrain;
import br.com.fernandothedev.exemplo.ComparativeBrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Regressão 1.0.1 (prints do Fernando): "quem gastou menos?" repetia o
 * template de "quem gastou mais?" e a confirmação com nome também.
 * Testa direção, continuação, confirmação certa/errada, famílias
 * comparativas e que respostas consecutivas diferem.
 *
 * Uso: javac -d /tmp/bolso-test src/br/com/fernandothedev/exemplo/AssistantBrain.java \
 *        src/br/com/fernandothedev/exemplo/ComparativeBrain.java \
 *        training/ComparativeHarness.java && java -cp /tmp/bolso-test ComparativeHarness
 */
public class ComparativeHarness {
    static int pass = 0, fail = 0;

    static void check(String label, boolean ok, String detail) {
        if (ok) pass++;
        else {
            fail++;
            System.out.println("FALHA " + label + ": " + detail);
        }
    }

    static int dir(String q, int prev) {
        return ComparativeBrain.direction(AssistantBrain.normalize(q), prev);
    }

    public static void main(String[] args) {
        List<String> names = Arrays.asList("Fernando", "Rayssa");
        long[] spent = {116698, 0};
        long[] brought = {65424843, 0};

        // fluxo exato dos prints
        check("direcao-mais", dir("Quem foi o filho da puta que gastou mais?",
                ComparativeBrain.NONE) == ComparativeBrain.MORE, "mais");
        String a1 = ComparativeBrain.personAnswer(names, spent, brought, false,
                ComparativeBrain.MORE);
        check("mais-responde", a1.contains("Fernando") && a1.contains("1.166,98"), a1);

        check("direcao-menos", dir("E quem gastou menos?", ComparativeBrain.MORE)
                == ComparativeBrain.LESS, "menos");
        String a2 = ComparativeBrain.personAnswer(names, spent, brought, false,
                ComparativeBrain.LESS);
        check("menos-responde-rayssa", a2.contains("menos foi Rayssa")
                && a2.contains("R$ 0,00"), a2);
        check("menos-diferente-de-mais", !a2.equals(a1), a1 + " || " + a2);
        check("menos-sem-template-mais", !a2.contains("Quem mais gastou foi"), a2);

        String a3 = ComparativeBrain.confirmPerson(names, spent, brought, false,
                ComparativeBrain.LESS,
                AssistantBrain.normalize("Então a Rayssa gastou menos?"));
        check("confirma-certa", a3 != null && a3.startsWith("Isso, foi Rayssa")
                && a3.contains("R$ 0,00") && a3.contains("1.166,98"), String.valueOf(a3));
        check("confirma-diferente", !a3.equals(a2) && !a3.equals(a1), a3);

        String a4 = ComparativeBrain.confirmPerson(names, spent, brought, false,
                ComparativeBrain.LESS,
                AssistantBrain.normalize("Então o Fernando gastou menos?"));
        check("confirma-errada-corrige", a4 != null && a4.contains("Não foi Fernando")
                && a4.contains("Rayssa"), String.valueOf(a4));

        // continuações e inversão
        check("contrario-inverte", dir("e o contrário?", ComparativeBrain.MORE)
                == ComparativeBrain.LESS, "contrario");
        check("contrario-inverte2", dir("e o contrário?", ComparativeBrain.LESS)
                == ComparativeBrain.MORE, "contrario2");

        // entradas: quem trouxe mais/menos
        String inMore = ComparativeBrain.personAnswer(names, spent, brought, true,
                ComparativeBrain.MORE);
        String inLess = ComparativeBrain.personAnswer(names, spent, brought, true,
                ComparativeBrain.LESS);
        check("trouxe-mais", inMore.contains("trouxe mais foi Fernando")
                && inMore.contains("654.248,43"), inMore);
        check("trouxe-menos", inLess.contains("trouxe menos foi Rayssa"), inLess);
        check("trouxe-diferentes", !inMore.equals(inLess), inMore + " || " + inLess);

        // empate honesto
        String tie = ComparativeBrain.personAnswer(names,
                new long[]{5000, 5000}, new long[]{0, 0}, false, ComparativeBrain.LESS);
        check("empate", tie.contains("Empate"), tie);

        // famílias: categoria, dia, mês, caixinha, conta
        List<ComparativeBrain.Item> cats = new ArrayList<ComparativeBrain.Item>();
        cats.add(new ComparativeBrain.Item("Mercado", 93008));
        cats.add(new ComparativeBrain.Item("Contas", 12990));
        cats.add(new ComparativeBrain.Item("Transporte", 4200));
        String catLess = ComparativeBrain.rankingAnswer("Categoria", cats,
                ComparativeBrain.LESS, false,
                "A categoria que mais pesa neste mês",
                "A categoria que menos pesa neste mês");
        String catMore = ComparativeBrain.rankingAnswer("Categoria", cats,
                ComparativeBrain.MORE, false,
                "A categoria que mais pesa neste mês",
                "A categoria que menos pesa neste mês");
        check("categoria-menos", catLess.contains("menos pesa") && catLess.contains("Transporte"), catLess);
        check("categoria-mais", catMore.contains("mais pesa") && catMore.contains("Mercado"), catMore);
        check("categoria-diferentes", !catLess.equals(catMore), catLess);

        List<ComparativeBrain.Item> days = Arrays.asList(
                new ComparativeBrain.Item("domingo", 97208),
                new ComparativeBrain.Item("terça-feira", 1000));
        String dayLess = ComparativeBrain.rankingAnswer("Dia", days,
                ComparativeBrain.LESS, false, "seu dia mais caro", "seu dia mais econômico");
        check("dia-menos", dayLess.contains("econômico") && dayLess.contains("terça"), dayLess);

        List<ComparativeBrain.Item> months = Arrays.asList(
                new ComparativeBrain.Item("dezembro de 2026", 116698),
                new ComparativeBrain.Item("novembro de 2026", 50000));
        String monthLess = ComparativeBrain.rankingAnswer("Mês", months,
                ComparativeBrain.LESS, false, "seu mês mais caro", "seu mês menos caro");
        check("mes-menos", monthLess.contains("menos caro") && monthLess.contains("novembro"), monthLess);

        List<ComparativeBrain.Item> boxes = Arrays.asList(
                new ComparativeBrain.Item("viagem", 84),
                new ComparativeBrain.Item("reserva", 10));
        String boxFar = ComparativeBrain.rankingAnswer("Caixinha", boxes,
                ComparativeBrain.LESS, true,
                "A caixinha mais perto da meta", "A caixinha mais longe da meta");
        check("caixinha-longe", boxFar.contains("longe") && boxFar.contains("reserva")
                && boxFar.contains("10%"), boxFar);
        check("direcao-longe", dir("qual caixinha tá mais longe da meta?",
                ComparativeBrain.NONE) == ComparativeBrain.LESS, "longe");
        check("direcao-perto", dir("qual caixinha tá mais perto da meta?",
                ComparativeBrain.NONE) == ComparativeBrain.MORE, "perto");

        List<ComparativeBrain.Item> accounts = Arrays.asList(
                new ComparativeBrain.Item("Principal", 65250144),
                new ComparativeBrain.Item("Poupança", 10000));
        String accLess = ComparativeBrain.rankingAnswer("Conta", accounts,
                ComparativeBrain.LESS, false,
                "A conta com maior saldo", "A conta com menor saldo");
        check("conta-menor", accLess.contains("menor saldo") && accLess.contains("Poupança"), accLess);

        // sequência dos prints: nenhuma resposta igual à anterior
        String[] seq = {a1, a2, a3};
        for (int i = 1; i < seq.length; i++) {
            check("consecutivas-diferem-" + i, !seq[i].equals(seq[i - 1]), seq[i]);
        }

        System.out.println("ComparativeHarness: " + pass + "/" + (pass + fail) + " ok");
        if (fail > 0) System.exit(1);
    }
}
