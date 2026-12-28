import br.com.fernandothedev.exemplo.GenerativeBrain;

import java.io.FileInputStream;
import java.util.HashSet;
import java.util.Set;

/** Sweep temperatura/top-k do GRU: aceitação, diversidade, repetição, latência. */
public class GenSweep {
    public static void main(String[] args) throws Exception {
        GenerativeBrain gen = new GenerativeBrain(new FileInputStream(args[0]));
        System.out.println("loaded=" + gen.loaded + " vocab=" + gen.vocabSize
                + " params=" + gen.paramCount);
        String[] topics = {"social", "motivacao", "financas", "explicacao"};
        double[] temps = {0.6, 0.75, 0.85, 1.0, 1.15};
        int[] topks = {10, 25, 40, 80};
        for (double temp : temps) {
            for (int topk : topks) {
                int accepted = 0, total = 0, words = 0;
                Set<String> uniq = new HashSet<String>();
                Set<String> bigrams = new HashSet<String>();
                long t0 = System.nanoTime();
                for (String topic : topics) {
                    for (int i = 0; i < 25; i++) {
                        total++;
                        String text = gen.generate(topic, null, 5000 + i * 31, temp, topk);
                        if (text == null) continue;
                        accepted++;
                        uniq.add(text);
                        String[] w = text.toLowerCase().split("\\s+");
                        words += w.length;
                        for (int j = 0; j + 1 < w.length; j++) bigrams.add(w[j] + " " + w[j + 1]);
                    }
                }
                long ms = (System.nanoTime() - t0) / 1000000;
                System.out.printf("temp=%.2f topk=%d aceitas=%d/%d unicas=%d "
                                + "palavras/frase=%.1f bigramas_distintos=%d latencia=%.1fms/frase%n",
                        temp, topk, accepted, total, uniq.size(),
                        accepted == 0 ? 0 : (double) words / accepted,
                        bigrams.size(), (double) ms / total);
            }
        }
        // amostras finais nos parâmetros do app
        for (String topic : topics) {
            for (int i = 0; i < 3; i++) {
                System.out.println("[" + topic + "] "
                        + gen.generate(topic, null, 9000 + i * 13, 0.85, 40));
            }
        }
    }
}
