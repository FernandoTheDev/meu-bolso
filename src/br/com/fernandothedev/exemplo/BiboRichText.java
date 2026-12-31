package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Texto rico das bolhas do Bibo (1.7.0): subconjunto seguro de Markdown
 * virando segmentos com estilo, sem biblioteca pesada. Lógica pura,
 * testável na JVM; quem desenha é a MainActivity com spans do Android.
 *
 * Suporta **negrito**, *itálico*, `monospace`, lista com "- " ou "• ",
 * separador "---", parágrafos com respiro e destaque automático de
 * valor em reais (R$ 1.234,56). Markdown quebrado nunca aparece cru:
 * marcador sem fechamento é removido. Escape com barra invertida
 * (\*, \`, \\) mostra o caractere literal. Texto do usuário nunca
 * passa por aqui, então ninguém injeta formatação na própria bolha.
 */
public class BiboRichText {

    public static class Segment {
        public String text;
        public boolean bold;
        public boolean italic;
        public boolean mono;
        public boolean money;      // valor em reais: negrito + cor da marca
        public boolean bullet;     // item de lista (marcador desenhado à parte)
        public boolean separator;  // linha "---"

        Segment(String text) { this.text = text; }

        Segment copy() {
            Segment s = new Segment(text);
            s.bold = bold; s.italic = italic; s.mono = mono;
            s.money = money; s.bullet = bullet; s.separator = separator;
            return s;
        }
    }

    // R$ 1.234,56 / R$ 0,00 / -R$ 50,00 / +R$ 50,00
    static final Pattern MONEY = Pattern.compile(
            "[+\\-−]?R\\$\\s?\\d{1,3}(?:\\.\\d{3})*,\\d{2}");

    /** Segmentos prontos para desenhar; lista vazia para texto vazio. */
    public static List<Segment> parse(String raw) {
        List<Segment> out = new ArrayList<Segment>();
        if (raw == null) return out;
        String text = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (text.isEmpty()) return out;

        String[] lines = text.split("\n", -1);
        boolean firstBlock = true;
        boolean blankSeen = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) { blankSeen = true; continue; }
            if (line.equals("---") || line.equals("***") || line.equals("___")) {
                Segment sep = new Segment("");
                sep.separator = true;
                out.add(sep);
                firstBlock = false;
                blankSeen = false;
                continue;
            }
            boolean bullet = line.startsWith("- ") || line.startsWith("• ")
                    || line.startsWith("* ");
            String content = bullet ? line.substring(2).trim() : line;
            if (content.isEmpty()) continue;
            if (!firstBlock) {
                // parágrafo novo ou item novo: quebra com respiro. Item de
                // lista seguido de item respira menos (uma quebra só).
                Segment prev = out.get(out.size() - 1);
                boolean tight = bullet && prev.bullet && !prev.separator
                        && !blankSeen;
                out.add(new Segment(tight ? "\n" : "\n\n"));
            }
            firstBlock = false;
            blankSeen = false;
            List<Segment> inline = parseInline(content);
            if (bullet && !inline.isEmpty()) {
                Segment marker = new Segment("•  ");
                marker.bullet = true;
                out.add(marker);
                for (Segment s : inline) s.bullet = true;
            }
            out.addAll(inline);
        }
        return out;
    }

    /** Inline: negrito, itálico, monospace, escape e valor em reais. */
    static List<Segment> parseInline(String s) {
        List<Segment> out = new ArrayList<Segment>();
        StringBuilder plain = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            // escape: \* \` \\ \_ mostra o caractere, sem virar marcador
            if (c == '\\' && i + 1 < s.length()
                    && "*`\\_".indexOf(s.charAt(i + 1)) >= 0) {
                plain.append(s.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '`') {
                int end = s.indexOf('`', i + 1);
                if (end > i + 1) {
                    flushPlain(out, plain);
                    Segment seg = new Segment(s.substring(i + 1, end));
                    seg.mono = true;
                    out.add(seg);
                    i = end + 1;
                } else {
                    i++; // crase sem fechamento some, não aparece crua
                }
                continue;
            }
            if (c == '*' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
                int end = s.indexOf("**", i + 2);
                if (end > i + 2) {
                    flushPlain(out, plain);
                    // dentro do negrito ainda vale itálico/mono/escape
                    for (Segment seg : parseInline(s.substring(i + 2, end))) {
                        seg.bold = true;
                        out.add(seg);
                    }
                    i = end + 2;
                } else {
                    i += 2; // ** sem fechamento some
                }
                continue;
            }
            if (c == '*' || c == '_') {
                // itálico só com fechamento e conteúdo colado no marcador;
                // "2 * 3" continua multiplicação, não vira formatação.
                boolean glued = i + 1 < s.length()
                        && !Character.isWhitespace(s.charAt(i + 1));
                int end = glued ? findItalicClose(s, i + 1, c) : -1;
                if (end > i + 1) {
                    flushPlain(out, plain);
                    for (Segment seg : parseInline(s.substring(i + 1, end))) {
                        seg.italic = true;
                        out.add(seg);
                    }
                    i = end + 1;
                } else if (glued && c == '*') {
                    i++; // *palavra sem fechamento: marcador some
                } else {
                    plain.append(c);
                    i++;
                }
                continue;
            }
            plain.append(c);
            i++;
        }
        flushPlain(out, plain);
        return out;
    }

    static int findItalicClose(String s, int from, char marker) {
        for (int i = from; i < s.length(); i++) {
            if (s.charAt(i) == marker
                    && !Character.isWhitespace(s.charAt(i - 1))) {
                // não fecha no meio de um ** (negrito aninhado)
                if (marker == '*' && i + 1 < s.length()
                        && s.charAt(i + 1) == '*') continue;
                return i;
            }
        }
        return -1;
    }

    /** Texto puro vira segmentos, com valor em reais destacado. */
    static void flushPlain(List<Segment> out, StringBuilder plain) {
        if (plain.length() == 0) return;
        String text = plain.toString();
        plain.setLength(0);
        Matcher m = MONEY.matcher(text);
        int last = 0;
        while (m.find()) {
            if (m.start() > last)
                out.add(new Segment(text.substring(last, m.start())));
            Segment money = new Segment(m.group());
            money.money = true;
            money.bold = true;
            out.add(money);
            last = m.end();
        }
        if (last < text.length()) out.add(new Segment(text.substring(last)));
    }

    /** Texto visível, sem marcador nenhum (para teste e acessibilidade). */
    public static String plainText(String raw) {
        StringBuilder sb = new StringBuilder();
        for (Segment s : parse(raw)) {
            if (s.separator) sb.append("\n");
            else sb.append(s.text);
        }
        return sb.toString();
    }
}
