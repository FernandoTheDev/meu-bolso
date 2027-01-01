package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Aprendizado personalizado estruturado do Bibo (1.9.0).
 *
 * Protótipos semânticos por perfil: cada correção confirmada vira um
 * exemplar (embedding + intenção + origem + data + confirmações),
 * inspecionável, editável e reversível — sem backpropagation no
 * aparelho e sem dissolver o aprendizado nos pesos do modelo base.
 * Só aprende de sinal forte (correção/clarificação confirmada); nunca
 * de resposta do próprio modelo, texto colado, descrição bancária ou
 * silêncio. Influência limitada e isolada por perfil: a correção de
 * um perfil não muda o comportamento de outro.
 */
public class BiboPrototypes {

    public static class Prototype {
        public String intent = "";
        public float[] vector = new float[0];
        public long createdAt;
        public int confirmations = 1;
        public String origin = "";
    }

    static final int MAX_PER_PROFILE = 240;
    /** teto de influência sobre a probabilidade do classificador */
    public static final double MAX_BOOST = 0.18;

    final List<Prototype> items = new ArrayList<Prototype>();

    public int size() { return items.size(); }

    public void clear() { items.clear(); }

    /**
     * Registra correção confirmada. Mesmo vetor+intenção reforça o
     * protótipo existente em vez de duplicar; conflito (vetor muito
     * próximo, intenção diferente) substitui o antigo, porque a
     * correção mais recente confirmada manda — e fica reversível
     * removendo o protótipo.
     */
    public void learn(String intent, float[] vector, String origin,
                      long now) {
        if (intent == null || intent.isEmpty() || vector == null
                || vector.length == 0) return;
        float[] unit = unit(vector);
        for (int i = items.size() - 1; i >= 0; i--) {
            Prototype p = items.get(i);
            double cos = cosine(unit, p.vector);
            if (cos > 0.92) {
                if (p.intent.equals(intent)) {
                    p.confirmations++;
                    return;
                }
                items.remove(i); // conflito resolvido pela correção nova
            }
        }
        Prototype p = new Prototype();
        p.intent = intent;
        p.vector = unit;
        p.createdAt = now;
        p.origin = origin == null ? "" : origin;
        items.add(p);
        while (items.size() > MAX_PER_PROFILE) items.remove(0);
    }

    /**
     * Boost limitado para a intenção do protótipo mais próximo, ou 0.
     * Só vizinho muito próximo influencia, e nunca além de MAX_BOOST:
     * protótipo pessoal desempata, não sequestra a classificação.
     */
    public double boostFor(String intent, float[] vector) {
        if (intent == null || vector == null || vector.length == 0)
            return 0;
        float[] unit = unit(vector);
        double best = 0;
        for (Prototype p : items) {
            if (!p.intent.equals(intent)) continue;
            double cos = cosine(unit, p.vector);
            if (cos > best) best = cos;
        }
        if (best < 0.72) return 0;
        double strength = (best - 0.72) / 0.28;
        return MAX_BOOST * Math.min(1.0, strength);
    }

    /** Intenção do vizinho mais próximo acima do limiar, ou null. */
    public String nearestIntent(float[] vector, double minCosine) {
        if (vector == null || vector.length == 0) return null;
        float[] unit = unit(vector);
        String bestIntent = null;
        double best = minCosine;
        for (Prototype p : items) {
            double cos = cosine(unit, p.vector);
            if (cos > best) {
                best = cos;
                bestIntent = p.intent;
            }
        }
        return bestIntent;
    }

    public boolean remove(String intent, long createdAt) {
        for (int i = 0; i < items.size(); i++) {
            Prototype p = items.get(i);
            if (p.intent.equals(intent) && p.createdAt == createdAt) {
                items.remove(i);
                return true;
            }
        }
        return false;
    }

    static float[] unit(float[] v) {
        float[] out = v.clone();
        double norm = 0;
        for (float x : out) norm += (double) x * x;
        norm = Math.sqrt(norm);
        if (norm > 0) for (int i = 0; i < out.length; i++) out[i] /= norm;
        return out;
    }

    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length
                || a.length == 0) return 0;
        double dot = 0;
        for (int i = 0; i < a.length; i++) dot += (double) a[i] * b[i];
        return dot; // vetores já unitários neste uso
    }

    /** intent|createdAt|confirmations|origin|v0,v1,...;... (4 casas) */
    public String serialize() {
        StringBuilder sb = new StringBuilder();
        for (Prototype p : items) {
            if (sb.length() > 0) sb.append(';');
            sb.append(p.intent).append('|').append(p.createdAt).append('|')
                    .append(p.confirmations).append('|')
                    .append(p.origin.replace('|', ' ').replace(';', ' '))
                    .append('|');
            for (int i = 0; i < p.vector.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(String.format(Locale.US, "%.4f", p.vector[i]));
            }
        }
        return sb.toString();
    }

    public void restore(String data) {
        clear();
        if (data == null || data.isEmpty()) return;
        try {
            for (String part : data.split(";")) {
                String[] f = part.split("\\|", -1);
                if (f.length != 5) continue;
                String[] nums = f[4].split(",");
                float[] v = new float[nums.length];
                for (int i = 0; i < nums.length; i++)
                    v[i] = Float.parseFloat(nums[i]);
                Prototype p = new Prototype();
                p.intent = f[0];
                p.createdAt = Long.parseLong(f[1]);
                p.confirmations = Integer.parseInt(f[2]);
                p.origin = f[3];
                p.vector = unit(v);
                items.add(p);
                if (items.size() >= MAX_PER_PROFILE) break;
            }
        } catch (Exception ignored) {
            clear();
        }
    }
}
