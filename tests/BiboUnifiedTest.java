package br.com.fernandothedev.exemplo;

import java.io.FileInputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * Regressão 1.9.0: normalização que preserva significado, frame
 * semântico/modalidade, verificador de fatos, protótipos pessoais e
 * classificador unificado (asset passado como argumento, opcional).
 */
public class BiboUnifiedTest {
    static int checks = 0, failures = 0;

    static void check(boolean cond, String name) {
        checks++;
        if (!cond) {
            failures++;
            System.out.println("FALHA: " + name);
        }
    }

    public static void main(String[] args) throws Exception {
        // normalização leve preserva significado
        check(BiboNormalize.light("Me fala meu saldo!")
                .equals("me fala meu saldo"), "fala continua verbo");
        check(BiboNormalize.light("qto gastei hj?")
                .equals("quanto gastei hoje"), "abreviação expande");
        check(BiboNormalize.light("gastei 1.234,56 na padaria")
                .contains("padaria"), "padaria preservada");
        check(!BiboNormalize.light("reserva").equals(
                BiboNormalize.light("poupança")), "reserva != poupança");
        check(BiboNormalize.light("posso gastar 200 reais")
                .equals("posso gastar <num> reais"), "número mascarado");

        // normalização antiga: dual + fala contextual
        String dual = AssistantBrain.normalize("gastei na padaria");
        check(dual.contains("padaria") && dual.contains("mercado"),
                "dual padaria+mercado: " + dual);
        check(AssistantBrain.normalize("me fala meu saldo")
                .contains("fala"), "me fala não vira me oi");
        check(AssistantBrain.normalize("fala").equals("oi"),
                "fala sozinho é saudação");

        // frame/modalidade
        BiboFrame.Frame desire = BiboFrame.build(
                "estava pensando em gastar 200 reais", "posso_gastar", 0.9);
        check(!BiboFrame.mayProposeEntry(desire),
                "desejo não propõe lançamento");
        BiboFrame.Frame report = BiboFrame.build(
                "gastei 200 reais no mercado", "lancar_gasto", 0.9);
        check(BiboFrame.mayProposeEntry(report)
                && report.direction == BiboFrame.Direction.SAIDA,
                "relato propõe com direção");
        BiboFrame.Frame hypo = BiboFrame.build(
                "se eu gastar 50 quanto sobra?", "posso_gastar", 0.9);
        check(hypo.modality == BiboFrame.Modality.HIPOTESE
                && !BiboFrame.mayProposeEntry(hypo), "hipótese simula");
        BiboFrame.Frame low = BiboFrame.build(
                "apaga isso ai", "excluir", 0.2);
        check(low.needsClarification, "confiança baixa esclarece");

        // verificador de fatos
        Set<Long> cents = new HashSet<Long>();
        cents.add(123456L);
        Set<Long> counts = new HashSet<Long>();
        counts.add(30L);
        check(BiboFactCheck.generatedTextIsGrounded(
                "Tu gastou R$ 1.234,56 no mês.", cents, counts),
                "fato autorizado passa");
        check(!BiboFactCheck.generatedTextIsGrounded(
                "Tu gastou R$ 999,00 no mês.", cents, counts),
                "valor inventado é descartado");
        check(BiboFactCheck.generatedTextIsGrounded(
                "Segue firme, um dia de cada vez.", cents, counts),
                "frase sem fato passa");

        // protótipos pessoais: isolamento, conflito, reversão
        BiboPrototypes proto = new BiboPrototypes();
        float[] v1 = {1f, 0f, 0f};
        float[] v2 = {0.99f, 0.1f, 0f};
        proto.learn("saldo", v1, "clarificacao", 1000L);
        check(proto.boostFor("saldo", v2) > 0, "protótipo desempata");
        check(proto.boostFor("gastos_total", v2) == 0,
                "protótipo não vaza para outra intenção");
        proto.learn("gastos_total", v1, "correcao", 2000L);
        check(proto.boostFor("saldo", v2) == 0,
                "correção nova resolve conflito");
        String saved = proto.serialize();
        BiboPrototypes restored = new BiboPrototypes();
        restored.restore(saved);
        check(restored.size() == proto.size()
                && restored.boostFor("gastos_total", v2) > 0,
                "protótipo persiste e restaura");
        check(restored.remove("gastos_total", 2000L)
                && restored.boostFor("gastos_total", v2) == 0,
                "aprendizado é reversível");

        // classificador unificado (asset)
        if (args.length > 0) {
            BiboUnified unified = new BiboUnified(
                    new FileInputStream(args[0]));
            check(unified.loaded, "asset unificado carrega");
            if (unified.loaded) {
                check(unified.classCount >= 270, "espaço unificado");
                BiboUnified.Result saldo =
                        unified.classify("como tá meu saldo?");
                System.out.println("saldo -> " + saldo.intent + " "
                        + saldo.probability + " (2a " + saldo.secondIntent
                        + " " + saldo.secondProbability + ")");
                check(saldo.intent.equals("saldo"),
                        "saldo não vira duração");
                BiboUnified.Result posso =
                        unified.classify("posso gastar 200 reais por favor");
                System.out.println("posso -> " + posso.intent + " "
                        + posso.probability);
                check(posso.intent.equals("posso_gastar"),
                        "posso gastar não vira câmbio");
                BiboUnified.Result ood = unified.classify(
                        "como faz bolo de cenoura");
                System.out.println("ood -> " + ood.intent + " "
                        + ood.probability);
                check(ood.outOfDomain || ood.probability < 0.5,
                        "fora de domínio reconhecido ou incerto");
            }
        }

        System.out.println("BiboUnifiedTest: " + checks
                + " verificações, " + failures + " falhas");
        if (failures > 0) System.exit(1);
    }
}
