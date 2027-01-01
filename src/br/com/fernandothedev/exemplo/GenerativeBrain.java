package br.com.fernandothedev.exemplo;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Mini modelo de linguagem neural generativo do bolso. (v14, em escala).
 *
 * GRU pequeno (embedding 96 -> hidden 192 -> vocabulário de palavras),
 * treinado FORA do aparelho em training/train_generative_v14.py (BPTT manual em
 * NumPy) com corpus próprio de respostas do domínio + amostras de bases
 * públicas pt-BR com licença compatível (ver training/data/SOURCES.md).
 * Pesos int8 no asset "model/generative.bin"; inferência em Java puro.
 *
 * Papel seguro: compor/varia a linguagem (abertura, explicação, sugestão,
 * conversa social). NUNCA produz fato: números viraram <num> no treino e
 * qualquer geração com dígito, token especial, repetição ou frase curta
 * demais é descartada aqui (retorna null) e o app usa a resposta
 * composicional. Valores/datas vêm sempre das ferramentas internas.
 */
public class GenerativeBrain {

    public boolean loaded = false;
    public int vocabSize = 0;
    public int paramCount = 0;

    int embDim, hidden;
    String[] vocab = new String[0];
    Map<String, Integer> tokenId = new HashMap<String, Integer>();
    float[] E, W, U, V; // v14: matrizes planas (cache/RAM)
    float[] b, bv;

    public GenerativeBrain(android.content.res.AssetManager assets) {
        InputStream in = null;
        try {
            in = assets.open("model/generative.bin");
            load(in);
        } catch (Exception e) {
            loaded = false;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
        }
    }

    public GenerativeBrain(InputStream in) {
        try { load(in); } catch (Exception e) { loaded = false; }
    }

    void load(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(raw));
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (magic[0] != 'B' || magic[1] != 'G' || magic[2] != 'E' || magic[3] != 'N')
            throw new IOException("magic inválido");
        int version = in.readUnsignedByte();
        if (version != 1) throw new IOException("versão desconhecida: " + version);
        vocabSize = in.readInt();
        embDim = in.readUnsignedShort();
        hidden = in.readUnsignedShort();
        if (vocabSize <= 0 || vocabSize > 20000 || embDim <= 0 || embDim > 512
                || hidden <= 0 || hidden > 1024)
            throw new IOException("cabeçalho implausível");
        vocab = new String[vocabSize];
        for (int i = 0; i < vocabSize; i++) {
            vocab[i] = AssistantBrain.readUtf(in);
            tokenId.put(vocab[i], i);
        }
        E = readMatrix(in, vocabSize, embDim);
        W = readMatrix(in, embDim, 3 * hidden);
        U = readMatrix(in, hidden, 3 * hidden);
        V = readMatrix(in, hidden, vocabSize);
        b = new float[3 * hidden];
        for (int i = 0; i < b.length; i++) b[i] = in.readFloat();
        bv = new float[vocabSize];
        for (int i = 0; i < bv.length; i++) bv[i] = in.readFloat();
        paramCount = vocabSize * embDim + embDim * 3 * hidden
                + hidden * 3 * hidden + hidden * vocabSize + 3 * hidden + vocabSize;
        loaded = true;
    }

    static float[] readMatrix(DataInputStream in, int rows, int cols) throws IOException {
        float scale = in.readFloat();
        float[] m = new float[rows * cols];
        byte[] row = new byte[cols];
        for (int i = 0; i < rows; i++) {
            in.readFully(row);
            int base = i * cols;
            for (int j = 0; j < cols; j++) m[base + j] = row[j] * scale;
        }
        return m;
    }

    /**
     * Gera uma frase do tópico (social|financas|geral|motivacao|explicacao),
     * opcionalmente semeada com palavras iniciais. Retorna null se o modelo
     * não carregou ou a geração não passou nos filtros de segurança.
     */
    public String generate(GenerativeTopic topic, String[] seedWords, long rngSeed) {
        return generate(topic, seedWords, rngSeed, 0.75, 10);
    }

    public String generate(GenerativeTopic topic, String[] seedWords, long rngSeed,
                           double temperature, int topK) {
        if (!loaded) return null;
        Integer topicId = topic == null ? null
                : tokenId.get("<topico_" + topic.key + ">");
        if (topicId == null) topicId = tokenId.get("<topico_geral>");
        if (topicId == null) return null;
        List<Integer> prompt = new ArrayList<Integer>();
        prompt.add(2); // <bos>
        prompt.add(topicId);
        List<String> out = new ArrayList<String>();
        if (seedWords != null) {
            for (String w : seedWords) {
                Integer id = tokenId.get(w.toLowerCase());
                if (id != null && id >= 10) {
                    prompt.add(id);
                    out.add(w.toLowerCase());
                }
            }
        }
        Random rng = new Random(rngSeed);
        float[] h = new float[hidden];
        int prev = -1;
        int maxTokens = 34;
        for (int step = 0; step < maxTokens + prompt.size(); step++) {
            int xt = step < prompt.size() ? prompt.get(step) : prev;
            h = gruStep(xt, h);
            if (step < prompt.size() - 1) continue;
            if (logitsBuf == null || logitsBuf.length != vocabSize)
                logitsBuf = new float[vocabSize];
            float[] logits = logitsBuf;
            System.arraycopy(bv, 0, logits, 0, vocabSize);
            for (int i = 0; i < hidden; i++) {
                float hi = h[i];
                if (hi == 0f) continue;
                int base = i * vocabSize;
                for (int v = 0; v < vocabSize; v++) logits[v] += hi * V[base + v];
            }
            // especiais proibidos (exceto <eos> após frase mínima)
            for (int v = 0; v < 10 && v < vocabSize; v++) {
                if (v != 3) logits[v] = -1e9f;
            }
            if (out.size() < 6) logits[3] = -1e9f;
            // anti-repetição
            Map<String, Integer> counts = new HashMap<String, Integer>();
            for (String w : out) {
                Integer c = counts.get(w);
                counts.put(w, c == null ? 1 : c + 1);
            }
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getValue() >= 2) {
                    Integer id = tokenId.get(e.getKey());
                    if (id != null) logits[id] -= 6f;
                }
            }
            prev = sampleTopK(logits, topK, temperature, rng);
            if (prev == 3) break;
            String tok = vocab[prev];
            out.add(tok);
            if ((".".equals(tok) || "?".equals(tok) || "!".equals(tok))
                    && out.size() >= 10) break;
        }
        String text = join(out);
        return acceptable(text) ? text : null;
    }

    // buffers reutilizados (sem alocação no loop quente)
    float[] bufXw, bufHu, logitsBuf;

    float[] gruStep(int xt, float[] hPrev) {
        int H = hidden;
        if (bufXw == null || bufXw.length != 3 * H) {
            bufXw = new float[3 * H];
            bufHu = new float[3 * H];
        }
        float[] xw = bufXw, hu = bufHu;
        System.arraycopy(b, 0, xw, 0, 3 * H);
        java.util.Arrays.fill(hu, 0f);
        int eBase = xt * embDim;
        for (int i = 0; i < embDim; i++) {
            float ev = E[eBase + i];
            if (ev == 0f) continue;
            int base = i * 3 * H;
            for (int j = 0; j < 3 * H; j++) xw[j] += ev * W[base + j];
        }
        for (int i = 0; i < H; i++) {
            float hv = hPrev[i];
            if (hv == 0f) continue;
            int base = i * 3 * H;
            for (int j = 0; j < 3 * H; j++) hu[j] += hv * U[base + j];
        }
        float[] h = new float[H];
        for (int i = 0; i < H; i++) {
            double z = 1.0 / (1.0 + Math.exp(-(xw[i] + hu[i])));
            double r = 1.0 / (1.0 + Math.exp(-(xw[H + i] + hu[H + i])));
            double n = Math.tanh(xw[2 * H + i] + r * hu[2 * H + i]);
            h[i] = (float) ((1 - z) * n + z * hPrev[i]);
        }
        return h;
    }

    /**
     * Amostragem top-k com seleção parcial O(vocab x k) e alocação
     * O(k): antes alocava e ordenava vetores do tamanho do vocabulário
     * a cada token (1.9.0).
     */
    static int sampleTopK(float[] logits, int k, double temperature, Random rng) {
        int n = logits.length;
        int kk = Math.max(1, Math.min(k, n));
        int[] topId = new int[kk];
        float[] topVal = new float[kk];
        int filled = 0;
        float minVal = Float.MAX_VALUE;
        int minPos = 0;
        for (int i = 0; i < n; i++) {
            float v = (float) (logits[i] / temperature);
            if (filled < kk) {
                topId[filled] = i;
                topVal[filled] = v;
                if (v < minVal) { minVal = v; minPos = filled; }
                filled++;
            } else if (v > minVal) {
                topId[minPos] = i;
                topVal[minPos] = v;
                minVal = Float.MAX_VALUE;
                for (int j = 0; j < kk; j++)
                    if (topVal[j] < minVal) { minVal = topVal[j]; minPos = j; }
            }
        }
        float max = -Float.MAX_VALUE;
        for (int j = 0; j < kk; j++) if (topVal[j] > max) max = topVal[j];
        double sum = 0;
        double[] p = new double[kk];
        for (int j = 0; j < kk; j++) {
            p[j] = Math.exp(topVal[j] - max);
            sum += p[j];
        }
        double draw = rng.nextDouble() * sum;
        for (int j = 0; j < kk; j++) {
            draw -= p[j];
            if (draw <= 0) return topId[j];
        }
        return topId[kk - 1];
    }

    static String join(List<String> toks) {
        StringBuilder sb = new StringBuilder();
        for (String t : toks) {
            if (sb.length() > 0 && !".,?!:;".contains(t)) sb.append(' ');
            sb.append(t);
        }
        String s = sb.toString().trim();
        if (!s.isEmpty()) s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        if (!s.isEmpty() && !".?!".contains(s.substring(s.length() - 1))) s += ".";
        return s;
    }

    /** Filtros: sem dígito/especial, tamanho razoável, sem repetição feia. */
    static boolean acceptable(String s) {
        if (s == null) return false;
        if (s.length() < 25 || s.length() > 260) return false;
        if (s.contains("<") || s.contains(">")) return false;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) return false;
        }
        String[] words = s.toLowerCase().split("\\s+");
        if (words.length < 6) return false;
        // coerência mínima: maioria de palavras de conteúdo, pouca pontuação
        int content = 0, punct = 0;
        String stops = " de da do das dos a o as os e em no na nos nas um uma "
                + "que se por pelo pela para com sem ao aos é ser ter vai vou ";
        for (String w : words) {
            String clean = w.replaceAll("[.,?!:;]", "");
            if (clean.length() > 3 && !stops.contains(" " + clean + " ")) content++;
            if (w.contains(",") || w.contains(":") || w.contains(";")) punct++;
        }
        if (content < words.length / 2) return false;
        if (punct > 2) return false;
        if (s.contains("..") || s.contains(",,")) return false;
        Map<String, Integer> counts = new HashMap<String, Integer>();
        for (String w : words) {
            if (w.length() <= 2) continue;
            Integer c = counts.get(w);
            int n = c == null ? 1 : c + 1;
            if (n >= 4) return false;
            counts.put(w, n);
        }
        // bigrama repetido 3x = loop
        Map<String, Integer> bigrams = new HashMap<String, Integer>();
        for (int i = 0; i + 1 < words.length; i++) {
            String bg = words[i] + " " + words[i + 1];
            Integer c = bigrams.get(bg);
            int n = c == null ? 1 : c + 1;
            if (n >= 3) return false;
            bigrams.put(bg, n);
        }
        return true;
    }
}
