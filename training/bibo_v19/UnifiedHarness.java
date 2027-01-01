package br.com.fernandothedev.exemplo;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileReader;
import java.util.HashMap;
import java.util.Map;

/**
 * Avalia o classificador unificado e a rota arbitrada (1.9.0) sobre
 * TSV rotulado. Uso: UnifiedHarness <modelDir> <tsv>
 * A rota replica expansionAnswer: unificado decide, segundo cérebro
 * responde com concordância/evidência, senão cérebro antigo.
 */
public class UnifiedHarness {
    public static void main(String[] args) throws Exception {
        String modelDir = args[0];
        BiboUnified unified = new BiboUnified(
                new FileInputStream(modelDir + "/bibo_unified.bin"));
        AssistantBrain brain = new AssistantBrain(
                new FileInputStream(modelDir + "/bolso_model.bin"));
        BiboIntentEngine engine = new BiboIntentEngine(
                new FileInputStream(modelDir + "/bibo_intents.bin"));
        System.out.println("unified loaded=" + unified.loaded
                + " classes=" + unified.classCount
                + " buckets=" + unified.buckets + " dim=" + unified.dim
                + " params=" + unified.parameterCount());

        java.util.List<String[]> rows = new java.util.ArrayList<String[]>();
        BufferedReader br = new BufferedReader(new java.io.InputStreamReader(
                        new FileInputStream(args[1]), "UTF-8"));
        String line;
        while ((line = br.readLine()) != null) {
            int tab = line.indexOf('\t');
            if (tab > 0) rows.add(new String[]{line.substring(0, tab),
                    line.substring(tab + 1)});
        }
        br.close();

        Map<String, int[]> perU = new HashMap<String, int[]>();
        Map<String, int[]> perR = new HashMap<String, int[]>();
        Map<String, Integer> confusion = new HashMap<String, Integer>();
        int correctU = 0, correctR = 0, abstain = 0;
        double eceSum = 0;
        int[] binN = new int[10];
        int[] binCorrect = new int[10];
        double[] binConf = new double[10];
        long[] lat = new long[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            String gold = rows.get(i)[0];
            String text = rows.get(i)[1];
            long t0 = System.nanoTime();
            BiboUnified.Result u = unified.classify(text);
            lat[i] = System.nanoTime() - t0;
            String predU = u.intent;
            if (predU.equals(gold)) correctU++;
            BaselineHarness.bump(perU, gold, predU);
            int bin = Math.min(9, (int) (u.probability * 10));
            binN[bin]++;
            binConf[bin] += u.probability;
            if (predU.equals(gold)) binCorrect[bin]++;
            if (u.probability < 0.30) abstain++;

            String predR = route(brain, engine, u, text);
            if (predR.equals(gold)) correctR++;
            BaselineHarness.bump(perR, gold, predR);
            if (!predR.equals(gold)) {
                String key = gold + " -> " + predR;
                Integer c = confusion.get(key);
                confusion.put(key, c == null ? 1 : c + 1);
            }
        }
        for (int b = 0; b < 10; b++) {
            if (binN[b] == 0) continue;
            double acc = (double) binCorrect[b] / binN[b];
            double conf = binConf[b] / binN[b];
            eceSum += Math.abs(acc - conf) * binN[b] / rows.size();
        }
        BaselineHarness.report("unified", rows.size(), correctU, perU,
                new HashMap<String, Integer>(), lat);
        System.out.printf(java.util.Locale.US,
                "unified ECE=%.4f abstain<0.30=%d (%.3f)%n",
                eceSum, abstain, (double) abstain / rows.size());
        BaselineHarness.report("arbitrated-route", rows.size(), correctR,
                perR, confusion, lat);
    }

    static String route(AssistantBrain brain, BiboIntentEngine engine,
                        BiboUnified.Result uni, String text) {
        // Espelha expansionAnswer + resgate do assistantAnswerInner.
        if (uni.probability >= 0.55) return uni.intent;
        BiboIntentEngine.Intent hit = engine.classify(text);
        boolean agree = hit != null && uni.intent.equals(hit.name);
        boolean strong = hit != null && hit.score >= 1.2
                && hit.margin >= 0.35 && hit.coverage >= 0.34;
        boolean wide = hit != null && hit.margin >= 3.0
                && hit.coverage >= 0.5 && hit.positiveRatio >= 0.34;
        boolean calibratedAgree = agree && uni.probability >= 0.30;
        if (hit != null && (strong || wide || calibratedAgree)
                && (agree || uni.probability < 0.35))
            return hit.name;
        AssistantBrain.Result r = brain.classify(text);
        return r.intentName.isEmpty() ? "__fora__" : r.intentName;
    }
}
