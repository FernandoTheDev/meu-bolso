package br.com.fernandothedev.exemplo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compreensão de linguagem informal brasileira do Bibo (1.8.0).
 *
 * Lógica pura, offline e leve: expande abreviações sem tocar em valor
 * monetário, separa ações financeiras mesmo sem conector, associa cada
 * valor à categoria mais próxima, infere verbo implícito quando a
 * categoria deixa a direção clara e nunca ignora valor em silêncio.
 * Valor sem direção/categoria segura, ou dois valores disputando uma
 * categoria só, volta como ambiguidade para o Bibo perguntar antes de
 * lançar qualquer coisa.
 */
public class InformalFinance {

    public static class Action {
        public String type = "gasto"; // entrada|gasto|caixinha_guardar|caixinha_retirar|fixo
        public boolean income = false;
        public long cents = -1;
        public String category = "Outros";
        public String description = "Outros";
        public String period = null; // hoje|ontem
        public boolean implicitVerb = false;
        public int position = 0;
        public String source = "";
    }

    public static class Question {
        public String text = "";
        public int position = 0;
    }

    public static class Result {
        public boolean handled = false;
        public String normalized = "";
        public boolean courtesy = false;
        public boolean thanks = false;
        public long statedBalanceCents = -1;
        public final List<Action> actions = new ArrayList<Action>();
        public final List<Question> questions = new ArrayList<Question>();
        public final List<Long> allValues = new ArrayList<Long>();
        public String ambiguityKind = null; // direcao|valores_mesma_categoria|categoria|valor_sem_contexto
        public final List<Long> ambiguityValues = new ArrayList<Long>();
        public String ambiguityDetail = "";
        public boolean hasAmbiguity() { return ambiguityKind != null; }
        public int unitCount() {
            int n = actions.size() + questions.size();
            if (hasAmbiguity()) n++;
            return n;
        }
    }

    static final Map<String, String> ABBREV = new HashMap<String, String>();
    static {
        String[][] pairs = {
            {"qnt", "quanto"}, {"qto", "quanto"}, {"qta", "quanta"},
            {"hj", "hoje"}, {"tbm", "tambem"}, {"tb", "tambem"},
            {"pq", "porque"}, {"vc", "voce"}, {"vcs", "voces"},
            {"dps", "depois"}, {"agr", "agora"}, {"msm", "mesmo"},
            {"pra", "para"}, {"pro", "para"}, {"pras", "para as"},
            {"pros", "para os"}, {"ta", "esta"}, {"to", "estou"},
            {"tava", "estava"}, {"obg", "obrigado"}, {"vlw", "valeu"},
            {"pfv", "por favor"}, {"qnd", "quando"}, {"ond", "onde"},
            {"cmg", "comigo"}, {"cntg", "contigo"}, {"blz", "beleza"},
            {"q", "que"}, {"n", "nao"}, {"eh", "e"}
        };
        for (String[] p : pairs) ABBREV.put(p[0], p[1]);
    }

    /**
     * Expande só abreviação conhecida, token a token. Valor monetário,
     * nome de pessoa e categoria passam intactos porque não estão no
     * mapa; "1.691,64" nunca é reescrito.
     */
    public static String expandAbbreviations(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder();
        Matcher m = Pattern.compile("[A-Za-zÀ-ÿ]+|[^A-Za-zÀ-ÿ]+").matcher(s);
        while (m.find()) {
            String tok = m.group();
            String key = strip(tok.toLowerCase(new Locale("pt", "BR")));
            String expanded = ABBREV.get(key);
            out.append(expanded != null ? expanded : tok);
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    static String strip(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }

    /** Forma de trabalho: minúscula, sem acento, abreviação expandida. */
    static String plain(String s) {
        String n = strip(expandAbbreviations(s == null ? "" : s)
                .toLowerCase(new Locale("pt", "BR")));
        n = n.replaceAll("[^a-z0-9.,%$ ]", " ");
        return n.replaceAll("\\s+", " ").trim();
    }

    static class MoneyHit {
        long cents; int start; int end; String raw;
    }
    static class CatHit {
        String category; String label; int start; int end; boolean claimed;
    }
    static class VerbHit {
        String type; boolean income; int start; int end; String word;
    }

    static final String[][] CATEGORIES = {
        {"Compras online", "Compras online", "mercado livre", "shopee", "amazon", "compra online"},
        {"Alimentação/Delivery", "Delivery", "ifood", "delivery"},
        {"Alimentação/Delivery", "Restaurante", "restaurante"},
        {"Alimentação/Delivery", "Lanche", "lanche", "pizza", "hamburguer", "marmita"},
        {"Streaming/Assinaturas", "Assinatura", "netflix", "spotify", "assinatura", "streaming"},
        {"Dívidas e financiamentos", "Dívida", "divida", "emprestimo", "financiamento", "renegociacao", "fatura do cartao"},
        {"Salário/Freela", "Freela", "salario", "freela", "trampo", "trabalho", "comissao"},
        {"Mercado", "Mercado", "supermercado", "mercado", "feira", "acougue", "hortifruti"},
        {"Mercado", "Padaria", "padaria"},
        {"Transporte", "Uber", "uber"},
        {"Transporte", "Gasolina", "gasolina", "combustivel"},
        {"Transporte", "Transporte", "transporte", "onibus", "passagem", "estacionamento", "pedagio"},
        {"Moradia", "Aluguel", "aluguel", "condominio"},
        {"Contas", "Conta de luz", "conta de luz", "luz"},
        {"Contas", "Conta de água", "conta de agua", "agua"},
        {"Contas", "Internet", "internet"},
        {"Contas", "Telefone", "telefone", "celular"},
        {"Contas", "Boleto", "boleto"},
        {"Contas", "Contas", "contas", "conta"},
        {"Saúde", "Farmácia", "farmacia", "remedio", "drogaria"},
        {"Saúde", "Saúde", "saude", "medico", "dentista", "exame", "academia"},
        {"Lazer", "Lazer", "cinema", "bar", "jogo", "festa", "passeio", "show", "lazer"},
        {"Beleza", "Beleza", "salao", "barbearia", "unha", "cabelo", "beleza"},
        {"Educação", "Educação", "curso", "escola", "faculdade", "livro", "educacao"},
        {"Taxas", "Taxa", "taxa", "tarifa"},
        {"Rendimentos", "Rendimento", "rendimento", "dividendo"},
        {"Outros", "Outros", "outros"}
    };

    static final String[][] VERBS = {
        {"caixinha_guardar", "guardei", "poupei", "reservei na caixinha", "guarda", "guardar"},
        {"caixinha_retirar", "tirei da caixinha", "retirei da caixinha", "saquei da caixinha", "tira da caixinha"},
        {"entrada", "recebi", "ganhei", "entrou", "caiu", "vendi", "faturei", "recebo", "entrada"},
        {"gasto", "gastei", "paguei", "comprei", "saiu", "torrei", "quitei", "transferi", "mandei", "esta pago", "ta pago", "pago", "foi", "deu", "gasto"},
        {"comando", "adiciona", "adicionar", "lanca", "lancar", "registra", "anota", "coloca"},
        {"ambiguo", "movimentei", "mexi", "pix"}
    };

    static List<MoneyHit> moneyHits(String text) {
        List<MoneyHit> out = new ArrayList<MoneyHit>();
        Pattern p = Pattern.compile(
            "(r\\$\\s*)?(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)"
            + "\\s*(milhoes|milhao|mil|k|reais|real|conto|contos|pila)?\\b");
        Matcher m = p.matcher(text);
        while (m.find()) {
            String before = text.substring(Math.max(0, m.start() - 14), m.start());
            String after = text.substring(m.end(), Math.min(text.length(), m.end() + 14));
            if (before.trim().endsWith("dia")) continue;
            if (after.trim().startsWith("%") || after.trim().startsWith("dias")
                    || after.trim().startsWith("meses") || after.trim().startsWith("anos")
                    || after.trim().startsWith("semanas") || after.trim().startsWith("vezes")
                    || after.trim().startsWith("por cento")) continue;
            String num = m.group(2);
            String mult = m.group(3);
            double v;
            try {
                if (num.contains(",")) v = Double.parseDouble(num.replace(".", "").replace(",", "."));
                else v = Double.parseDouble(num.replace(".", ""));
            } catch (Exception e) { continue; }
            if (mult != null && (mult.equals("mil") || mult.equals("k"))) v *= 1000;
            if (mult != null && mult.startsWith("milh")) v *= 1000000;
            boolean currency = m.group(1) != null || mult != null || num.contains(",");
            if (!currency && v >= 2020 && v <= 2035
                    && (before.trim().endsWith("em") || before.contains("ano"))) continue;
            MoneyHit h = new MoneyHit();
            h.cents = Math.round(v * 100);
            h.start = m.start(); h.end = m.end(); h.raw = m.group();
            if (h.cents > 0) out.add(h);
        }
        // valores por extenso colados em categoria/verbo: "cinquenta no mercado"
        if (out.isEmpty()) {
            Matcher wm = Pattern.compile(
                "\\b(cem|cento|duzentos|trezentos|quatrocentos|quinhentos|seiscentos|setecentos|oitocentos|novecentos|cinquenta|quarenta|trinta|vinte|dez)\\b"
                + "(\\s+e\\s+(cinco|dez|quinze|vinte|trinta|quarenta|cinquenta))?").matcher(text);
            Map<String, Long> words = new HashMap<String, Long>();
            String[][] pairs = {{"dez","10"},{"vinte","20"},{"trinta","30"},{"quarenta","40"},
                {"cinquenta","50"},{"cem","100"},{"cento","100"},{"duzentos","200"},
                {"trezentos","300"},{"quatrocentos","400"},{"quinhentos","500"},
                {"seiscentos","600"},{"setecentos","700"},{"oitocentos","800"},{"novecentos","900"},
                {"cinco","5"},{"quinze","15"}};
            for (String[] pair : pairs) words.put(pair[0], Long.parseLong(pair[1]));
            while (wm.find()) {
                long v = words.get(wm.group(1));
                if (wm.group(3) != null && words.containsKey(wm.group(3))) v += words.get(wm.group(3));
                MoneyHit h = new MoneyHit();
                h.cents = v * 100; h.start = wm.start(); h.end = wm.end(); h.raw = wm.group();
                out.add(h);
            }
        }
        Collections.sort(out, new Comparator<MoneyHit>() {
            public int compare(MoneyHit a, MoneyHit b) { return a.start - b.start; }
        });
        return out;
    }

    static List<CatHit> categoryHits(String text) {
        List<CatHit> out = new ArrayList<CatHit>();
        for (String[] row : CATEGORIES) {
            for (int i = 2; i < row.length; i++) {
                Matcher m = Pattern.compile("\\b" + Pattern.quote(row[i]) + "\\b").matcher(text);
                while (m.find()) {
                    boolean overlaps = false;
                    for (CatHit h : out) {
                        if (m.start() < h.end && m.end() > h.start) { overlaps = true; break; }
                    }
                    if (overlaps) continue;
                    CatHit h = new CatHit();
                    h.category = row[0]; h.label = row[1];
                    h.start = m.start(); h.end = m.end();
                    out.add(h);
                }
            }
        }
        Collections.sort(out, new Comparator<CatHit>() {
            public int compare(CatHit a, CatHit b) { return a.start - b.start; }
        });
        return out;
    }

    static List<VerbHit> verbHits(String text) {
        List<VerbHit> out = new ArrayList<VerbHit>();
        for (String[] row : VERBS) {
            for (int i = 1; i < row.length; i++) {
                Matcher m = Pattern.compile("\\b" + Pattern.quote(row[i]) + "\\b").matcher(text);
                while (m.find()) {
                    boolean overlaps = false;
                    for (VerbHit h : out) {
                        if (m.start() < h.end && m.end() > h.start) { overlaps = true; break; }
                    }
                    if (overlaps) continue;
                    VerbHit h = new VerbHit();
                    h.type = row[0]; h.income = "entrada".equals(row[0])
                            || "caixinha_retirar".equals(row[0]);
                    h.start = m.start(); h.end = m.end(); h.word = row[i];
                    out.add(h);
                }
            }
        }
        Collections.sort(out, new Comparator<VerbHit>() {
            public int compare(VerbHit a, VerbHit b) { return a.start - b.start; }
        });
        return out;
    }

    static String removeCourtesy(String text, Result r) {
        String t = " " + text + " ";
        String[] thanks = {" obrigado ", " obrigada ", " valeu ", " agradeco "};
        for (String phrase : thanks) {
            if (t.contains(phrase)) { r.courtesy = true; r.thanks = true; t = t.replace(phrase, " "); }
        }
        String[] courtesy = {" por favor ", " por gentileza ", " bibo "};
        for (String phrase : courtesy) {
            if (t.contains(phrase)) { r.courtesy = true; t = t.replace(phrase, " "); }
        }
        t = t.replaceAll("^\\s*(oi|ola|bom dia|boa tarde|boa noite)\\s+", " ");
        return t.replaceAll("\\s+", " ").trim();
    }

    static boolean bypass(String t) {
        if (t.contains("%") || t.contains("por cento")) return true;
        if (Pattern.compile("\\b(posso|consigo|da para|vale a pena)\\b.*\\b(gastar|comprar|pagar)\\b").matcher(t).find()) return true;
        if (Pattern.compile("\\b(vou|vai|quero|preciso|pretendo)\\b.*\\b(pagar|gastar|comprar|receber|guardar|viajar)\\b").matcher(t).find()
                && !Pattern.compile("\\b(gastei|recebi|paguei|ganhei|comprei)\\b").matcher(t).find()) return true;
        if (Pattern.compile("\\bnao\\s+(gastei|recebi|paguei|ganhei|comprei)\\b").matcher(t).find()) return true;
        if (t.contains("quanto custa") || t.contains("qual o preco")) return true;
        return false;
    }

    static class Span { int start; int end; String text; }

    static List<Span> questionSpans(String t) {
        List<Span> spans = new ArrayList<Span>();
        // pergunta invertida: "sobrou quanto", "deu quanto", "ficou quanto"
        Matcher inv = Pattern.compile(
            "\\b(sobrou|restou|ficou|deu|entrou|saiu)\\s+quanto\\b").matcher(t);
        while (inv.find()) {
            Span s = new Span(); s.start = inv.start(); s.end = inv.end();
            s.text = "quanto " + inv.group(1);
            if (inv.group(1).equals("deu") || inv.group(1).equals("ficou")) s.text = "quanto sobrou";
            spans.add(s);
        }
        Matcher m = Pattern.compile(
            "\\b(quanto|quantos|quantas|qual|quais|quem|onde|como|porque|quando)\\b").matcher(t);
        while (m.find()) {
            boolean inside = false;
            for (Span s : spans) if (m.start() >= s.start && m.start() < s.end) inside = true;
            if (inside) continue;
            int end = t.length();
            // a pergunta termina onde começa outra ação clara depois dela,
            // mas verbo dentro da própria pergunta ("quanto gastei") fica.
            Matcher next = Pattern.compile(
                "\\b(depois que|depois|ai)\\s+(recebi|paguei|gastei|ganhei|comprei|guardei)\\b"
                + "|\\b(recebi|paguei|gastei|ganhei|comprei|guardei)\\s+(r\\$\\s*)?\\d").matcher(t);
            next.region(m.end(), t.length());
            if (next.find()) {
                // só corta se o verbo não é o da pergunta colado nela
                String between = t.substring(m.start(), next.start()).trim();
                if (between.split("\\s+").length >= 3
                        || between.matches("quanto (sobrou|entrou|saiu|gastei|recebi)"))
                    end = next.start();
            }
            Span s = new Span(); s.start = m.start(); s.end = end;
            s.text = t.substring(m.start(), end).trim()
                    .replaceAll("\\s+(depois que|depois|ai)$", "").trim();
            if (s.text.equals("quanto deu") || s.text.equals("quanto ficou")) s.text = "quanto sobrou";
            spans.add(s);
        }
        Collections.sort(spans, new Comparator<Span>() {
            public int compare(Span a, Span b) { return a.start - b.start; }
        });
        // remove sobreposição mantendo a primeira
        List<Span> clean = new ArrayList<Span>();
        for (Span s : spans) {
            boolean overlap = false;
            for (Span c : clean) if (s.start < c.end && s.end > c.start) overlap = true;
            if (!overlap && !s.text.isEmpty()) clean.add(s);
        }
        return clean;
    }

    static String blankSpans(String t, List<Span> spans) {
        char[] chars = t.toCharArray();
        for (Span s : spans) {
            for (int i = s.start; i < Math.min(s.end, chars.length); i++) chars[i] = ' ';
        }
        return new String(chars).replaceAll("\\s+", " ").trim();
    }

    static int tokenDistance(String text, int a, int b) {
        int from = Math.min(a, b), to = Math.max(a, b);
        if (to <= from) return 0;
        String between = text.substring(from, to).trim();
        return between.isEmpty() ? 0 : between.split("\\s+").length;
    }

    static boolean incomeCategory(String cat) {
        return "Salário/Freela".equals(cat) || "Rendimentos".equals(cat);
    }

    static int catDistance(String text, CatHit c, MoneyHit money) {
        if (c.end <= money.start) return tokenDistance(text, c.end, money.start);
        if (c.start >= money.end) return tokenDistance(text, money.end, c.start);
        return 0;
    }

    /**
     * Atribuição global valor-categoria: cada categoria serve a um
     * valor só e o conjunto inteiro minimiza a distância. É o que faz
     * "50 mercado 30 farmácia" e "gastei 25 no mercado e mais 30 na
     * farmácia" associarem certo, em vez de cada valor roubar a
     * categoria do vizinho por ganância local.
     */
    static List<CatHit> assignCategories(String text,
            List<MoneyHit> monies, List<CatHit> cats) {
        List<CatHit> best = new ArrayList<CatHit>();
        for (int i = 0; i < monies.size(); i++) best.add(null);
        int[] bestScore = {-1, Integer.MAX_VALUE};
        assignRec(text, monies, cats, 0, new boolean[cats.size()],
                new ArrayList<CatHit>(), 0, 0, best, bestScore);
        return best;
    }

    static void assignRec(String text, List<MoneyHit> monies,
            List<CatHit> cats, int idx, boolean[] used,
            List<CatHit> current, int assigned, int cost,
            List<CatHit> best, int[] bestScore) {
        if (idx == monies.size()) {
            if (assigned > bestScore[0]
                    || (assigned == bestScore[0] && cost < bestScore[1])) {
                bestScore[0] = assigned;
                bestScore[1] = cost;
                for (int i = 0; i < current.size(); i++) best.set(i, current.get(i));
            }
            return;
        }
        current.add(null);
        assignRec(text, monies, cats, idx + 1, used, current,
                assigned, cost, best, bestScore);
        current.remove(current.size() - 1);
        for (int ci = 0; ci < cats.size(); ci++) {
            if (used[ci]) continue;
            int dist = catDistance(text, cats.get(ci), monies.get(idx));
            if (dist > 4) continue;
            used[ci] = true;
            current.add(cats.get(ci));
            assignRec(text, monies, cats, idx + 1, used, current,
                    assigned + 1, cost + dist, best, bestScore);
            current.remove(current.size() - 1);
            used[ci] = false;
        }
    }

    public static Result parse(String message) {
        return parse(message, "");
    }

    /**
     * resolveMode: "" normal, "soma" junta dois valores da mesma
     * categoria num lançamento só, "separado" lança os dois separados.
     * É a resposta do usuário ao esclarecimento, nunca chute do parser.
     */
    public static Result parse(String message, String resolveMode) {
        Result r = new Result();
        if (message == null) return r;
        r.normalized = expandAbbreviations(message);
        String t = plain(message);
        t = removeCourtesy(t, r);
        if (t.isEmpty()) return r;
        if (bypass(t)) return r;

        List<Span> qSpans = questionSpans(t);
        for (Span s : qSpans) {
            Question q = new Question();
            q.text = s.text; q.position = s.start;
            r.questions.add(q);
        }
        String actionText = blankSpans(t, qSpans);
        // conectores fracos não carregam sentido financeiro
        actionText = (" " + actionText + " ")
                .replaceAll("\\s+(e mais|mais|tambem|ai|depois|entao)\\s+", " ")
                .replaceAll("\\s+", " ").trim();

        // saldo citado não é lançamento: "estou com 300 paguei 45"
        Matcher balance = Pattern.compile(
            "\\b(estou com|estava com|tenho|saldo de|saldo e)\\s+(r\\$\\s*)?(\\d[\\d.,]*)")
            .matcher(actionText);
        List<MoneyHit> monies = moneyHits(actionText);
        MoneyHit stated = null;
        if (balance.find() && !actionText.contains("tenho que")) {
            for (MoneyHit h : monies) {
                if (h.start >= balance.start() && h.start < balance.end() + 2) {
                    stated = h; r.statedBalanceCents = h.cents; break;
                }
            }
        }
        if (stated != null) monies.remove(stated);
        for (MoneyHit h : monies) r.allValues.add(h.cents);
        if (r.statedBalanceCents > 0) r.allValues.add(0, r.statedBalanceCents);

        List<CatHit> cats = categoryHits(actionText);
        List<VerbHit> verbs = verbHits(actionText);

        // pergunta pura ou lista de categorias em pergunta: caminho normal
        boolean hasActionVerb = false;
        for (VerbHit v : verbs) if (!"ambiguo".equals(v.type)) hasActionVerb = true;
        if (monies.isEmpty() && !hasActionVerb) return r;
        if (monies.isEmpty() && !r.questions.isEmpty() && !hasActionVerb) return r;

        // dois valores disputando uma categoria só:
        // "gastei 25 e 30 no mercado" e "mercado 25 30"
        if (monies.size() >= 2 && cats.size() == 1 && resolveMode.isEmpty()) {
            CatHit only = cats.get(0);
            int before = 0, after = 0;
            for (MoneyHit h : monies) {
                if (h.end <= only.start) before++;
                if (h.start >= only.end) after++;
            }
            boolean verbBetween = false;
            for (int i = 0; i + 1 < monies.size(); i++) {
                for (VerbHit v : verbs) {
                    if (v.start >= monies.get(i).end
                            && v.start < monies.get(i + 1).start) verbBetween = true;
                }
            }
            if ((before >= 2 || after >= 2) && !verbBetween) {
                r.handled = true;
                r.ambiguityKind = "valores_mesma_categoria";
                r.ambiguityDetail = only.label;
                for (MoneyHit h : monies) r.ambiguityValues.add(h.cents);
                return r;
            }
        }

        String globalPeriod = actionText.contains("ontem") ? "ontem"
                : actionText.contains("hoje") ? "hoje" : null;
        List<CatHit> assignedCats = assignCategories(actionText, monies, cats);
        Action previous = null;
        for (int mi = 0; mi < monies.size(); mi++) {
            MoneyHit money = monies.get(mi);
            CatHit bestCat = assignedCats.get(mi);
            if (bestCat == null && !resolveMode.isEmpty()) {
                // resposta "soma"/"separado": reaproveita a categoria
                // disputada para o segundo valor, como o usuário mandou
                int bestDist = Integer.MAX_VALUE;
                for (CatHit c : cats) {
                    int dist = catDistance(actionText, c, money);
                    if (dist < bestDist) { bestDist = dist; bestCat = c; }
                }
                if (bestDist > 4) bestCat = null;
            }

            // verbo real mais próximo antes; "pix" só é sinal ambíguo
            // quando nenhum verbo de verdade acompanha o valor
            VerbHit verb = null;
            for (VerbHit v : verbs) {
                if ("ambiguo".equals(v.type)) continue;
                if (v.end <= money.start
                        && (verb == null || v.start > verb.start)) verb = v;
            }
            boolean verbFar = verb != null
                    && tokenDistance(actionText, verb.end, money.start) > 7;
            if (verb == null || verbFar) {
                for (VerbHit v : verbs) {
                    if ("ambiguo".equals(v.type)) continue;
                    if (v.start >= money.end
                            && tokenDistance(actionText, money.end, v.start) <= 4) {
                        verb = v; verbFar = false; break;
                    }
                }
            }
            if (verb == null || verbFar) {
                for (VerbHit v : verbs) {
                    if (!"ambiguo".equals(v.type)) continue;
                    if (Math.abs(v.start - money.start) <= 24) {
                        verb = v; verbFar = false; break;
                    }
                }
            }

            Action a = new Action();
            a.cents = money.cents;
            a.position = money.start;
            a.period = globalPeriod;
            a.source = money.raw;

            boolean pairStartsNew = bestCat != null && bestCat.end <= money.start
                    && previous != null && mi > 0;
            if (verb != null && !verbFar && !"ambiguo".equals(verb.type)
                    && !(pairStartsNew && verb.income && !incomeCategory(bestCat.category)
                    && previous != null && verb.start < previous.position)) {
                a.type = verb.type;
                a.income = verb.income;
                if ("comando".equals(verb.type)) {
                    if (bestCat == null) {
                        r.handled = true;
                        r.ambiguityKind = "direcao";
                        r.ambiguityValues.add(money.cents);
                        r.actions.clear();
                        return r;
                    }
                    a.income = incomeCategory(bestCat.category);
                    a.type = a.income ? "entrada" : "gasto";
                    a.implicitVerb = true;
                }
            } else if (bestCat != null) {
                // verbo implícito: "mercado 50", "50 na farmácia",
                // "recebi 900 aluguel 650" (par novo vira gasto)
                a.income = incomeCategory(bestCat.category);
                a.type = a.income ? "entrada" : "gasto";
                a.implicitVerb = true;
            } else if (verb != null && "ambiguo".equals(verb.type)) {
                // "pix 50 da Maria" sem dizer se entrou ou saiu
                String around = actionText.substring(
                        Math.max(0, money.start - 20),
                        Math.min(actionText.length(), money.end + 24));
                if (around.contains(" para ") || around.contains(" pro ")) {
                    a.type = "gasto"; a.income = false;
                } else {
                    r.handled = true;
                    r.ambiguityKind = "direcao";
                    r.ambiguityValues.add(money.cents);
                    r.actions.clear();
                    return r;
                }
            } else {
                r.handled = true;
                r.ambiguityKind = "valor_sem_contexto";
                r.ambiguityValues.add(money.cents);
                r.actions.clear();
                return r;
            }

            if (bestCat != null) {
                bestCat.claimed = true;
                a.category = bestCat.category;
                a.description = bestCat.label;
            } else {
                a.category = a.income ? "Salário/Freela" : "Outros";
                a.description = a.income ? "Entrada pelo Bibo" : "Outros";
                // pessoa citada: "recebi 500 da maria", "paguei 200 para o joao"
                Matcher person = Pattern.compile(
                    "\\b(?:da|do|de|para o|para a|para)\\s+([a-z]{3,})\\b")
                    .matcher(actionText.substring(money.end,
                            Math.min(actionText.length(), money.end + 28)));
                if (person.find()) {
                    String name = person.group(1);
                    String[] stop = {"mercado","farmacia","conta","luz","agua",
                        "internet","aluguel","freela","trabalho","caixinha","pix"};
                    boolean isStop = false;
                    for (String s : stop) if (s.equals(name)) isStop = true;
                    if (!isStop) {
                        a.description = Character.toUpperCase(name.charAt(0))
                                + name.substring(1);
                        if (!a.income) a.category = "Outros";
                    }
                }
            }
            if (actionText.contains("caixinha")
                    && ("caixinha_guardar".equals(a.type)
                    || "caixinha_retirar".equals(a.type))) {
                a.category = "Caixinha";
                a.description = "caixinha_guardar".equals(a.type)
                        ? "Guardado na caixinha" : "Retirada da caixinha";
            }
            // soma pedida pelo usuário junta no lançamento anterior
            if ("soma".equals(resolveMode) && previous != null
                    && previous.description.equals(a.description)
                    && previous.type.equals(a.type)) {
                previous.cents += a.cents;
            } else {
                r.actions.add(a);
                previous = a;
            }
        }

        // ação sem valor no meio de outras: "paguei a luz recebi 500"
        // vira fixo sem valor para o app casar com o custo cadastrado;
        // verbo financeiro solto sem valor nenhum não some em silêncio.
        if (monies.isEmpty() && hasActionVerb && r.questions.isEmpty()) {
            for (VerbHit v : verbs) {
                if ("gasto".equals(v.type) && !cats.isEmpty()) {
                    Action a = new Action();
                    a.type = "fixo"; a.income = false; a.cents = -1;
                    a.category = cats.get(0).category;
                    a.description = cats.get(0).label;
                    a.position = v.start;
                    r.actions.add(a);
                    break;
                }
            }
            if (r.actions.isEmpty()) return r;
        }

        if (!r.actions.isEmpty() || r.hasAmbiguity()) r.handled = true;
        return r;
    }
}
