import br.com.fernandothedev.exemplo.AssistantBrain;

/**
 * Regressão v15 (bug do print): assistente oferece plano, usuário confirma
 * ("Sim") e a oferta precisa ser detectada + confirmação reconhecida para
 * executar — nunca cair na resposta genérica de "confirmacao".
 *
 * Uso: javac -d /tmp/bolso-test src/br/com/fernandothedev/exemplo/AssistantBrain.java \
 *        training/OfferHarness.java && java -cp /tmp/bolso-test OfferHarness
 */
public class OfferHarness {
    static int pass = 0, fail = 0;

    static void offer(String answer, String expected) {
        String got = AssistantBrain.detectOffer(answer);
        boolean ok = expected == null ? got == null : expected.equals(got);
        if (ok) pass++; else {
            fail++;
            System.out.println("FALHA oferta: esperado=" + expected + " obtido=" + got
                    + " | " + answer);
        }
    }

    static void confirm(String userMsg, boolean expected) {
        boolean got = AssistantBrain.isConfirmation(AssistantBrain.normalize(userMsg));
        if (got == expected) pass++; else {
            fail++;
            System.out.println("FALHA confirmacao: esperado=" + expected + " obtido=" + got
                    + " | " + userMsg);
        }
    }

    public static void main(String[] args) {
        // fluxo exato do print
        offer("Respira, Fernando. Neste mês saíram R$ 742,63 e entraram R$ 2.750,00. "
                + "Onde mais pesa é Mercado (R$ 742,63). Ainda faltam R$ 900,00 de fixos. "
                + "Quer que eu monte um plano rápido de onde dá pra segurar até o fim do mês?",
                "plano_segurar");
        confirm("Sim", true);
        confirm("pode", true);
        confirm("manda aí", true);
        confirm("bora", true);
        confirm("quero sim", true);
        confirm("não", false);
        confirm("não, deixa pra lá", false);
        confirm("quanto gastei esse mês?", false);
        confirm("sim, mas quanto gastei no mercado esse mês inteiro?", false);

        // demais ofertas que o assistente faz
        offer("Só pra você saber: ainda faltam R$ 900,00 de custos fixos neste mês. "
                + "Quer que eu detalhe ou prefere ver o resumo?", "detalhe_fixos");
        offer("Saldo negativo por aqui, mês puxado. Quer que eu veja onde o dinheiro foi?",
                "onde_foi");
        offer("Saldo de R$ 100,00 por aqui. Quer ver como tá o mês ou lançar alguma coisa?",
                "resumo_mes");
        offer("Em uma semana eu já consigo te mostrar onde o dinheiro tá indo. "
                + "Quer que eu resuma o que já tem lançado?", "resumo_mes");
        offer("Pra chegar lá são uns R$ 500,00 por mês a partir de agora. "
                + "Quer que eu monte esse ritmo com você?", "ritmo_plano");
        offer("Se segurar uns 20% aí, sobram R$ 100,00 no mês. Quer que eu detalhe?",
                "detalhe_categoria");
        offer("Ainda não criamos a caixinha. Quer retomar de onde paramos?", "retomar_plano");
        offer("Quer que eu marque quando pagar? É só falar “paguei a luz”.", "lembrete_pagar");

        // ofertas com sheet/diálogo próprio não viram pendingOffer
        offer("Quer que eu crie a caixinha viagem com alvo de R$ 5.000,00?", null);
        offer("Quer que eu apague da memória o plano viagem? Confirma aqui embaixo.", null);
        // v16: "Sim" após a mensagem de capacidades vira sugestão concreta
        offer("Experimenta perguntar \u201cqual dia eu mais gasto?\u201d ou \u201conde dá pra economizar?\u201d.", "sugestoes");
        offer("Saldo de R$ 100,00 por aqui.", null);
        offer(null, null);

        System.out.println("OfferHarness: " + pass + "/" + (pass + fail) + " ok");
        if (fail > 0) System.exit(1);
    }
}
