package br.com.fernandothedev.exemplo;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Segundo cérebro de intenções do Bibo (1.5.0).
 *
 * O classificador original continua cuidando das 65 intenções históricas.
 * Este motor carrega assets/model/bibo_intents.bin, treinado fora do
 * aparelho em training/expand_intents_v15.py sobre um espaço combinatório
 * de dezenas de milhões de exemplos agregados por estatísticas
 * suficientes, e reconhece centenas de intenções novas: análise dos
 * dados, calculadoras, educação financeira, ajuda do app, social e
 * alertas. Ele só classifica; números das respostas vêm de BiboPowers
 * sobre os dados reais, nunca do modelo.
 */
public class BiboIntentEngine {

    public static class Intent {
        public String name;
        public String handler; // bruto do asset (borda)
        public HandlerKind handlerKind = HandlerKind.UNKNOWN;
        public PowerKey powerKey = PowerKey.UNKNOWN;
        public CalcKey calcKey = CalcKey.UNKNOWN;
        public String label;
        public String answer;
        public double score;
        public double margin;
        public double coverage;      // features da frase no vocabulário
        public double positiveRatio; // das casadas, quantas pesam a favor
    }

    static class Def {
        String name, handler, label, answer;
        HandlerKind handlerKind = HandlerKind.UNKNOWN;
        PowerKey powerKey = PowerKey.UNKNOWN;
        CalcKey calcKey = CalcKey.UNKNOWN;
        float scale;
        int[] featIds;
        byte[] weights;
    }

    final List<Def> defs = new ArrayList<Def>();
    final Map<String, Integer> vocab = new HashMap<String, Integer>();
    public long trainingExamples = 0;
    public boolean loaded = false;

    public BiboIntentEngine(android.content.res.AssetManager assets) {
        InputStream in = null;
        try {
            in = assets.open("model/bibo_intents.bin");
            load(in);
        } catch (Exception e) {
            loaded = false;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
    }

    public BiboIntentEngine(InputStream in) {
        try { load(in); } catch (Exception e) { loaded = false; }
    }

    void load(InputStream raw) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(raw));
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (magic[0] != 'B' || magic[1] != 'I' || magic[2] != 'B' || magic[3] != 'O')
            throw new Exception("magic invalido");
        int version = in.readUnsignedByte();
        if (version != 1) throw new Exception("versao desconhecida");
        trainingExamples = in.readLong();
        int intentCount = in.readUnsignedShort();
        int vocabSize = in.readInt();
        if (intentCount <= 0 || intentCount > 1024 || vocabSize <= 0
                || vocabSize > 500000) throw new Exception("cabecalho implausivel");
        for (int i = 0; i < vocabSize; i++) vocab.put(readUtf(in), i);
        for (int i = 0; i < intentCount; i++) {
            Def d = new Def();
            d.name = readUtf(in);
            d.handler = readUtf(in);
            // handler vira enum uma vez no carregamento, nunca por pergunta
            if (d.handler.startsWith("power:")) {
                d.handlerKind = HandlerKind.POWER;
                d.powerKey = PowerKey.fromKey(d.handler.substring(6));
            } else if (d.handler.startsWith("calc:")) {
                d.handlerKind = HandlerKind.CALC;
                d.calcKey = CalcKey.fromKey(d.handler.substring(5));
            } else if (d.handler.startsWith("text")) {
                d.handlerKind = HandlerKind.TEXT;
            }
            d.label = readUtf(in);
            d.answer = readUtf(in);
            d.scale = in.readFloat();
            int n = in.readInt();
            if (n < 0 || n > vocabSize) throw new Exception("pesos implausiveis");
            d.featIds = new int[n];
            d.weights = new byte[n];
            int prev = 0;
            for (int j = 0; j < n; j++) {
                int delta = 0, shift = 0, b;
                do {
                    b = in.readUnsignedByte();
                    delta |= (b & 0x7F) << shift;
                    shift += 7;
                } while ((b & 0x80) != 0);
                prev += delta;
                d.featIds[j] = prev;
                d.weights[j] = in.readByte();
            }
            defs.add(d);
        }
        loaded = true;
    }

    static String readUtf(DataInputStream in) throws Exception {
        int len = in.readUnsignedShort();
        byte[] b = new byte[len];
        in.readFully(b);
        return new String(b, "UTF-8");
    }

    public int intentCount() { return defs.size(); }

    /** Definição por nome (arbitragem unificada escolhe, motor responde). */
    public Intent byName(String name) {
        if (!loaded || name == null) return null;
        for (Def d : defs) {
            if (!d.name.equals(name)) continue;
            Intent r = new Intent();
            r.name = d.name;
            r.handler = d.handler;
            r.handlerKind = d.handlerKind;
            r.powerKey = d.powerKey;
            r.calcKey = d.calcKey;
            r.label = d.label;
            r.answer = d.answer;
            return r;
        }
        return null;
    }

    static List<String> features(String norm) {
        List<String> out = new ArrayList<String>();
        if (norm == null || norm.isEmpty()) return out;
        String[] toks = norm.split("\\s+");
        for (int i = 0; i < toks.length; i++) {
            out.add("w:" + toks[i]);
            if (i + 1 < toks.length) out.add("w:" + toks[i] + "_" + toks[i + 1]);
            if (toks[i].length() >= 5) out.add("p:" + toks[i].substring(0, 4));
        }
        return out;
    }

    /** Classifica; devolve null se o modelo não carregou ou nada casou. */
    public Intent classify(String question) {
        if (!loaded) return null;
        String norm = AssistantBrain.normalize(question);
        Map<Integer, Integer> x = new HashMap<Integer, Integer>();
        List<String> feats = features(norm);
        for (String f : feats) {
            Integer id = vocab.get(f);
            // contagem com teto 2: repetição é sinal ("juros sobre
            // juros"), mas repetir 5x não infla o score sem limite
            if (id != null) {
                Integer c = x.get(id);
                x.put(id, c == null ? 1 : Math.min(2, c + 1));
            }
        }
        if (x.isEmpty()) return null;
        double normFactor = Math.sqrt(Math.max(1, x.size()));
        Def best = null;
        double bestScore = -1e18, secondScore = -1e18;
        for (Def d : defs) {
            double s = 0;
            // pesos ordenados por feature: busca binária por feature da frase
            for (Map.Entry<Integer, Integer> e : x.entrySet()) {
                int lo = 0, hi = d.featIds.length - 1, found = -1;
                int target = e.getKey();
                while (lo <= hi) {
                    int mid = (lo + hi) / 2;
                    if (d.featIds[mid] == target) { found = mid; break; }
                    if (d.featIds[mid] < target) lo = mid + 1; else hi = mid - 1;
                }
                if (found >= 0) s += e.getValue() * d.weights[found] * d.scale;
            }
            s /= normFactor;
            if (s > bestScore) {
                secondScore = bestScore;
                bestScore = s;
                best = d;
            } else if (s > secondScore) {
                secondScore = s;
            }
        }
        if (best == null) return null;
        Intent r = new Intent();
        r.name = best.name;
        r.handler = best.handler;
        r.handlerKind = best.handlerKind;
        r.powerKey = best.powerKey;
        r.calcKey = best.calcKey;
        r.label = best.label;
        r.answer = best.answer;
        r.score = bestScore;
        r.margin = bestScore - secondScore;
        r.coverage = feats.isEmpty() ? 0
                : (double) x.size() / feats.size();
        int positive = 0;
        for (Integer id : x.keySet()) {
            int lo = 0, hi = best.featIds.length - 1, found = -1;
            while (lo <= hi) {
                int mid = (lo + hi) / 2;
                if (best.featIds[mid] == id) { found = mid; break; }
                if (best.featIds[mid] < id) lo = mid + 1; else hi = mid - 1;
            }
            if (found >= 0 && best.weights[found] > 0) positive++;
        }
        r.positiveRatio = x.isEmpty() ? 0 : (double) positive / x.size();
        return r;
    }
}
