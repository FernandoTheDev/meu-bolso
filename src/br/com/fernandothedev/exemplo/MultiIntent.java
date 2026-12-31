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
        "paguei", "ganhei", "comprei", "vendi", "guardei", "caiu",
        "guarda", "guardar", "tira", "retirar", "cria", "criar",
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
                        // reconstrói sobre a forma normalizada: o
                        // replace no texto cru não casava "esse mês"
                        // acentuado e repetia o período anterior
                        return prevNorm.replace(old, partNorm);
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
        if (msg.length() > 10000) {
            // teto de segurança: segmentação é quadrática no tamanho
            out.parts.add(msg.substring(0, 10000));
            out.truncated = true;
            return out;
        }

        // protege valor com milhar e decimal: 1.691,64, 2.000,00 e
        // 1.234.567,89 nunca quebram no ponto nem na vírgula (bug do
        // print: "Adiciona R$ 1.691,64..." virava R$ 691,64 porque o
        // ponto do milhar era lido como fim de frase).
        String work = msg.replaceAll("(\\d)\\.(\\d)", "$1\u0002$2")
                .replaceAll("(\\d),(\\d)", "$1\u0001$2");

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
            String clean = p.replace('\u0001', ',')
                    .replace('\u0002', '.').trim();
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
        // Vírgula não é o sinal principal (correção do Fernando):
        // frase sem vírgula pode ter várias intenções e frase com
        // vírgula pode ter uma só. Vírgula e " e " só cortam se o que
        // vem depois começa intenção e o que vem antes já é uma
        // intenção completa (não só introdução/pausa); depois, o
        // conteúdo corta mesmo sem vírgula nem conector.
        for (String chunk : chunks) {
            List<String> commaParts = new ArrayList<String>();
            splitCommaAndE(chunk, commaParts);
            for (String part : commaParts) splitByContent(part, out);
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
                // "me fala, por favor, quanto sobrou": a vírgula é só
                // pausa dentro da mesma intenção, não corta.
                if (headIsIntroOnly(head)) continue;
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


    /**
     * A parte antes da vírgula é só introdução ou cortesia ("me fala",
     * "me fala, por favor", "oi bibo")? Então a vírgula é pausa e a
     * intenção de verdade é o que vem depois, numa parte só.
     */
    static boolean headIsIntroOnly(String head) {
        String n = norm(head);
        String[] intros = {
            "me fala", "me diz", "me mostra", "me conta", "me ajuda",
            "fala", "diz", "mostra",
            "por favor", "me fala por favor", "me diz por favor",
            "me mostra por favor", "entao",
            "quero saber", "queria saber", "preciso saber"
        };
        for (String intro : intros) if (n.equals(intro)) return true;
        return false;
    }

    // Começos fortes de intenção nova, detectáveis pelo conteúdo mesmo
    // sem vírgula nem conector: palavra de pergunta ou verbo de comando.
    static final String[] CONTENT_STARTERS = {
        "me lembra", "me fala", "me diz", "me mostra", "me conta",
        "por que", "o que", "que dia", "da pra", "vale a pena",
        "quanto", "quantos", "quantas", "qual", "quais", "quem",
        "quando", "onde", "como", "porque", "posso",
        "adiciona", "adicionar", "guarda", "guardar", "lanca", "lancar",
        "registra", "anota", "cria", "criar", "apaga", "lembra",
        "esquece", "calcula", "calcular", "divide", "lista", "mostra",
        "tira", "retirar", "paga"
    };

    /**
     * Corta pelo conteúdo: "quanto gastei esse mês qual minha maior
     * categoria" e "adiciona 50 de mercado guarda 100 na caixinha
     * quanto ficou meu saldo" são multi-intenção sem vírgula nenhuma.
     * Só corta quando o trecho anterior já é uma intenção completa
     * (3+ palavras, intencional, não só introdução) e o seguinte
     * começa com pergunta/comando forte. Lista de coisas, aposto e
     * pergunta indireta ("me fala quanto sobrou") não cortam.
     */
    static void splitByContent(String chunk, List<String> out) {
        String rest = chunk.trim();
        while (true) {
            int cut = -1;
            // procura o primeiro início forte de intenção nova
            for (int i = 1; i < rest.length(); i++) {
                if (rest.charAt(i - 1) != ' ') continue;
                String head = rest.substring(0, i).trim();
                String tail = rest.substring(i).trim();
                int headWords = head.split("\\s+").length;
                // pergunta curta completa também é intenção inteira:
                // "quanto entrou quanto saiu quanto sobrou"
                boolean shortComplete = headWords == 2
                        && norm(head).matches(
                                "(quanto|qual|quais|quem|quando|onde|como) \\w+");
                if (headWords < 3 && !shortComplete) continue;
                if (tail.split("\\s+").length < 2) continue;
                if (headIsIntroOnly(head) || !looksIntentful(head)) continue;
                String headNorm = norm(head);
                // trecho anterior pendurado em preposição/conector não
                // é intenção completa: "quanto gastei com" + "mercado"
                String lastWord = headNorm.substring(
                        headNorm.lastIndexOf(' ') + 1);
                if (lastWord.equals("de") || lastWord.equals("pra")
                        || lastWord.equals("para") || lastWord.equals("com")
                        || lastWord.equals("e") || lastWord.equals("que")
                        || lastWord.equals("se") || lastWord.equals("a")
                        || lastWord.equals("o")) continue;
                if (startsWithAny(norm(tail), CONTENT_STARTERS)) {
                    cut = i;
                    break;
                }
            }
            if (cut < 0) break;
            String head = rest.substring(0, cut).trim();
            if (!head.isEmpty()) out.add(head);
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) out.add(rest);
    }

    /**
     * Resposta única como conversa (1.7.0), sem cara de relatório:
     * abertura humana curta, cada parte num item com respiro e um
     * fechamento natural. Abertura e fechamento variam de forma
     * determinística pelo conteúdo, para não repetir sempre o molde.
     * Nenhuma parte se perde.
     */
    public static String compose(List<String> answers, boolean truncated) {
        String[] openings = {
            "Pronto, olhei tudo pra ti:",
            "Peguei, confere comigo:",
            "Olhei aqui com calma, ó:",
            "Fechei a conta pra ti:"
        };
        String[] closings = {
            "Quer que eu detalhe alguma parte?",
            "Se quiser, eu abro qualquer um desses números contigo.",
            "Me fala se quer mergulhar em algum deles."
        };
        int seed = 0;
        for (String a : answers) seed += a.hashCode();
        StringBuilder sb = new StringBuilder();
        sb.append(openings[Math.abs(seed % openings.length)]);
        for (String answer : answers) {
            sb.append("\n\n- ").append(answer.trim());
        }
        if (truncated) {
            sb.append("\n\n*Juntei o finalzinho numa parte só pra não virar "
                    + "bagunça; se faltou alguma coisa, me manda o resto "
                    + "que eu respondo.*");
        } else if (answers.size() >= 3) {
            sb.append("\n\n").append(closings[Math.abs(seed % closings.length)]);
        }
        return sb.toString();
    }
}
