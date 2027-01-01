package br.com.fernandothedev.exemplo;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Normalização leve do Bibo (1.9.0) — espelho de training/bibo_v19/normalize.py.
 *
 * Preserva significado: sem colapso de sinônimos (padaria não vira
 * supermercado, reserva não vira poupança), sem stemming e sem
 * transformar verbo em saudação ("me fala meu saldo" continua sendo
 * isso). Só reduz ruído: caixa, acento, pontuação, abreviação
 * inequívoca e máscara de número. O texto original nunca é descartado;
 * isto é uma vista para classificação e frame semântico.
 */
public final class BiboNormalize {
    private BiboNormalize() { }

    static String abbrev(String tok) {
        // mapa pequeno e inequívoco; gíria de conteúdo fica como está
        // e os char n-gramas do modelo cuidam da variação.
        if (tok.equals("vc")) return "voce";
        if (tok.equals("qto") || tok.equals("qnt")) return "quanto";
        if (tok.equals("hj")) return "hoje";
        if (tok.equals("tbm") || tok.equals("tb")) return "tambem";
        if (tok.equals("pq")) return "porque";
        if (tok.equals("dps")) return "depois";
        if (tok.equals("agr")) return "agora";
        if (tok.equals("obg")) return "obrigado";
        if (tok.equals("vlw")) return "valeu";
        if (tok.equals("pfv")) return "favor";
        if (tok.equals("ta")) return "esta";
        if (tok.equals("to")) return "estou";
        if (tok.equals("pra") || tok.equals("pro")) return "para";
        if (tok.equals("blz")) return "beleza";
        if (tok.equals("msm")) return "mesmo";
        if (tok.equals("qnd")) return "quando";
        if (tok.equals("ond")) return "onde";
        if (tok.equals("cmg")) return "comigo";
        if (tok.equals("naum")) return "nao";
        if (tok.equals("q")) return "que";
        if (tok.equals("eh")) return "e";
        if (tok.equals("tava")) return "estava";
        return tok;
    }

    public static String light(String s) {
        if (s == null || s.isEmpty()) return "";
        String n = Normalizer.normalize(s.toLowerCase(new Locale("pt", "BR")),
                Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(n.length());
        StringBuilder tok = new StringBuilder();
        for (int i = 0; i <= n.length(); i++) {
            char c = i < n.length() ? n.charAt(i) : ' ';
            int type = Character.getType(c);
            if (type == Character.NON_SPACING_MARK) continue;
            boolean alnum = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '%';
            if (alnum) {
                tok.append(c);
            } else if (tok.length() > 0) {
                appendToken(out, tok.toString());
                tok.setLength(0);
            }
        }
        return out.toString().trim();
    }

    private static void appendToken(StringBuilder out, String tok) {
        boolean hasDigit = false;
        for (int i = 0; i < tok.length(); i++)
            if (tok.charAt(i) >= '0' && tok.charAt(i) <= '9') hasDigit = true;
        if (out.length() > 0) out.append(' ');
        out.append(hasDigit ? "<num>" : abbrev(tok));
    }

    /** FNV-1a 32 bits, idêntico ao treino em Python. */
    public static int fnv1a(String text) {
        int h = 0x811c9dc5;
        for (int i = 0; i < text.length(); i++) {
            h ^= text.charAt(i);
            h *= 0x01000193;
        }
        return h;
    }

    static int bucket(String feature, int buckets) {
        return Integer.remainderUnsigned(fnv1a(feature), buckets);
    }
}
