package br.com.fernandothedev.exemplo;

import java.util.Random;

/**
 * Testes da máquina de estados do Bibo (1.4.0), lógica pura na JVM:
 * ocioso vivo nunca congela, interrupção não salta, reação volta ao
 * ocioso, toque repetido varia e sonolento chega após inatividade.
 */
public class BiboAnimatorTest {
    static int checks = 0, failures = 0;

    static void check(boolean ok, String name) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FALHOU: " + name);
        }
    }

    /** Avança em quadros de 16ms, devolvendo o maior salto de pose. */
    static float run(BiboAnimator a, long from, long to) {
        BiboAnimator.Pose prev = new BiboAnimator.Pose();
        prev.copyFrom(a.pose());
        float maxDelta = 0f;
        for (long t = from; t <= to; t += 16) {
            BiboAnimator.Pose p = a.update(t);
            maxDelta = Math.max(maxDelta, p.maxDelta(prev));
            prev.copyFrom(p);
        }
        return maxDelta;
    }

    public static void main(String[] args) {
        // Ocioso vivo: balança, respira e nunca fica idêntico por
        // muito tempo (nada de desenho congelado).
        BiboAnimator idle = new BiboAnimator(0, new Random(7));
        float minSway = 99f, maxSway = -99f;
        boolean blinked = false;
        for (long t = 0; t <= 12000; t += 16) {
            BiboAnimator.Pose p = idle.update(t);
            minSway = Math.min(minSway, p.sway);
            maxSway = Math.max(maxSway, p.sway);
            if (p.eyeOpen < 0.5f) blinked = true;
        }
        check(maxSway - minSway > 0.4f,
                "ocioso balança de um lado para o outro");
        check(blinked, "ocioso pisca");

        // Interrupção sem salto: toca no meio da comemoração, toca de
        // novo no meio do toque, e nenhum quadro salta.
        BiboAnimator a = new BiboAnimator(0, new Random(3));
        run(a, 0, 500);
        a.react(BiboAnimator.CELEBRATE, 2000, 500);
        float d1 = run(a, 516, 900);
        a.tap(900);
        float d2 = run(a, 916, 1200);
        a.tap(1200);
        float d3 = run(a, 1216, 1600);
        a.react(BiboAnimator.WORRIED, 1500, 1600);
        float d4 = run(a, 1616, 2200);
        check(d1 < 0.25f && d2 < 0.25f && d3 < 0.25f && d4 < 0.25f,
                "interromper animação não salta (max "
                        + Math.max(Math.max(d1, d2), Math.max(d3, d4)) + ")");

        // Fim da reação volta ao ocioso vivo, sem congelar nem ficar
        // preso na expressão.
        run(a, 2216, 4200);
        check(a.activeState() == BiboAnimator.IDLE,
                "reação termina e volta ao ocioso");
        BiboAnimator.Pose before = new BiboAnimator.Pose();
        before.copyFrom(a.pose());
        run(a, 4216, 5200);
        check(a.pose().maxDelta(before) > 0.05f,
                "depois da reação ele continua vivo, não estático");
        check(a.pose().mouthWorried < 0.2f && a.pose().sweat < 0.2f,
                "expressão de preocupação sai por completo");

        // Toque repetido varia e nunca repete a mesma reação seguida.
        BiboAnimator taps = new BiboAnimator(0, new Random(5));
        int prev = -1;
        boolean varied = true;
        java.util.HashSet<Integer> seen = new java.util.HashSet<Integer>();
        long t = 0;
        for (int i = 0; i < 10; i++) {
            int state = taps.tap(t);
            if (state == prev) varied = false;
            seen.add(state);
            prev = state;
            run(taps, t, t + 300);
            t += 300;
        }
        check(varied, "toque repetido nunca repete a reação anterior");
        check(seen.size() >= 4,
                "toque repetido tem pelo menos 4 reações (" + seen.size() + ")");

        // Girinho completa a volta e retorna sem girar para trás.
        BiboAnimator spin = new BiboAnimator(0, new Random(9));
        run(spin, 0, 100);
        spin.tap(100); // pulo
        run(spin, 116, 200);
        spin.tap(200); // aceno
        run(spin, 216, 300);
        int third = spin.tap(300);
        check(third == BiboAnimator.TAP_SPIN, "terceiro toque é o girinho");
        float maxSpin = 0f;
        for (long tt = 316; tt <= 1800; tt += 16) {
            maxSpin = Math.max(maxSpin, spin.update(tt).spinDeg);
        }
        check(maxSpin > 300f, "girinho gira de verdade (" + maxSpin + ")");
        check(spin.pose().spinDeg == 0f, "girinho termina de frente");

        // Sonolento após inatividade, e acorda ao interagir.
        BiboAnimator sleepy = new BiboAnimator(0, new Random(11));
        run(sleepy, 0, 1000);
        check(sleepy.pose().closedEyes < 0.3f, "acordado no começo");
        run(sleepy, 1016, 60000);
        check(sleepy.pose().closedEyes > 0.7f && sleepy.pose().zzz > 0.7f,
                "sonolento depois de inatividade");
        sleepy.tap(60000);
        run(sleepy, 60016, 61500);
        check(sleepy.pose().closedEyes < 0.3f, "toque acorda o Bibo");

        // Ouvindo: atenção sem virar reação dura.
        BiboAnimator listening = new BiboAnimator(0, new Random(13));
        listening.setListening(true, 0);
        run(listening, 0, 1500);
        check(listening.pose().lookY > 0.1f,
                "ouvindo, ele olha para quem digita");
        listening.setListening(false, 1500);
        float dListen = run(listening, 1516, 2500);
        check(dListen < 0.25f, "sair do ouvindo também é suave");

        // Moedinha com molinha: reage ao pulo e assenta depois.
        BiboAnimator coin = new BiboAnimator(0, new Random(17));
        run(coin, 0, 500);
        coin.tap(500);
        float maxCoin = 0f;
        for (long tt = 516; tt <= 1600; tt += 16) {
            maxCoin = Math.max(maxCoin, coin.update(tt).coinLift);
        }
        check(maxCoin > 0.15f, "moedinha balança no pulo (" + maxCoin + ")");
        run(coin, 1616, 4000);
        check(Math.abs(coin.pose().coinLift) < 0.25f,
                "moedinha assenta depois");

        // Movimento reduzido: amplitudes bem menores.
        BiboAnimator calm = new BiboAnimator(0, new Random(7));
        calm.setReducedMotion(true);
        float calmRange = 0f, lo = 99f, hi = -99f;
        for (long tt = 0; tt <= 6000; tt += 16) {
            BiboAnimator.Pose p = calm.update(tt);
            lo = Math.min(lo, p.sway);
            hi = Math.max(hi, p.sway);
        }
        calmRange = hi - lo;
        check(calmRange < (maxSway - minSway) * 0.6f,
                "movimento reduzido balança bem menos");

        // Entrada: olho cifrão e chuva de moedas sobem suaves.
        BiboAnimator money = new BiboAnimator(0, new Random(5));
        money.react(BiboAnimator.MONEY, 2600, 0);
        run(money, 0, 700);
        check(money.pose().moneyEyes > 0.5f, "entrada olho cifrao");
        check(money.pose().moneyRain > 0.5f, "entrada chuva de moedas");
        run(money, 716, 4200);
        check(money.pose().moneyEyes < 0.05f
                && money.pose().moneyRain < 0.05f,
                "moedas somem suave no ocioso");

        // Gasto: choro com lágrimas, depois volta ao ocioso vivo.
        BiboAnimator cry = new BiboAnimator(0, new Random(6));
        cry.react(BiboAnimator.CRY, 2200, 0);
        run(cry, 0, 700);
        check(cry.pose().tears > 0.5f, "gasto chora");
        run(cry, 716, 3800);
        check(cry.pose().tears < 0.05f, "choro passa e volta ocioso");

        // Scroll rápido: tonto nas duas direções, sem salto ao
        // interromper uma reação pela outra.
        BiboAnimator dizzy = new BiboAnimator(0, new Random(8));
        dizzy.react(BiboAnimator.DIZZY_DOWN, 1500, 0);
        run(dizzy, 0, 400);
        check(dizzy.pose().dizzy > 0.4f, "scroll baixo tonto");
        dizzy.react(BiboAnimator.DIZZY_UP, 1500, 400);
        float dizzyDelta = run(dizzy, 416, 900);
        check(dizzyDelta < 0.35f, "troca de tontura sem salto");
        run(dizzy, 916, 3600);
        check(dizzy.pose().dizzy < 0.05f, "tontura passa");

        System.out.println("BiboAnimator: " + checks + " verificações, "
                + failures + " falhas");
        if (failures > 0) System.exit(1);
    }
}
