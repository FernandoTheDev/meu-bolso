package br.com.fernandothedev.exemplo;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileReader;
import java.util.HashMap;
import java.util.Map;

/**
 * Baseline reproduzível da arquitetura 1.8.3 (dois cérebros) sobre um
 * TSV rotulado (label \t texto), replicando a decisão de roteamento:
 * segundo cérebro primeiro com o gate atual (strongTemplate/wideMargin),
 * senão o classificador antigo. Sem os caminhos determinísticos
 * anteriores (informal/multi/fluxo/comparativo), que não são
 * classificadores — a comparação é classificador contra classificador.
 *
 * Uso: BaselineHarness <modelDir> <tsv> [repeticoesLatencia]
 */
public class BaselineHarness {
    public static void main(String[] args) throws Exception {
        String modelDir = args[0];
        String tsv = args[1];
        AssistantBrain brain = new AssistantBrain(
                new FileInputStream(modelDir + "/bolso_model.bin"));
        BiboIntentEngine engine = new BiboIntentEngine(
                new FileInputStream(modelDir + "/bibo_intents.bin"));
        System.out.println("loaded old=" + brain.modelLoaded
                + " intents=" + brain.intentCount
                + " new=" + engine.loaded
                + " intents=" + engine.intentCount());

        java.util.List<String[]> rows = new java.util.ArrayList<String[]>();
        BufferedReader br = new BufferedReader(new java.io.InputStreamReader(new FileInputStream(tsv), "UTF-8"));
        String line;
        while ((line = br.readLine()) != null) {
            int tab = line.indexOf('\t');
            if (tab > 0) rows.add(new String[]{line.substring(0, tab),
                    line.substring(tab + 1)});
        }
        br.close();

        Map<String, int[]> per = new HashMap<String, int[]>(); // tp,fp,fn
        Map<String, Integer> confusion = new HashMap<String, Integer>();
        int correct = 0, stolen = 0, oldCorrectWhenStolen = 0;
        long[] lat = new long[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            String gold = rows.get(i)[0];
            String text = rows.get(i)[1];
            long t0 = System.nanoTime();
            String pred = route(brain, engine, text);
            lat[i] = System.nanoTime() - t0;
            if (pred.equals(gold)) correct++;
            bump(per, gold, pred);
            if (!pred.equals(gold)) {
                String key = gold + " -> " + pred;
                Integer c = confusion.get(key);
                confusion.put(key, c == null ? 1 : c + 1);
            }
            // roubo de rota: segundo cérebro respondeu e errou, antigo acertaria
            BiboIntentEngine.Intent hit = engine.classify(text);
            boolean gate = hit != null
                    && ((hit.score >= 1.2 && hit.margin >= 0.35
                            && hit.coverage >= 0.34)
                        || (hit.margin >= 3.0 && hit.coverage >= 0.5));
            if (gate && !hit.name.equals(gold)) {
                stolen++;
                AssistantBrain.Result r = brain.classify(text);
                if (r.intentName.equals(gold)) oldCorrectWhenStolen++;
            }
        }
        report("baseline-1.8.3", rows.size(), correct, per, confusion, lat);
        System.out.println("routeSteals=" + stolen
                + " oldWouldBeRight=" + oldCorrectWhenStolen);
    }

    static String route(AssistantBrain brain, BiboIntentEngine engine,
                        String text) {
        BiboIntentEngine.Intent hit = engine.classify(text);
        boolean strong = hit != null && hit.score >= 1.2
                && hit.margin >= 0.35 && hit.coverage >= 0.34;
        boolean wide = hit != null && hit.margin >= 3.0
                && hit.coverage >= 0.5;
        if (strong || wide) return hit.name;
        AssistantBrain.Result r = brain.classify(text);
        return r.intentName.isEmpty() ? "__fora__" : r.intentName;
    }

    static void bump(Map<String, int[]> per, String gold, String pred) {
        int[] g = per.get(gold);
        if (g == null) { g = new int[3]; per.put(gold, g); }
        int[] p = per.get(pred);
        if (p == null) { p = new int[3]; per.put(pred, p); }
        if (gold.equals(pred)) g[0]++;
        else { g[2]++; p[1]++; }
    }

    static void report(String name, int n, int correct,
                       Map<String, int[]> per,
                       Map<String, Integer> confusion, long[] lat) {
        double macroF1 = 0;
        int classes = 0;
        for (Map.Entry<String, int[]> e : per.entrySet()) {
            int tp = e.getValue()[0], fp = e.getValue()[1], fn = e.getValue()[2];
            if (tp + fn == 0) continue;
            double prec = tp + fp == 0 ? 0 : (double) tp / (tp + fp);
            double rec = tp + fn == 0 ? 0 : (double) tp / (tp + fn);
            macroF1 += prec + rec == 0 ? 0 : 2 * prec * rec / (prec + rec);
            classes++;
        }
        java.util.Arrays.sort(lat);
        System.out.printf(java.util.Locale.US,
                "%s n=%d acc=%.4f macroF1=%.4f classes=%d "
                        + "latMs p50=%.3f p95=%.3f p99=%.3f%n",
                name, n, (double) correct / n, macroF1 / classes, classes,
                lat[lat.length / 2] / 1e6,
                lat[(int) (lat.length * 0.95)] / 1e6,
                lat[(int) (lat.length * 0.99)] / 1e6);
        java.util.List<Map.Entry<String, Integer>> conf =
                new java.util.ArrayList<Map.Entry<String, Integer>>(
                        confusion.entrySet());
        java.util.Collections.sort(conf,
                new java.util.Comparator<Map.Entry<String, Integer>>() {
                    public int compare(Map.Entry<String, Integer> a,
                                       Map.Entry<String, Integer> b) {
                        return b.getValue() - a.getValue();
                    }
                });
        for (int i = 0; i < Math.min(15, conf.size()); i++)
            System.out.println("confusion " + conf.get(i).getValue()
                    + " " + conf.get(i).getKey());
    }
}
