package br.com.fernandothedev.exemplo;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;

/**
 * Classificador unificado de intenções do Bibo (1.9.0).
 *
 * Um único espaço de decisão para as intenções históricas e as da
 * expansão (269 nomes únicos + fora de domínio), treinado fora do
 * aparelho em training/bibo_v19/ (numpy, CPU): embedding médio
 * hasheado tipo fastText — palavra uni/bigrama + char 3-5 gramas,
 * normalização leve que preserva significado — com cabeça linear e
 * temperatura de calibração. Pesos INT8 por linha no asset
 * model/bibo_unified.bin (formato BIBU v1; loader também aceita
 * v2 INT16; medido: INT8 perde 0,003 ponto vs INT16 no dev,
 * versionado e validado na
 * carga); inferência em Java puro, buffers reutilizados, sem alocação
 * no caminho quente além do resultado.
 *
 * Ele só interpreta e propõe: quem calcula, valida, confirma e executa
 * continua sendo o código determinístico.
 */
public class BiboUnified {

    public static class Result {
        public String intent = "";
        public double probability;
        public String secondIntent = "";
        public double secondProbability;
        public double margin;
        public boolean outOfDomain;
        /** vetor do documento (dim), para protótipos pessoais. */
        public float[] embedding;
    }

    public boolean loaded = false;
    public int buckets = 0;
    public int dim = 0;
    public int classCount = 0;
    double temperature = 1.0;
    String[] labels = new String[0];
    float[] embScale = new float[0];
    short[] emb = new short[0];        // buckets x dim quantizado
    float[] headScale = new float[0];  // por classe
    short[] head = new short[0];       // classes x dim quantizado
    float[] bias = new float[0];
    boolean linear = false;  // BIBU v3: linha por feature = logits

    // buffers reutilizados (uma thread de conversa por vez no app;
    // classify é sincronizado para segurança entre threads)
    private float[] docVec = new float[0];
    private double[] logits = new double[0];

    public BiboUnified(android.content.res.AssetManager assets) {
        InputStream in = null;
        try {
            in = assets.open("model/bibo_unified.bin");
            load(in);
        } catch (Exception e) {
            loaded = false;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
    }

    public BiboUnified(InputStream in) {
        try { load(in); } catch (Exception e) { loaded = false; }
    }

    void load(InputStream raw) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(raw));
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (magic[0] != 'B' || magic[1] != 'I' || magic[2] != 'B'
                || magic[3] != 'U') throw new Exception("magic invalido");
        int version = in.readUnsignedByte();
        if (version != 1 && version != 2 && version != 3)
            throw new Exception("versao desconhecida");
        buckets = in.readInt();
        dim = in.readInt();
        classCount = in.readInt();
        temperature = in.readFloat();
        if (buckets <= 0 || buckets > 1 << 20 || dim <= 0 || dim > 512
                || classCount <= 0 || classCount > 1024
                || !(temperature > 0.05 && temperature < 20))
            throw new Exception("cabecalho implausivel");
        labels = new String[classCount];
        for (int i = 0; i < classCount; i++) labels[i] = readUtf(in);
        embScale = new float[buckets];
        for (int i = 0; i < buckets; i++) embScale[i] = in.readFloat();
        emb = new short[buckets * dim];
        readQuantized(in, emb, version == 2 ? 2 : 1);
        linear = version == 3;
        if (!linear) {
            headScale = new float[classCount];
            for (int i = 0; i < classCount; i++) headScale[i] = in.readFloat();
            head = new short[classCount * dim];
            readQuantized(in, head, version);
        }
        bias = new float[classCount];
        for (int i = 0; i < classCount; i++) bias[i] = in.readFloat();
        docVec = new float[dim];
        logits = new double[classCount];
        loaded = true;
    }

    static void readQuantized(DataInputStream in, short[] out,
                              int version) throws Exception {
        if (version == 2) {
            for (int i = 0; i < out.length; i++) out[i] = in.readShort();
        } else {
            byte[] raw = new byte[out.length];
            in.readFully(raw);
            for (int i = 0; i < out.length; i++) out[i] = raw[i];
        }
    }

    static String readUtf(DataInputStream in) throws Exception {
        int len = in.readUnsignedShort();
        byte[] b = new byte[len];
        in.readFully(b);
        return new String(b, "UTF-8");
    }

    public int parameterCount() {
        return linear ? buckets * dim + classCount
                : buckets * dim + classCount * dim + classCount;
    }

    /** Embedding médio do texto (cópia), para protótipos pessoais. */
    public synchronized float[] embed(String text) {
        if (!loaded) return new float[0];
        computeDocVec(BiboNormalize.light(text));
        return docVec.clone();
    }

    private void computeDocVec(String norm) {
        for (int d = 0; d < dim; d++) docVec[d] = 0f;
        if (norm.isEmpty()) return;
        String[] toks = norm.split(" ");
        int features = 0;
        for (int i = 0; i < toks.length; i++) {
            features += addFeature("w:" + toks[i]);
            if (i + 1 < toks.length)
                features += addFeature("b:" + toks[i] + "_" + toks[i + 1]);
            String padded = "#" + toks[i] + "#";
            for (int n = 3; n <= 5; n++)
                for (int j = 0; j + n <= padded.length(); j++)
                    features += addFeature("c:" + padded.substring(j, j + n));
        }
        if (features > 0) {
            double div = linear ? Math.sqrt(features) : features;
            for (int d = 0; d < dim; d++) docVec[d] /= div;
        }
    }

    private int addFeature(String feature) {
        int row = BiboNormalize.bucket(feature, buckets);
        float scale = embScale[row];
        int base = row * dim;
        for (int d = 0; d < dim; d++) docVec[d] += emb[base + d] * scale;
        return 1;
    }

    /** Classifica; probabilidades calibradas por temperatura. */
    public synchronized Result classify(String text) {
        Result r = new Result();
        if (!loaded) return r;
        computeDocVec(BiboNormalize.light(text));
        double max = -1e18;
        for (int c = 0; c < classCount; c++) {
            double s;
            if (linear) {
                s = bias[c] + docVec[c];
            } else {
                s = bias[c];
                float scale = headScale[c];
                int base = c * dim;
                for (int d = 0; d < dim; d++)
                    s += docVec[d] * head[base + d] * scale;
            }
            logits[c] = s / temperature;
            if (logits[c] > max) max = logits[c];
        }
        double sum = 0;
        int best = -1, second = -1;
        for (int c = 0; c < classCount; c++) {
            logits[c] = Math.exp(logits[c] - max);
            sum += logits[c];
            if (best < 0 || logits[c] > logits[best]) {
                second = best;
                best = c;
            } else if (second < 0 || logits[c] > logits[second]) {
                second = c;
            }
        }
        if (best < 0 || sum == 0) return r;
        r.intent = labels[best];
        r.probability = logits[best] / sum;
        if (second >= 0) {
            r.secondIntent = labels[second];
            r.secondProbability = logits[second] / sum;
        }
        r.margin = r.probability - r.secondProbability;
        r.outOfDomain = "__fora__".equals(r.intent);
        r.embedding = docVec.clone();
        return r;
    }
}
