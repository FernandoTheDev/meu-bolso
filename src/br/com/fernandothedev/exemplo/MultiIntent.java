package br.com.fernandothedev.exemplo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Múltiplas intenções numa mensagem só (1.6.0).
 *
 * Antes, uma mensagem como "quanto gastei esse mês e qual minha maior
 * categoria?" era classificada inteira por um cérebro só: ele escolhia
 * uma intenção e ignorava o resto. Aqui a mensagem é segmentada em
 * partes por conectores ("e", "também", vírgula, ponto, "depois",
 * perguntas encadeadas) e cada parte volta para o caminho normal do
 * assistente, que já sabe classificar, resolver entidade e responder
 * com número dos dados. Esta classe é lógica pura, testável na JVM.
 */
public class MultiIntent {

    public static final int MAX_PARTS = 5;

    public static class Segmentation {
        public final List<String> parts = new ArrayList<String>();
        public boolean truncated = false;
    }

    // Começos que indicam uma intenção nova depois de conector/vírgula.
    // Sem isso, "mercado e padaria" viraria duas intenções falsas.
    static final String[] STARTERS = {
        "quanto", "quantos", "quantas", "qual", "quais", "quem", "quando",
        "onde", "como", "porque", "por que", "o que", "que dia", "me fala",
        "me diz", "me mostra", "me lembra", "me conta", "me ajuda",
        "mostra", "fala", "diz", "lista", "listar", "adiciona", "adicionar",
        "lanca", "lancar", "registra", "anota", "gastei", "recebi",
        "paguei", "guarda", "guardar", "tira", "retirar", "cria", "criar",
        "lembra", "esquece", "apaga", "calcula", "calcular", "divide",
        "oi", "ola", "bom dia", "boa tarde", "boa noite", "valeu",
        "obrigado", "obrigada", "to triste", "estou triste", "to cansado",
        "estou cansado", "posso", "da pra", "vale a pena", "tenho",
        "sobrou", "entrou", "saiu", "falta", "faltam"
    };

    // Continuações curtas que reaproveitam a pergunta anterior:
    // "quanto gastei hoje e ontem?", "quem gastou mais e a Rayssa?"
    static final String[] CONTINUATIONS = {
        "ontem", "hoje", "amanha", "essa semana", "semana passada",
        "esse mes", "mes passado", "esse ano", "ano passado", "agora"
    };

    static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(new Locale("pt", "BR")),
                Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    static boolean startsWithAny(String norm, String[] prefixes) {
        for (String p : prefixes) {
            if (norm.equals(p) || norm.startsWith(p + " ")) return true;
        }
        return false;
    }

    /** A parte parece o começo de uma intenção própria? */
    public static boolean looksIntentful(String part) {
        String n = norm(part);
        if (n.isEmpty()) return false;
        if (startsWithAny(n, STARTERS)) return true;
        // pergunta com verbo financeiro em qualquer posição curta
        if (n.split(" ").length <= 8 && (n.contains("gast") || n.contains("saldo")
                || n.contains("sobr") || n.contains("meta") || n.contains("caixinha")
                || n.contains("orcamento") || n.contains("fatura")
                || n.contains("assinatura") || n.contains("categoria"))) return true;
        return false;
    }

    public static boolean isContinuation(String part) {
        String n = norm(part);
        if (startsWithAny(n, CONTINUATIONS)) return true;
        // "a Rayssa", "o Fernando": artigo + nome, parte bem curta
        String[] toks = n.split(" ");
        return toks.length == 2 && (toks[0].equals("a") || toks[0].equals("o"))
                && toks[1].length() >= 3;
    }

    /**
     * Expande continuação curta usando a parte anterior como molde:
     * ("quanto gastei hoje", "ontem") -> "quanto gastei ontem";
     * ("quem gastou mais", "a Rayssa") -> "quem gastou mais a Rayssa"
     * (o motor comparativo resolve a pessoa pelo nome citado).
     */
    public static String expandContinuation(String previous, String part) {
        String prevNorm = norm(previous);
        String partNorm = norm(part);
        for (String period : CONTINUATIONS) {
            if (partNorm.equals(period) || partNorm.startsWith(period + " ")) {
                for (String old : CONTINUATIONS) {
                    if (prevNorm.contains(old)) {
                        return previous.replaceAll("(?i)" + old.replace(" ", "\\s+"),
                                part.trim());
                    }
                }
                return previous + " " + part.trim();
            }
        }
        return previous + " " + part.trim();
    }

    /**
     * Segmenta a mensagem. Devolve 1 parte quando não há sinal seguro
     * de múltiplas intenções; quem chama decide pelo conteúdo.
     */
    public static Segmentation segment(String message) {
        Segmentation out = new Segmentation();
        if (message == null) return out;
        String msg = message.trim();
        if (msg.isEmpty()) return out;

        // protege decimal com vírgula: 1.691,64 não é separador
        String work = msg.replaceAll("(\\d),(\\d)", "$1\u0001$2");

        List<String> sentences = new ArrayList<String>();
        for (String s : work.split("[?!.\\n;]+")) {
            String t = s.trim().replaceFirst("(?i)^e\\s+", "");
            if (!t.isEmpty()) sentences.add(t);
        }
        if (sentences.isEmpty()) sentences.add(work);

        List<String> parts = new ArrayList<String>();
        for (String sentence : sentences) {
            splitConnectors(sentence, parts);
        }

        // junta parte não intencional curta com a anterior (ex.: lista
        // "mercado, padaria e farmácia" não vira intenção separada)
        List<String> merged = new ArrayList<String>();
        for (String p : parts) {
            String clean = p.replace('\u0001', ',').trim();
            if (clean.isEmpty()) continue;
            if (!merged.isEmpty() && !looksIntentful(clean)
                    && !isContinuation(clean)) {
                int last = merged.size() - 1;
                merged.set(last, merged.get(last) + ", " + clean);
            } else {
                merged.add(clean);
            }
        }
        if (merged.isEmpty()) merged.add(msg);

        if (merged.size() > MAX_PARTS) {
            out.truncated = true;
            StringBuilder rest = new StringBuilder();
            for (int i = MAX_PARTS - 1; i < merged.size(); i++) {
                if (rest.length() > 0) rest.append(", ");
                rest.append(merged.get(i));
            }
            merged = new ArrayList<String>(merged.subList(0, MAX_PARTS - 1));
            merged.add(rest.toString());
        }
        out.parts.addAll(merged);
        return out;
    }

    static void splitConnectors(String sentence, List<String> out) {
        // conectores fortes primeiro
        String[] strong = {" e tambem ", " tambem ", " alem disso ",
                " depois disso ", " depois ", " ai "};
        String work = " " + sentence + " ";
        // normaliza só para achar conector, cortando no texto original
        // pela posição correspondente é frágil com acento; em vez disso
        // corta por regex insensível a caso sobre as formas comuns.
        List<String> chunks = new ArrayList<String>();
        chunks.add(sentence);
        String[] regexes = {
            "(?i)\\s+e\\s+tamb[eé]m\\s+", "(?i)\\s+tamb[eé]m\\s+",
            "(?i)\\s+al[eé]m\\s+disso\\s*,?\\s*", "(?i)\\s+depois\\s+disso\\s*,?\\s*",
            "(?i)\\s+depois\\s+", "(?i)\\s+a[ií]\\s+"
        };
        for (String re : regexes) {
            List<String> next = new ArrayList<String>();
            for (String c : chunks) {
                for (String piece : c.split(re)) {
                    if (!piece.trim().isEmpty()) next.add(piece.trim());
                }
            }
            chunks = next;
        }
        // vírgula e " e " só cortam se o que vem depois começa intenção
        // ou continuação; senão é lista de coisas, não de intenções.
        for (String chunk : chunks) {
            splitCommaAndE(chunk, out);
        }
    }

    static void splitCommaAndE(String chunk, List<String> out) {
        String rest = chunk.trim();
        while (true) {
            int cut = -1;
            int cutLen = 0;
            // procura o primeiro corte válido: ", " ou " e "
            for (int i = 0; i < rest.length(); i++) {
                boolean comma = rest.charAt(i) == ',';
                boolean eConn = rest.startsWith(" e ", i)
                        || rest.startsWith(" E ", i);
                if (!comma && !eConn) continue;
                int after = comma ? i + 1 : i + 3;
                String tail = rest.substring(after).trim();
                String head = rest.substring(0, i).trim();
                if (head.split("\\s+").length < 2) continue;
                if (looksIntentful(tail) || isContinuation(tail)) {
                    cut = i;
                    cutLen = comma ? 1 : 3;
                    break;
                }
            }
            if (cut < 0) break;
            String head = rest.substring(0, cut).trim();
            if (!head.isEmpty()) out.add(head);
            rest = rest.substring(cut + cutLen).trim();
            // remove conector residual no começo da cauda
            rest = rest.replaceFirst("(?i)^e\\s+", "");
        }
        if (!rest.isEmpty()) out.add(rest);
    }

    /** Resposta única organizada, parte por parte, sem perder nenhuma. */
    public static String compose(List<String> answers, boolean truncated) {
        StringBuilder sb = new StringBuilder();
        sb.append("Peguei tudo, vamos por partes:");
        for (int i = 0; i < answers.size(); i++) {
            sb.append("\n").append(i + 1).append(". ").append(answers.get(i));
        }
        if (truncated) {
            sb.append("\nJuntei o finalzinho numa parte só pra não virar bagunça; "
                    + "se faltou alguma coisa, me manda o resto que eu respondo.");
        }
        return sb.toString();
    }
}
