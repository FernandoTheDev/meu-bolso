package br.com.fernandothedev.exemplo;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mini modelo local do assistente bolso.
 *
 * Não é um LLM: é um classificador linear esparso de intenção treinado FORA
 * do aparelho (training/generate_and_train.py) num corpus sintético próprio
 * de mais de um milhão de frases pt-BR — híbrido Complement Naive Bayes + centroide
 * TF-IDF destilado num único vetor de pesos por intenção (palavra uni/bigrama
 * + subword BPE uni/bigrama + char 3-4g, pesos int16 podados top-K). O celular só carrega
 * o asset "model/bolso_model.bin" e classifica em ms, tudo offline.
 *
 * Embeddings: mapa semântico dos tokens BPE (co-ocorrência -> PPMI ->
 * projeção aleatória, dim 128, int8 no asset), em ensemble com o
 * classificador esparso e expostos via embed()/cosine() para recuperação
 * semântica de memórias por similaridade.
 *
 * Tokenizer: BPE próprio treinado no corpus gerado, com vocabulário, merges
 * e ids estáveis salvos no asset (<pad>=0, <unk>=1, <bos>=2, <eos>=3).
 * A inferência normaliza a mensagem, tokeniza cada palavra com os merges
 * BPE (encode/tokenize) e usa os subwords como features do classificador —
 * eles substituem os char n-gramas da v11.
 *
 * Formato do asset (big-endian, ver o script de treino):
 *   magic "BLSO", u8 versão=3, u32 trainingExamples, u16 intentCount,
 *   u32 vocabSize, u32 tokenizerVocabSize, u32 mergeCount, u16 embDim,
 *   f32 betaEnsemble; embeddings por token BPE (f32 escala, i16 pesoIdf,
 *   embDim x i8) e centroide de embedding por intenção (f32 escala +
 *   embDim x i8, no fim de cada intenção);
 *   tokenizer: vocabulário BPE (u16 len + utf8, id = ordem) e merges como
 *   pares de u16; classificador: vocabulário de features (u16 len + utf8 +
 *   i16 idf*1000, peso do tipo já embutido); intenções: u16 len + nome,
 *   f32 bias, f32 escala, u32 nEntradas, entradas ordenadas por featureId:
 *   varint(deltaId)+i16 peso.
 *
 * Se o asset faltar/corromper, não crasha: cai num fallback seguro em que só
 * o reconhecimento direto de conversa social curta responde e o resto volta
 * com intent=null/confiança 0 (o app mostra o fallback dele).
 */
public class AssistantBrain {
    // regex recorrentes pré-compiladas (normalize roda por pergunta)
    static final java.util.regex.Pattern MARKS_PATTERN =
            java.util.regex.Pattern.compile("\\p{M}");
    static final java.util.regex.Pattern NON_ALNUM_PATTERN =
            java.util.regex.Pattern.compile("[^a-z0-9 ]");
    static final java.util.regex.Pattern NON_ALNUM_SLASH_PATTERN =
            java.util.regex.Pattern.compile("[^a-z0-9/ ]");
    static final java.util.regex.Pattern SPACES_PATTERN =
            java.util.regex.Pattern.compile("\\s+");


    public static class Result {
        public IntentKind intent = IntentKind.UNKNOWN;
        public String intentName = ""; // nome bruto do modelo (borda/rótulo)
        public double confidence;
        public IntentKind secondIntent = IntentKind.UNKNOWN;
        public String secondIntentName = "";
        public double secondConfidence;
        public IntentKind thirdIntent = IntentKind.UNKNOWN;
        public String thirdIntentName = "";
        public double thirdConfidence;
        void setIntent(IntentKind k, String name) { intent = k; intentName = name == null ? "" : name; }
        void setSecond(IntentKind k, String name) { secondIntent = k; secondIntentName = name == null ? "" : name; }
        void setThird(IntentKind k, String name) { thirdIntent = k; thirdIntentName = name == null ? "" : name; }
    }

    public static class Entities {
        public long moneyCents = -1;
        public PeriodKind period = PeriodKind.NONE;
        public int periodMonth = 0; // 1..12 quando period == MES_NOMEADO (dezembro = 12)
        public List<String> categories = new ArrayList<String>();
        public List<CategoryKind> categoryKinds = new ArrayList<CategoryKind>();
        public String person = null;      // nome do perfil como cadastrado
        public String box = null;
        public String fixed = null;
        // v12: data futura/relativa citada (planejamento, lembrete, memória)
        public long dateTs = -1;          // epoch ms (meia-noite local) ou -1
        public String dateLabel = null;   // ex.: "dezembro de 2026", "daqui a 3 meses"
        public String destination = null; // destino de viagem citado, se conhecido
        public String targetObject = null;// objeto de compra citado (moto, celular...)
    }

    // ---------------- normalização (idêntica ao Python de treino) ----------------
    static final Map<String, String> SYNONYMS = new HashMap<String, String>();
    static {
        String[][] syn = {
                {"grana", "dinheiro"}, {"bufunfa", "dinheiro"}, {"dimdim", "dinheiro"},
                {"supermercado", "mercado"}, {"feira", "mercado"}, {"comida", "mercado"},
                {"rango", "mercado"}, {"almoco", "mercado"}, {"janta", "mercado"},
                {"mercadinho", "mercado"}, {"padaria", "mercado"},
                {"onibus", "transporte"}, {"gasolina", "transporte"}, {"uber", "transporte"},
                {"combustivel", "transporte"}, {"passagem", "transporte"},
                {"aluguel", "moradia"}, {"condominio", "moradia"},
                {"luz", "contas"}, {"agua", "contas"}, {"internet", "contas"},
                {"telefone", "contas"}, {"boleto", "contas"}, {"assinatura", "contas"},
                {"cinema", "lazer"}, {"bar", "lazer"}, {"jogo", "lazer"},
                {"ifood", "lazer"}, {"delivery", "lazer"}, {"restaurante", "lazer"},
                {"streaming", "lazer"},
                {"remedio", "saude"}, {"farmacia", "saude"}, {"medico", "saude"},
                {"academia", "saude"},
                {"trampo", "freela"},
                {"cofrinho", "caixinha"}, {"poupanca", "caixinha"}, {"reserva", "caixinha"},
                {"objetivo", "caixinha"},
                {"fixos", "fixo"}, {"recorrente", "fixo"}, {"recorrentes", "fixo"},
                {"vc", "voce"}, {"pra", "para"}, {"pro", "para"}, {"ta", "esta"},
                {"to", "estou"}, {"qto", "quanto"}, {"qnt", "quanto"}, {"hj", "hoje"},
                {"salve", "oi"}, {"opa", "oi"}, {"fala", "oi"},
                {"blz", "beleza"}, {"vlw", "valeu"}, {"obg", "obrigado"}, {"tmj", "valeu"},
                {"tbm", "tambem"}, {"tb", "tambem"}, {"pq", "porque"}, {"dps", "depois"}, {"agr", "agora"},
                {"msm", "mesmo"}, {"qnd", "quando"}, {"ond", "onde"}, {"cmg", "comigo"},
                {"pfv", "favor"},
                {"naum", "nao"}, {"q", "que"},
                {"quebrado", "apertado"}, {"liso", "apertado"}, {"ferrado", "apertado"},
                {"caranga", "carro"}, {"bike", "bicicleta"}, {"note", "notebook"},
                {"pc", "computador"}, {"cel", "celular"}, {"niver", "aniversario"},
                {"casorio", "casamento"}, {"msg", "mensagem"},
                // nota v12: festa/sonho/celular/plano viraram tokens próprios
                // (plano_evento/plano_sonho/plano_compra/planejamento)
        };
        for (String[] pair : syn) SYNONYMS.put(pair[0], pair[1]);
    }

    // 1.9.0: conceitos que a normalização antiga apagava. Eles entram
    // em representação dupla (token próprio + categoria), preservando
    // a distinção sem perder a feature que o modelo antigo aprendeu:
    // padaria != supermercado, reserva != poupanca != objetivo,
    // luz != internet, restaurante != delivery.
    static final java.util.Set<String> PRESERVE_TOKEN =
            new java.util.HashSet<String>(java.util.Arrays.asList(
                    "padaria", "supermercado", "almoco", "janta", "restaurante",
                    "delivery", "feira", "reserva", "poupanca", "objetivo",
                    "cofrinho", "luz", "agua", "internet", "telefone",
                    "assinatura", "gasolina", "uber", "onibus", "aluguel",
                    "condominio", "farmacia", "remedio", "academia"));

    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(new Locale("pt", "BR")),
                Normalizer.Form.NFD);
        n = MARKS_PATTERN.matcher(n).replaceAll("");
        n = NON_ALNUM_PATTERN.matcher(n).replaceAll(" ");
        String[] toks = SPACES_PATTERN.split(n.trim());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < toks.length; i++) {
            String tok = toks[i];
            if (tok.isEmpty()) continue;
            // "fala" só é saudação sozinho ou chamando o Bibo; como
            // verbo ("me fala meu saldo") ele fica verbo.
            if (tok.equals("fala")) {
                boolean greeting = toks.length == 1
                        || (i + 1 < toks.length && (toks[i + 1].equals("bolso")
                                || toks[i + 1].equals("ai")
                                || toks[i + 1].equals("tu")));
                sb.append(greeting ? "oi" : "fala").append(' ');
                continue;
            }
            String syn = SYNONYMS.get(tok);
            if (syn != null && PRESERVE_TOKEN.contains(tok)
                    && !syn.equals(tok)) {
                sb.append(stem(tok)).append(' ')
                        .append(stem(syn)).append(' ');
            } else {
                sb.append(stem(syn != null ? syn : tok)).append(' ');
            }
        }
        return sb.toString().trim();
    }

    /** Stemming leve: junta gastou/gastei/gastos/gastar, viajar/viagem etc. */
    static final String[] STEM_PREFIXES = {"gast", "entr", "receb", "guard",
            "economiz", "sobr", "venc", "pag", "compar", "falt", "lanc",
            "compr", "torr", "ajud", "cri", "mud", "troc", "viaj", "lembr",
            "esquec", "planej", "sonh", "anot", "avis", "junt", "ganh",
            "vend", "realiz", "organiz", "cort", "reduz", "aument",
            "melhor", "pior"};

    static String stem(String w) {
        for (String p : STEM_PREFIXES) if (w.startsWith(p)) return p;
        if (w.length() > 4 && w.endsWith("s")) w = w.substring(0, w.length() - 1);
        return w;
    }

    // ---------- v15: ofertas do assistente executam na confirmação ----------
    // Lógica pura (testável no harness): detecta a oferta embutida na
    // resposta do assistente e reconhece a confirmação curta do usuário.
    // Atenção: normalize() aplica stemming (criar->cri, pagar->pag,
    // economizar->economiz, lançado->lanc), então os padrões abaixo já
    // estão na forma normalizada.
    public static OfferKind detectOffer(String answer) {
        if (answer == null) return null;
        String a = normalize(answer);
        if (a.contains("quer que eu cri a caixinha")
                || a.contains("apague da memoria")) return null;
        if (a.contains("monte um plano") || a.contains("montar um plano")
                || a.contains("fazer ele ficar mais tempo")
                || a.contains("economiz de verdade")) return OfferKind.PLANO_SEGURAR;
        if (a.contains("monte esse ritmo")) return OfferKind.RITMO_PLANO;
        if (a.contains("detalhe ou prefere ver o resumo")) return OfferKind.DETALHE_FIXOS;
        if (a.contains("veja onde o dinheiro foi")) return OfferKind.ONDE_FOI;
        if (a.contains("resuma o que ja tem")
                || a.contains("ver como esta o mes")) return OfferKind.RESUMO_MES;
        if (a.contains("quer retomar de onde paramo")) return OfferKind.RETOMAR_PLANO;
        if (a.contains("marque quando pag")) return OfferKind.LEMBRETE_PAGAR;
        if (a.contains("quer que eu detalhe")) return OfferKind.DETALHE_CATEGORIA;
        if (a.contains("experimenta perguntar")) return OfferKind.SUGESTOES;
        return null;
    }

    public static boolean isConfirmation(String norm) {
        String t = norm == null ? "" : norm.trim();
        if (t.contains("nao")) return false;
        if (t.isEmpty() || t.split("\\s+").length > 4) return false;
        return t.equals("sim") || t.equals("pode") || t.equals("manda") || t.equals("bora")
                || t.equals("quero") || t.equals("vai") || t.equals("isso") || t.equals("ok")
                || t.equals("beleza") || t.equals("fechado") || t.equals("claro")
                || t.equals("com certeza") || t.equals("por favor") || t.equals("detalha")
                || t.equals("detalhe") || t.equals("resumo") || t.equals("pode sim")
                || t.equals("sim pode") || t.equals("manda ai") || t.equals("quero sim")
                || t.startsWith("sim ") || t.startsWith("pode ");
    }

    // ---------------- modelo carregado do asset ----------------
    public int trainingExamples = 0;
    public int intentCount = 0;
    public boolean modelLoaded = false;

    // tokenizer BPE (vocabulário/merges vindos do asset)
    public int tokenizerVocabSize = 0;
    public int mergeCount = 0;
    String[] bpeVocab = new String[0];                 // id -> token
    Map<String, Integer> bpeTokenId = new HashMap<String, Integer>();
    Map<String, Integer> bpeRanks = new HashMap<String, Integer>(); // "a\u0001b" -> rank
    final Map<String, String[]> bpeCache = new HashMap<String, String[]>();

    // embeddings semânticos dos tokens BPE + centroides por intenção
    public int embeddingDim = 0;
    public double ensembleBeta = 0;
    float[][] tokenEmbeddings = new float[0][]; // por id BPE, normalizados
    float[] tokenWeights = new float[0];        // idf do subword (média ponderada)
    float[][] intentCentroids = new float[0][]; // por intenção, normalizados

    String[] intentNames = new String[0];
    IntentKind[] intentKinds = new IntentKind[0];
    float[] bias = new float[0];
    Map<String, Integer> vocab = new HashMap<String, Integer>();
    float[] idf = new float[0];
    int[][] invIntent = new int[0][];     // por feature: intenções com peso
    float[][] invWeight = new float[0][]; // pesos correspondentes

    /** Construtor principal: carrega "model/bolso_model.bin" dos assets. */
    public AssistantBrain(android.content.res.AssetManager assets) {
        InputStream in = null;
        try {
            in = assets.open("model/bolso_model.bin");
            load(in);
        } catch (Exception e) {
            modelLoaded = false; // fallback seguro, sem crash
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
        }
    }

    /** Mesmo carregamento a partir de um stream (testes/harness). */
    public AssistantBrain(InputStream in) {
        try {
            load(in);
        } catch (Exception e) {
            modelLoaded = false;
        }
    }

    /** Sem asset: só conversa social direta (compatibilidade/fallback). */
    public AssistantBrain() {
        modelLoaded = false;
    }

    void load(InputStream rawIn) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(rawIn));
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (magic[0] != 'B' || magic[1] != 'L' || magic[2] != 'S' || magic[3] != 'O')
            throw new IOException("magic inválido");
        int version = in.readUnsignedByte();
        if (version != 3) throw new IOException("versão desconhecida: " + version);
        trainingExamples = in.readInt();
        intentCount = in.readUnsignedShort();
        int vocabSize = in.readInt();
        tokenizerVocabSize = in.readInt();
        mergeCount = in.readInt();
        embeddingDim = in.readUnsignedShort();
        ensembleBeta = in.readFloat();
        if (vocabSize <= 0 || vocabSize > 2000000 || intentCount <= 0 || intentCount > 512
                || tokenizerVocabSize <= 0 || tokenizerVocabSize > 200000
                || mergeCount < 0 || mergeCount > 200000
                || embeddingDim <= 0 || embeddingDim > 1024)
            throw new IOException("cabeçalho implausível");
        bpeVocab = new String[tokenizerVocabSize];
        bpeTokenId = new HashMap<String, Integer>(tokenizerVocabSize * 2);
        for (int i = 0; i < tokenizerVocabSize; i++) {
            bpeVocab[i] = readUtf(in);
            bpeTokenId.put(bpeVocab[i], i);
        }
        bpeRanks = new HashMap<String, Integer>(mergeCount * 2 + 16);
        for (int i = 0; i < mergeCount; i++) {
            int a = in.readUnsignedShort();
            int b = in.readUnsignedShort();
            if (a >= tokenizerVocabSize || b >= tokenizerVocabSize)
                throw new IOException("merge fora do vocabulário BPE");
            bpeRanks.put(bpeVocab[a] + "\u0001" + bpeVocab[b], i);
        }
        tokenEmbeddings = new float[tokenizerVocabSize][];
        tokenWeights = new float[tokenizerVocabSize];
        for (int i = 0; i < tokenizerVocabSize; i++) {
            float scale = in.readFloat();
            tokenWeights[i] = in.readShort() / 1000f;
            float[] row = new float[embeddingDim];
            double norm = 0;
            for (int d = 0; d < embeddingDim; d++) {
                row[d] = in.readByte() * scale;
                norm += (double) row[d] * row[d];
            }
            norm = Math.sqrt(norm);
            if (norm > 0) for (int d = 0; d < embeddingDim; d++) row[d] /= norm;
            tokenEmbeddings[i] = row;
        }
        vocab = new HashMap<String, Integer>(vocabSize * 2);
        idf = new float[vocabSize];
        for (int i = 0; i < vocabSize; i++) {
            String feat = readUtf(in);
            idf[i] = in.readShort() / 1000f;
            vocab.put(feat, i);
        }
        intentNames = new String[intentCount];
        intentKinds = new IntentKind[intentCount];
        bias = new float[intentCount];
        // entradas por intenção, depois monta o índice invertido
        int[][] entryFeat = new int[intentCount][];
        float[][] entryWeight = new float[intentCount][];
        int[] invCount = new int[vocabSize];
        for (int c = 0; c < intentCount; c++) {
            intentNames[c] = readUtf(in);
            intentKinds[c] = IntentKind.fromKey(intentNames[c]);
            bias[c] = in.readFloat();
            float scale = in.readFloat();
            int n = in.readInt();
            if (n < 0 || n > vocabSize) throw new IOException("entradas implausíveis");
            entryFeat[c] = new int[n];
            entryWeight[c] = new float[n];
            int fid = 0;
            for (int i = 0; i < n; i++) {
                fid += readVarint(in);
                if (fid < 0 || fid >= vocabSize) throw new IOException("feature fora do vocab");
                entryFeat[c][i] = fid;
                entryWeight[c][i] = in.readShort() * scale;
                invCount[fid]++;
            }
            float cscale = in.readFloat();
            float[] cent = new float[embeddingDim];
            double cnorm = 0;
            for (int d = 0; d < embeddingDim; d++) {
                cent[d] = in.readByte() * cscale;
                cnorm += (double) cent[d] * cent[d];
            }
            cnorm = Math.sqrt(cnorm);
            if (cnorm > 0) for (int d = 0; d < embeddingDim; d++) cent[d] /= cnorm;
            if (intentCentroids.length != intentCount)
                intentCentroids = new float[intentCount][];
            intentCentroids[c] = cent;
        }
        invIntent = new int[vocabSize][];
        invWeight = new float[vocabSize][];
        for (int i = 0; i < vocabSize; i++) {
            invIntent[i] = new int[invCount[i]];
            invWeight[i] = new float[invCount[i]];
        }
        int[] pos = new int[vocabSize];
        for (int c = 0; c < intentCount; c++) {
            for (int i = 0; i < entryFeat[c].length; i++) {
                int fid = entryFeat[c][i];
                int p = pos[fid]++;
                invIntent[fid][p] = c;
                invWeight[fid][p] = entryWeight[c][i];
            }
        }
        modelLoaded = true;
    }

    static String readUtf(DataInputStream in) throws IOException {
        int len = in.readUnsignedShort();
        byte[] b = new byte[len];
        in.readFully(b);
        return new String(b, "UTF-8");
    }

    static int readVarint(DataInputStream in) throws IOException {
        int result = 0, shift = 0;
        while (true) {
            int b = in.readUnsignedByte();
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return result;
            shift += 7;
            if (shift > 28) throw new IOException("varint longo demais");
        }
    }

    // ---------------- tokenizer BPE ----------------
    /** Tokeniza a mensagem: normalização -> BPE por palavra, com <bos>/<eos>.
     *  Retorna os tokens (subwords; "</w>" marca fim de palavra). */
    public List<String> tokenize(String text) {
        List<String> out = new ArrayList<String>();
        out.add("<bos>");
        String norm = normalize(text);
        if (!norm.isEmpty()) {
            for (String word : norm.split("\\s+")) {
                for (String sub : encodeWord(word)) out.add(sub);
            }
        }
        out.add("<eos>");
        return out;
    }

    /** Mesma tokenização, como ids estáveis do vocabulário BPE do asset. */
    public int[] encode(String text) {
        List<String> tokens = tokenize(text);
        int[] ids = new int[tokens.size()];
        for (int i = 0; i < tokens.size(); i++) {
            Integer id = bpeTokenId.get(tokens.get(i));
            ids[i] = id != null ? id : 1; // <unk>
        }
        return ids;
    }

    /** Vetor semântico normalizado do texto: média ponderada (idf do
     *  subword) dos embeddings dos tokens BPE. Sem modelo carregado,
     *  retorna vetor vazio (seguro p/ quem chama). */
    public float[] embed(String text) {
        if (!modelLoaded || embeddingDim == 0) return new float[0];
        float[] acc = new float[embeddingDim];
        String norm = normalize(text);
        if (norm.isEmpty()) return acc;
        for (String word : norm.split("\\s+")) {
            for (String sub : encodeWord(word)) {
                Integer tid = bpeTokenId.get(sub);
                int id = tid != null ? tid : 1;
                float w = tokenWeights[id];
                float[] row = tokenEmbeddings[id];
                for (int d = 0; d < embeddingDim; d++) acc[d] += w * row[d];
            }
        }
        double normLen = 0;
        for (float v : acc) normLen += (double) v * v;
        normLen = Math.sqrt(normLen);
        if (normLen > 0) for (int d = 0; d < embeddingDim; d++) acc[d] /= normLen;
        return acc;
    }

    /** Cosseno entre dois vetores (0 se vazios/incompatíveis). */
    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length)
            return 0;
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            na += (double) a[i] * a[i];
            nb += (double) b[i] * b[i];
        }
        if (na == 0 || nb == 0) return 0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    /** BPE de uma palavra normalizada: aplica merges do menor rank p/ o maior. */
    String[] encodeWord(String word) {
        String[] cached = bpeCache.get(word);
        if (cached != null) return cached;
        List<String> syms = new ArrayList<String>();
        for (int i = 0; i < word.length(); i++) {
            String c = word.substring(i, i + 1);
            syms.add(bpeTokenId.containsKey(c) ? c : "<unk>");
        }
        syms.add("</w>");
        while (syms.size() > 1) {
            int bestRank = Integer.MAX_VALUE;
            int bestPos = -1;
            for (int i = 0; i + 1 < syms.size(); i++) {
                Integer rank = bpeRanks.get(syms.get(i) + "\u0001" + syms.get(i + 1));
                if (rank != null && rank < bestRank) {
                    bestRank = rank;
                    bestPos = i;
                }
            }
            if (bestPos < 0) break;
            String a = syms.get(bestPos), b = syms.get(bestPos + 1);
            List<String> merged = new ArrayList<String>();
            for (int i = 0; i < syms.size();) {
                if (i + 1 < syms.size() && syms.get(i).equals(a) && syms.get(i + 1).equals(b)) {
                    merged.add(a + b);
                    i += 2;
                } else {
                    merged.add(syms.get(i));
                    i++;
                }
            }
            syms = merged;
        }
        String[] result = syms.toArray(new String[0]);
        if (bpeCache.size() < 20000) bpeCache.put(word, result);
        return result;
    }

    // ---------------- classificação ----------------
    static final java.util.Set<String> SOCIAL = new java.util.HashSet<String>(
            java.util.Arrays.asList("oi", "ola", "opa", "salve", "e ai", "fala tu",
                    "fala ai", "hey", "oi oi", "voltei", "cheguei", "bom dia",
                    "boa tarde", "boa noite", "tchau", "valeu", "obrigado",
                    "sim", "nao", "beleza", "entendi", "continua", "aham", "uhum",
                    "oi bolso", "e ai bolso", "bom dia bolso", "boa tarde bolso",
                    "boa noite bolso", "fala bolso", "oie", "eai", "xau"));

    public Result classify(String question) {
        String normQ = normalize(question);
        // conversa curta social nunca cai no fallback: reconhecimento direto
        // (o centroide dilui frases de uma palavra; e funciona sem o asset)
        IntentKind social = socialIntent(normQ);
        if (social != IntentKind.UNKNOWN) {
            Result r = new Result();
            r.setIntent(social, social.key);
            r.confidence = 0.95;
            r.setSecond(IntentKind.AJUDA, IntentKind.AJUDA.key);
            r.secondConfidence = 0.10;
            return r;
        }
        Result r = new Result();
        r.confidence = 0;
        r.secondConfidence = 0;
        if (!modelLoaded || normQ.isEmpty()) return r;

        // vetor da frase: TF-IDF esparso normalizado (idf já tem o peso do tipo)
        String[] toks = normQ.split("\\s+");
        HashMap<Integer, Float> x = new HashMap<Integer, Float>();
        for (int i = 0; i < toks.length; i++) {
            addFeature(x, "w:" + toks[i]);
            if (i + 1 < toks.length) addFeature(x, "w:" + toks[i] + "_" + toks[i + 1]);
            String[] subs = encodeWord(toks[i]); // tokens BPE da palavra
            for (int j = 0; j < subs.length; j++) {
                addFeature(x, "s:" + subs[j]);
                if (j + 1 < subs.length) addFeature(x, "s:" + subs[j] + "_" + subs[j + 1]);
            }
            String padded = "#" + toks[i] + "#"; // char 3-4g, robustez a typo
            for (int n = 3; n <= 4; n++) {
                for (int j = 0; j + n <= padded.length(); j++) {
                    addFeature(x, "c:" + padded.substring(j, j + n));
                }
            }
        }
        double norm = 0;
        for (float v : x.values()) norm += (double) v * v;
        norm = Math.sqrt(norm);
        if (norm == 0) return r;

        double[] scores = new double[intentCount];
        for (int c = 0; c < intentCount; c++) scores[c] = bias[c];
        for (Map.Entry<Integer, Float> e : x.entrySet()) {
            int fid = e.getKey();
            double xv = e.getValue() / norm;
            int[] intents = invIntent[fid];
            float[] weights = invWeight[fid];
            for (int i = 0; i < intents.length; i++) {
                scores[intents[i]] += xv * weights[i];
            }
        }
        if (ensembleBeta != 0 && intentCentroids.length == intentCount) {
            float[] docEmb = embed(question);
            for (int c = 0; c < intentCount; c++) {
                float[] cent = intentCentroids[c];
                double cos = 0;
                for (int d = 0; d < embeddingDim; d++) cos += docEmb[d] * cent[d];
                scores[c] += ensembleBeta * cos;
            }
        }
        // calibração: os scores brutos do híbrido ficam ~0,05-0,20 em frases
        // certas; multiplica p/ a escala de confiança que o app já usa
        // (fallback < 0,10; continuação < 0,30/0,42), sem mudar o ranking.
        for (int c = 0; c < intentCount; c++) scores[c] *= 4.0;
        // v13: aprendizado pessoal local (correções/confirmações do usuário)
        if (!personalCentroids.isEmpty()) {
            float[] docEmb = embed(question);
            for (Map.Entry<IntentKind, float[]> e : personalCentroids.entrySet()) {
                double cos = cosine(docEmb, e.getValue());
                if (cos <= 0) continue;
                Integer cnt = personalCounts.get(e.getKey());
                double strength = 0.12 * Math.min(1.0, (cnt == null ? 1 : cnt) / 3.0);
                for (int c = 0; c < intentCount; c++) {
                    if (intentKinds[c] == e.getKey()) {
                        scores[c] += strength * cos;
                        break;
                    }
                }
            }
        }
        for (int c = 0; c < intentCount; c++) {
            double dot = scores[c];
            if (r.intentName.isEmpty() || dot > r.confidence) {
                r.setThird(r.secondIntent, r.secondIntentName);
                r.thirdConfidence = r.secondConfidence;
                r.setSecond(r.intent, r.intentName);
                r.secondConfidence = r.confidence;
                r.setIntent(intentKinds[c], intentNames[c]);
                r.confidence = dot;
            } else if (dot > r.secondConfidence) {
                r.setThird(r.secondIntent, r.secondIntentName);
                r.thirdConfidence = r.secondConfidence;
                r.setSecond(intentKinds[c], intentNames[c]);
                r.secondConfidence = dot;
            } else if (dot > r.thirdConfidence) {
                r.setThird(intentKinds[c], intentNames[c]);
                r.thirdConfidence = dot;
            }
        }
        // calibração rodada 3 (estresse 1.403 casos): confiança =
        // sigmoid(12*score + 12*margem - 2,14); AUC ~0,98 separando
        // acertos de erros/fora-do-domínio. Escala estável p/ os limiares do app.
        double top = r.confidence, second = r.secondConfidence, third = r.thirdConfidence;
        r.confidence = 1.0 / (1.0 + Math.exp(-(12 * top + 12 * (top - second) - 2.14)));
        r.secondConfidence = 1.0 / (1.0 + Math.exp(-(12 * second - 2.14)));
        r.thirdConfidence = 1.0 / (1.0 + Math.exp(-(12 * third - 2.14)));
        return r;
    }

    // ---------------- aprendizado pessoal (v13, só no aparelho) ----------------
    // Centroide de embedding por intenção, ajustado quando o usuário corrige
    // ou confirma uma interpretação. Persistido pelo app (serializePersonal),
    // sem internet e sem tocar no modelo base. Resetável no perfil.
    final Map<IntentKind, float[]> personalCentroids = new HashMap<IntentKind, float[]>();
    final Map<IntentKind, Integer> personalCounts = new HashMap<IntentKind, Integer>();

    public void learnPersonal(String text, IntentKind intent) {
        if (!modelLoaded || text == null || intent == null || intent == IntentKind.UNKNOWN) return;
        float[] v = embed(text);
        if (v.length == 0) return;
        float[] cur = personalCentroids.get(intent);
        int cnt = personalCounts.containsKey(intent) ? personalCounts.get(intent) : 0;
        if (cur == null || cur.length != v.length) {
            personalCentroids.put(intent, v.clone());
        } else {
            double w = 1.0 / (cnt + 1);
            double norm = 0;
            for (int i = 0; i < cur.length; i++) {
                cur[i] = (float) (cur[i] * (1 - w) + v[i] * w);
                norm += (double) cur[i] * cur[i];
            }
            norm = Math.sqrt(norm);
            if (norm > 0) for (int i = 0; i < cur.length; i++) cur[i] /= norm;
        }
        personalCounts.put(intent, cnt + 1);
    }

    public int personalExampleCount() {
        int total = 0;
        for (int c : personalCounts.values()) total += c;
        return total;
    }

    public void resetPersonal() {
        personalCentroids.clear();
        personalCounts.clear();
    }

    /** Formato: intent|count|v0,v1,...;intent|count|... (floats 4 casas). */
    public String serializePersonal() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<IntentKind, float[]> e : personalCentroids.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey().key).append('|')
                    .append(personalCounts.containsKey(e.getKey())
                            ? personalCounts.get(e.getKey()) : 1).append('|');
            float[] v = e.getValue();
            for (int i = 0; i < v.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(String.format(Locale.US, "%.4f", v[i]));
            }
        }
        return sb.toString();
    }

    public void restorePersonal(String data) {
        resetPersonal();
        if (data == null || data.isEmpty()) return;
        try {
            for (String part : data.split(";")) {
                String[] fields = part.split("\\|");
                if (fields.length != 3) continue;
                String[] nums = fields[2].split(",");
                float[] v = new float[nums.length];
                for (int i = 0; i < nums.length; i++) v[i] = Float.parseFloat(nums[i]);
                IntentKind kind = IntentKind.fromKey(fields[0]);
                if (kind == IntentKind.UNKNOWN) continue;
                personalCentroids.put(kind, v);
                personalCounts.put(kind, Integer.parseInt(fields[1]));
            }
        } catch (Exception ignored) {
            resetPersonal();
        }
    }

    void addFeature(HashMap<Integer, Float> x, String feat) {
        Integer fid = vocab.get(feat);
        if (fid == null) return;
        Float cur = x.get(fid);
        x.put(fid, (cur == null ? 0f : cur) + idf[fid]);
    }

    static IntentKind socialIntent(String normQ) {
        if (!SOCIAL.contains(normQ)) return IntentKind.UNKNOWN;
        if (normQ.equals("tchau") || normQ.equals("xau")) return IntentKind.DESPEDIDA;
        if (normQ.equals("valeu") || normQ.equals("obrigado")) return IntentKind.AGRADECIMENTO;
        if (normQ.equals("nao")) return IntentKind.NEGACAO;
        if (normQ.equals("sim") || normQ.equals("beleza") || normQ.equals("entendi")
                || normQ.equals("continua") || normQ.equals("aham") || normQ.equals("uhum"))
            return IntentKind.CONFIRMACAO;
        return IntentKind.SAUDACAO;
    }

    // ---------------- extração de entidades ----------------
    static final String[][] CATEGORY_KEYS = {
            {"Salário/Freela", "salario", "freela", "trampo", "trabalho"},
            {"Mercado", "mercado", "supermercado", "feira", "comida", "rango"},
            {"Transporte", "transporte", "onibus", "gasolina", "uber", "combustivel", "passagem", "carro"},
            {"Moradia", "moradia", "aluguel", "condominio", "casa"},
            {"Contas", "contas", "conta", "luz", "agua", "internet", "celular", "boleto", "telefone"},
            {"Lazer", "lazer", "cinema", "bar", "festa", "jogo", "passeio"},
            {"Saúde", "saude", "remedio", "farmacia", "medico", "dentista"},
            {"Outros", "outros"},
    };
    static final String[] MONTH_NAMES = {"janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};
    static final String[] MONTH_LABEL = {"janeiro", "fevereiro", "março", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};
    static final String[] DESTINATIONS = {"jamaica", "rio de janeiro", "sao paulo",
            "salvador", "fortaleza", "natal", "recife", "maceio", "porto seguro",
            "gramado", "foz do iguacu", "paris", "lisboa", "orlando", "miami",
            "cancun", "buenos aires", "santiago", "bariloche", "ilha grande",
            "arraial do cabo", "jericoacoara", "fernando de noronha", "curitiba",
            "belo horizonte", "vitoria", "guarapari", "maragogi", "pipa",
            "bonito", "europa", "portugal", "espanha", "italia", "japao",
            "estados unidos", "argentina", "chile", "uruguai", "mexico",
            "caribe", "bahia", "ceara", "pernambuco", "florianopolis",
            "joao pessoa", "aracaju", "belem", "manaus", "linhares", "praia"};
    static final String[] TARGET_OBJECTS = {"moto", "carro", "celular", "notebook",
            "computador", "bicicleta", "tv", "geladeira", "sofa", "violao",
            "camera", "playstation", "xbox", "ar condicionado",
            "maquina de lavar", "fogao", "iphone", "tenis", "relogio",
            "drone", "tablet", "monitor", "freezer", "microondas", "cama"};

    public Entities extract(String question, List<String> profileNames,
                            List<String> boxNames, List<String> fixedNames) {
        Entities e = new Entities();
        if (question == null) return e;
        String raw = question.toLowerCase(new Locale("pt", "BR"));
        String plain = " " + stripAccents(raw).replaceAll("[^a-z0-9/ ]", " ")
                .replaceAll("\\s+", " ").trim() + " ";
        String norm = " " + normalize(question) + " ";

        e.moneyCents = extractMoney(raw, plain);
        extractPeriod(e, norm, plain);
        extractDate(e, plain);

        for (String[] cat : CATEGORY_KEYS) {
            for (int i = 1; i < cat.length; i++) {
                if (norm.contains(" " + stem(cat[i]) + " ") || norm.contains(" " + cat[i] + " ")) {
                    if (!e.categories.contains(cat[0])) { e.categories.add(cat[0]); e.categoryKinds.add(CategoryKind.fromKey(cat[0])); }
                    break;
                }
            }
        }
        e.person = matchName(norm, profileNames);
        e.box = matchName(norm, boxNames);
        e.fixed = matchName(norm, fixedNames);
        e.destination = matchList(plain, DESTINATIONS);
        e.targetObject = matchList(plain, TARGET_OBJECTS);
        return e;
    }

    static String stripAccents(String s) {
        return MARKS_PATTERN.matcher(
                Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("");
    }

    static String matchList(String plainPadded, String[] options) {
        String best = null;
        for (String opt : options) {
            if (plainPadded.contains(" " + opt + " ")
                    && (best == null || opt.length() > best.length())) best = opt;
        }
        return best;
    }

    static String matchName(String normalizedPadded, List<String> names) {
        if (names == null) return null;
        String best = null;
        for (String name : names) {
            String n = normalize(name);
            if (!n.isEmpty() && normalizedPadded.contains(" " + n + " ")) {
                if (best == null || n.length() > normalize(best).length()) best = name;
            }
        }
        return best;
    }

    // ---- período (valores existentes; não inventar novos aqui) ----
    static void extractPeriod(Entities e, String norm, String plain) {
        if (norm.contains(" semana retrasada ")) e.period = PeriodKind.SEMANA_RETRASADA;
        else if (norm.contains(" mes retrasado ")) e.period = PeriodKind.MES_RETRASADO;
        else if (norm.contains(" 7 dias ") || norm.contains(" sete dias ")) e.period = PeriodKind.DIAS_7;
        else if (norm.contains(" 15 dias ") || norm.contains(" quinze dias ")) e.period = PeriodKind.DIAS_15;
        else if (norm.contains(" 60 dias ") || norm.contains(" sessenta dias ")) e.period = PeriodKind.DIAS_60;
        else if (norm.contains(" 90 dias ") || norm.contains(" noventa dias ")) e.period = PeriodKind.DIAS_90;
        else if (norm.contains(" 365 dias ")) e.period = PeriodKind.DIAS_365;
        else if (norm.contains(" ontem ")) e.period = PeriodKind.ONTEM;
        else if (norm.contains(" hoje ")) e.period = PeriodKind.HOJE;
        else if (norm.contains(" semana passada ") || norm.contains(" ultima semana ")) e.period = PeriodKind.SEMANA_PASSADA;
        else if (norm.contains(" essa semana ") || norm.contains(" nesta semana ")) e.period = PeriodKind.SEMANA;
        else if (norm.contains(" mes passado ") || norm.contains(" mes anterior ")) e.period = PeriodKind.MES_PASSADO;
        else if (norm.contains(" 30 dias ") || norm.contains(" trinta dias ")) e.period = PeriodKind.DIAS_30;
        else if (norm.contains(" ano passado ")) e.period = PeriodKind.ANO_PASSADO;
        else if (norm.contains(" esse ano ") || norm.contains(" este ano ")) e.period = PeriodKind.ANO;
        else {
            for (int i = 0; i < MONTH_NAMES.length; i++) {
                if (norm.contains(" " + MONTH_NAMES[i] + " ")) {
                    e.period = PeriodKind.MES_NOMEADO;
                    e.periodMonth = i + 1; // janeiro=1 ... dezembro=12
                    break;
                }
            }
            if (e.period == PeriodKind.NONE && (norm.contains(" esse mes ") || norm.contains(" este mes ")
                    || norm.contains(" no mes "))) e.period = PeriodKind.MES;
        }
    }

    // ---- valor: dígitos, "5 mil", "2k", "uns 500", por extenso ----
    static final Map<String, Long> NUMBER_WORDS = new HashMap<String, Long>();
    static {
        String[][] nums = {
                {"um", "1"}, {"uma", "1"}, {"dois", "2"}, {"duas", "2"},
                {"tres", "3"}, {"quatro", "4"}, {"cinco", "5"}, {"seis", "6"},
                {"sete", "7"}, {"oito", "8"}, {"nove", "9"}, {"dez", "10"},
                {"onze", "11"}, {"doze", "12"}, {"treze", "13"},
                {"quatorze", "14"}, {"quinze", "15"}, {"dezesseis", "16"},
                {"dezessete", "17"}, {"dezoito", "18"}, {"dezenove", "19"},
                {"vinte", "20"}, {"trinta", "30"}, {"quarenta", "40"},
                {"cinquenta", "50"}, {"sessenta", "60"}, {"setenta", "70"},
                {"oitenta", "80"}, {"noventa", "90"}, {"cem", "100"},
                {"cento", "100"}, {"duzentos", "200"}, {"duzentas", "200"},
                {"trezentos", "300"}, {"trezentas", "300"},
                {"quatrocentos", "400"}, {"quinhentos", "500"},
                {"quinhentas", "500"}, {"seiscentos", "600"},
                {"setecentos", "700"}, {"oitocentos", "800"},
                {"novecentos", "900"}};
        for (String[] p : nums) NUMBER_WORDS.put(p[0], Long.parseLong(p[1]));
    }

    static long extractMoney(String raw, String plain) {
        // 1) dígitos com multiplicador: 5 mil / 5,5 mil / 2k / 1.5k / 3 milhoes
        Matcher m = Pattern.compile(
                "(\\d+(?:[.,]\\d+)?)\\s*(milhoes|milhao|mil|k)\\b").matcher(plain);
        if (m.find()) {
            try {
                double v = Double.parseDouble(m.group(1).replace(",", "."));
                String mult = m.group(2);
                if (mult.startsWith("milh")) v *= 1000000;
                else v *= 1000;
                return Math.round(v * 100);
            } catch (Exception ignored) {}
        }
        // 2) por extenso: "cinco mil", "mil e quinhentos", "quinhentos reais"
        long byWords = moneyByWords(plain);
        if (byWords > 0) return byWords;
        // 3) dígitos puros: 1.250,00 / 150 reais / r$ 80 / uns 500
        m = Pattern.compile("(?:r\\$\\s*)?(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{2})?|\\d+(?:,\\d{1,2})?)\\s*(reais|real|conto|contos)?")
                .matcher(raw);
        while (m.find()) {
            String num = m.group(1);
            String before = raw.substring(Math.max(0, m.start() - 12), m.start());
            String after = raw.substring(m.end(), Math.min(raw.length(), m.end() + 12));
            // não confundir data/prazo com dinheiro: "dia 25", "daqui a 3 meses", "em 2027"
            if (before.trim().endsWith("dia")) continue;
            if (after.trim().startsWith("dias") || after.trim().startsWith("meses")
                    || after.trim().startsWith("anos") || after.trim().startsWith("semanas"))
                continue;
            boolean hasCurrency = before.contains("r$") || m.group(2) != null || num.contains(",");
            try {
                double v;
                if (num.contains(",")) v = Double.parseDouble(num.replace(".", "").replace(",", "."));
                else v = Double.parseDouble(num.replace(".", ""));
                if (!hasCurrency && v >= 2020 && v <= 2035
                        && (before.trim().endsWith("em") || before.contains("ano"))) continue;
                if (hasCurrency || v >= 20) return Math.round(v * 100);
            } catch (Exception ignored) {}
        }
        return -1;
    }

    /** "cinco mil e quinhentos", "mil e quinhentos reais", "duzentos conto".
     *  Só aceita com mil/milhão ou moeda explícita (evita "dia cinco"). */
    static long moneyByWords(String plain) {
        String[] toks = plain.trim().split("\\s+");
        for (int i = 0; i < toks.length; i++) {
            if (!NUMBER_WORDS.containsKey(toks[i]) && !toks[i].equals("mil")
                    && !toks[i].startsWith("milh")) continue;
            long total = 0, current = 0;
            boolean sawMultiplier = false, sawNumber = false;
            int j = i;
            for (; j < toks.length; j++) {
                String t = toks[j];
                if (NUMBER_WORDS.containsKey(t)) {
                    current += NUMBER_WORDS.get(t);
                    sawNumber = true;
                } else if (t.equals("e") && sawNumber) {
                    continue;
                } else if (t.equals("mil")) {
                    total += (current == 0 ? 1 : current) * 1000;
                    current = 0;
                    sawMultiplier = true;
                    sawNumber = true;
                } else if (t.equals("milhao") || t.equals("milhoes")) {
                    total += (current == 0 ? 1 : current) * 1000000;
                    current = 0;
                    sawMultiplier = true;
                    sawNumber = true;
                } else break;
            }
            long value = total + current;
            boolean currencyAfter = j < toks.length && (toks[j].equals("reais")
                    || toks[j].equals("real") || toks[j].equals("conto")
                    || toks[j].equals("contos"));
            if (sawNumber && value > 0 && (sawMultiplier || currencyAfter)) {
                return value * 100;
            }
            i = Math.max(i, j - 1);
        }
        return -1;
    }

    // ---- data citada: relativa, dia/mês, mês nomeado, marcos do ano ----
    static void extractDate(Entities e, String plain) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long today = cal.getTimeInMillis();

        Matcher m = Pattern.compile(
                "daqui a (\\d+|um|uma|dois|duas|tres|quatro|cinco|seis|sete|oito|nove|dez|doze) (dias|semanas|meses|anos)")
                .matcher(plain);
        if (m.find()) {
            long n = NUMBER_WORDS.containsKey(m.group(1))
                    ? NUMBER_WORDS.get(m.group(1)) : Long.parseLong(m.group(1));
            String unit = m.group(2);
            if (unit.equals("dias")) cal.add(Calendar.DAY_OF_MONTH, (int) n);
            else if (unit.equals("semanas")) cal.add(Calendar.DAY_OF_MONTH, (int) n * 7);
            else if (unit.equals("meses")) cal.add(Calendar.MONTH, (int) n);
            else cal.add(Calendar.YEAR, (int) n);
            e.dateTs = cal.getTimeInMillis();
            e.dateLabel = "daqui a " + n + " " + unit;
            return;
        }
        if (plain.contains(" depois de amanha ")) {
            cal.add(Calendar.DAY_OF_MONTH, 2);
            e.dateTs = cal.getTimeInMillis(); e.dateLabel = "depois de amanhã"; return;
        }
        if (plain.contains(" amanha ")) {
            cal.add(Calendar.DAY_OF_MONTH, 1);
            e.dateTs = cal.getTimeInMillis(); e.dateLabel = "amanhã"; return;
        }
        if (plain.contains(" semana que vem ")) {
            cal.add(Calendar.DAY_OF_MONTH, 7);
            e.dateTs = cal.getTimeInMillis(); e.dateLabel = "semana que vem"; return;
        }
        if (plain.contains(" mes que vem ")) {
            cal.add(Calendar.MONTH, 1);
            cal.set(Calendar.DAY_OF_MONTH, 1);
            e.dateTs = cal.getTimeInMillis();
            e.dateLabel = MONTH_LABEL[cal.get(Calendar.MONTH)] + " de " + cal.get(Calendar.YEAR);
            return;
        }
        if (plain.contains(" ano que vem ")) {
            // se também cita um mês, o mês do ano que vem vence abaixo
            boolean hasMonth = false;
            for (String mn : MONTH_NAMES) if (plain.contains(" " + mn + " ")) hasMonth = true;
            if (!hasMonth) {
                cal.add(Calendar.YEAR, 1);
                cal.set(Calendar.MONTH, 0);
                cal.set(Calendar.DAY_OF_MONTH, 1);
                e.dateTs = cal.getTimeInMillis();
                e.dateLabel = "ano que vem (" + cal.get(Calendar.YEAR) + ")";
                return;
            }
        }
        if (plain.contains(" natal ")) {
            setNext(cal, today, 11, 25);
            e.dateTs = cal.getTimeInMillis();
            e.dateLabel = "natal de " + cal.get(Calendar.YEAR);
            return;
        }
        if (plain.contains(" reveillon ") || plain.contains(" ano novo ")) {
            setNext(cal, today, 11, 31);
            e.dateTs = cal.getTimeInMillis();
            e.dateLabel = "réveillon de " + cal.get(Calendar.YEAR);
            return;
        }
        if (plain.contains(" fim do ano ")) {
            setNext(cal, today, 11, 31);
            e.dateTs = cal.getTimeInMillis();
            e.dateLabel = "fim de " + cal.get(Calendar.YEAR);
            return;
        }
        // DD/MM ou DD/MM/AAAA
        m = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b").matcher(plain);
        if (m.find()) {
            int day = Integer.parseInt(m.group(1));
            int month = Integer.parseInt(m.group(2)) - 1;
            if (day >= 1 && day <= 31 && month >= 0 && month <= 11) {
                if (m.group(3) != null) {
                    int year = Integer.parseInt(m.group(3));
                    if (year < 100) year += 2000;
                    cal.set(Calendar.YEAR, year);
                    cal.set(Calendar.MONTH, month);
                    cal.set(Calendar.DAY_OF_MONTH, day);
                } else {
                    setNext(cal, today, month, day);
                }
                e.dateTs = cal.getTimeInMillis();
                e.dateLabel = day + " de " + MONTH_LABEL[month] + " de " + cal.get(Calendar.YEAR);
                return;
            }
        }
        // dia DD de <mês>  |  em <mês> [do ano que vem]
        for (int i = 0; i < MONTH_NAMES.length; i++) {
            Matcher dm = Pattern.compile("dia (\\d{1,2}) de " + MONTH_NAMES[i] + "\\b").matcher(plain);
            if (dm.find()) {
                int day = Integer.parseInt(dm.group(1));
                if (plain.contains(" ano que vem ")) {
                    cal.add(Calendar.YEAR, 1);
                    cal.set(Calendar.MONTH, i);
                    cal.set(Calendar.DAY_OF_MONTH, Math.min(day, 28));
                } else {
                    setNext(cal, today, i, Math.min(day, 28));
                }
                e.dateTs = cal.getTimeInMillis();
                e.dateLabel = day + " de " + MONTH_LABEL[i] + " de " + cal.get(Calendar.YEAR);
                return;
            }
        }
        for (int i = 0; i < MONTH_NAMES.length; i++) {
            if (plain.contains(" " + MONTH_NAMES[i] + " ")
                    && (plain.contains(" em " + MONTH_NAMES[i] + " ")
                        || plain.contains(" pra " + MONTH_NAMES[i] + " ")
                        || plain.contains(" para " + MONTH_NAMES[i] + " ")
                        || plain.contains(" de " + MONTH_NAMES[i] + " "))) {
                if (plain.contains(" ano que vem ")) {
                    cal.add(Calendar.YEAR, 1);
                    cal.set(Calendar.MONTH, i);
                    cal.set(Calendar.DAY_OF_MONTH, 1);
                } else {
                    setNext(cal, today, i, 1);
                }
                e.dateTs = cal.getTimeInMillis();
                e.dateLabel = MONTH_LABEL[i] + " de " + cal.get(Calendar.YEAR);
                return;
            }
        }
        // dia DD (próxima ocorrência) — útil p/ lembrete/fixo
        m = Pattern.compile("\\bdia (\\d{1,2})\\b").matcher(plain);
        if (m.find()) {
            int day = Integer.parseInt(m.group(1));
            if (day >= 1 && day <= 31) {
                cal.set(Calendar.DAY_OF_MONTH, Math.min(day, 28));
                if (cal.getTimeInMillis() < today) cal.add(Calendar.MONTH, 1);
                e.dateTs = cal.getTimeInMillis();
                e.dateLabel = "dia " + day + " de " + MONTH_LABEL[cal.get(Calendar.MONTH)];
            }
        }
    }

    /** Ajusta cal para a próxima ocorrência de mês/dia (hoje ou futuro). */
    static void setNext(Calendar cal, long today, int month, int day) {
        cal.set(Calendar.MONTH, month);
        cal.set(Calendar.DAY_OF_MONTH, day);
        if (cal.getTimeInMillis() < today) cal.add(Calendar.YEAR, 1);
    }
}
