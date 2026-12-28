import br.com.fernandothedev.exemplo.AssistantBrain;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileReader;

/** Classifica stress_cases.tsv (texto \t esperado \t tipo) e imprime TSV. */
public class StressHarness {
    public static void main(String[] args) throws Exception {
        AssistantBrain brain = new AssistantBrain(new FileInputStream(args[0]));
        BufferedReader br = new BufferedReader(new FileReader(args[1]));
        String line;
        while ((line = br.readLine()) != null) {
            String[] parts = line.split("\t");
            if (parts.length < 3) continue;
            AssistantBrain.Result r = brain.classify(parts[0]);
            System.out.printf("%s\t%s\t%s\t%s\t%.3f\t%s%n",
                    parts[0], parts[1], parts[2],
                    r.intent == null ? "null" : r.intent, r.confidence,
                    r.secondIntent == null ? "null" : r.secondIntent + ":" + String.format("%.3f", r.secondConfidence));
        }
        br.close();
    }
}
