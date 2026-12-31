package br.com.fernandothedev.exemplo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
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
        public ActionType type = ActionType.EXPENSE;
        public boolean income = false;
        public long cents = -1;
        public String category = "Outros";
        public CategoryKind categoryKind = CategoryKind.OUTROS;
        public void setCategory(String c) { category = c; categoryKind = CategoryKind.fromKey(c); }
        public String description = "Outros";
        /**
         * Tempo DESTA ação (não da mensagem inteira). Semântica para
         * quem converte em timestamp, sem string:
         * - explicitDay &gt; 0: data citada ("dia 5", "05/12",
         *   "5 de dezembro de 2026"). explicitMonth 1..12 ou 0 quando
         *   o mês não foi citado (quem converte usa o mês corrente,
         *   ou o anterior se o dia ainda não chegou e o verbo é
         *   passado); explicitYear 0 quando o ano não foi citado.
         * - senão, hasDayOffset: dayOffset é o deslocamento em dias
         *   a partir de hoje (0 hoje, -1 ontem, -2 anteontem,
         *   +1 amanhã, -N "há N dias"/dia da semana passado).
         *   Timestamp = hoje (data local) + dayOffset dias.
         * - weekday: 1=domingo .. 7=sábado (convenção Calendar),
         *   0 = nenhum dia da semana citado. weekdayDirection:
         *   -1 ocorrência passada estrita, +1 próxima ocorrência,
         *   0 mais recente incluindo hoje ("nesta segunda").
         *   Quando weekday &gt; 0 o parser já resolveu dayOffset
         *   contra a data do aparelho no momento do parse.
         * - period: PeriodKind grosso/legado (HOJE/ONTEM/SEMANA/
         *   MES/MES_PASSADO/MES_NOMEADO...). Anteontem, amanhã e
         *   dia da semana não têm PeriodKind próprio: period fica
         *   NONE e quem manda é dayOffset/weekday.
         * - timeInherited: true quando o tempo foi citado uma vez
         *   só na mensagem e herdado por esta ação vizinha.
         */
        public PeriodKind period = PeriodKind.NONE;
        public int dayOffset = 0;
        public boolean hasDayOffset = false;
        public int weekday = 0;
        public int weekdayDirection = 0;
        public int explicitDay = 0;
        public int explicitMonth = 0;
        public int explicitYear = 0;
        public boolean timeInherited = false;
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
        public AmbiguityKind ambiguityKind = AmbiguityKind.NONE;
        public final List<Long> ambiguityValues = new ArrayList<Long>();
        public String ambiguityDetail = "";
        /**
         * Supressão explícita: valor que o usuário mandou NÃO lançar
         * ("não registra os 40", "gastei 50 mas não lança"), negou
         * ("não gastei 50") ou disse já lançado ("já registrei").
         * Nunca some em silêncio: suppressedCount conta os valores
         * suprimidos, suppressedValues/suppressedLabels trazem valor
         * e rótulo (categoria citada, "" se nenhuma) na mesma ordem,
         * e as flags dizem o motivo. Flag sem valor ("já registrei",
         * "não gastei nada") vem com suppressedCount == 0.
         * handled fica true quando há supressão, mesmo sem ação,
         * para a resposta poder dizer que não lançou.
         */
        public int suppressedCount = 0;
        public final List<Long> suppressedValues = new ArrayList<Long>();
        public final List<String> suppressedLabels = new ArrayList<String>();
        public boolean cancelled = false;
        public boolean alreadyRegistered = false;
        public boolean negated = false;
        public boolean hasSuppressed() {
            return suppressedCount > 0 || cancelled
                    || alreadyRegistered || negated;
        }
        public boolean hasAmbiguity() { return ambiguityKind != AmbiguityKind.NONE; }
        public int unitCount() {
            int n = actions.size() + questions.size() + suppressedCount;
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

    /**
     * Forma de trabalho: minúscula, sem acento, abreviação expandida.
     * Pontuação de frase vira espaço ("Bibo, me diz, por favor, ..."
     * não pode esconder vocativo/cortesia atrás da vírgula); só fica
     * pontuação entre dígitos: decimal/milhar ("1.234,56") e data
     * explícita ("05/12").
     */
    static String plain(String s) {
        String n = strip(expandAbbreviations(s == null ? "" : s)
                .toLowerCase(new Locale("pt", "BR")));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '%' || c == '$' || c == ' ') {
                out.append(c);
            } else if ((c == '.' || c == ',' || c == '/')
                    && i > 0 && i + 1 < n.length()
                    && Character.isDigit(n.charAt(i - 1))
                    && Character.isDigit(n.charAt(i + 1))) {
                out.append(c);
            } else {
                out.append(' ');
            }
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    static class MoneyHit {
        long cents; int start; int end; String raw;
    }
    static class CatHit {
        String category; CategoryKind categoryKind; String label; int start; int end; boolean claimed;
    }
    static class VerbHit {
        ActionType type; boolean income; int start; int end; String word;
    }

    // Vocabulário cotidiano brasileiro, nomes de categoria alinhados
    // ao Categorizer (mesma string, sem fonte duplicada de categoria).
    // Específico antes de genérico: "uber eats" antes de "uber",
    // "mercado livre" antes de "mercado", "cafe da manha" antes de
    // "cafe", "fatura do cartao" antes de "fatura".
    static final String[][] CATEGORIES = {
        {"Compras online", "Compras online", "mercado livre", "shopee", "amazon",
            "aliexpress", "shein", "magalu", "compra online", "shopping"},
        {"Alimentação/Delivery", "Delivery", "uber eats", "ifood", "rappi",
            "aiqfome", "ze delivery", "delivery"},
        {"Alimentação/Delivery", "Almoço", "almoco", "almociei", "almocinho"},
        {"Alimentação/Delivery", "Janta", "janta", "jantar", "jantei", "jantinha"},
        {"Alimentação/Delivery", "Café da manhã", "cafe da manha"},
        {"Alimentação/Delivery", "Café", "cafezinho", "cafeteria", "cafe"},
        {"Alimentação/Delivery", "Marmita", "marmita", "marmitex", "quentinha"},
        {"Alimentação/Delivery", "Restaurante", "restaurante", "lanchonete",
            "pizzaria", "rodizio", "buffet", "self service", "prato feito",
            "churrasco", "feijoada"},
        {"Alimentação/Delivery", "Lanche", "lanche", "lanchei", "lanchinho",
            "pizza", "hamburguer", "sanduiche", "pastel", "coxinha",
            "cachorro quente", "hot dog", "esfiha", "tapioca", "acai",
            "sorvete", "sobremesa", "espetinho", "pao de queijo", "salgado"},
        {"Alimentação/Delivery", "Comida", "comida", "refeicao"},
        {"Streaming/Assinaturas", "Assinatura", "netflix", "spotify", "assinatura",
            "streaming", "youtube premium", "prime video", "disney plus"},
        {"Dívidas e financiamentos", "Dívida", "divida", "emprestimo",
            "financiamento", "renegociacao", "fatura do cartao"},
        {"Salário/Freela", "Freela", "salario", "freela", "trampo", "trabalho",
            "comissao", "bico"},
        {"Mercado", "Mercado", "supermercado", "hipermercado", "mercado",
            "feira", "acougue", "hortifruti", "mercearia", "atacadao",
            "carrefour", "assai"},
        {"Mercado", "Padaria", "padaria"},
        {"Transporte", "Uber", "corrida de uber", "corrida de aplicativo", "uber"},
        {"Transporte", "Gasolina", "posto de gasolina", "gasolina",
            "combustivel", "etanol", "diesel"},
        {"Transporte", "Transporte", "transporte", "onibus", "metro", "trem",
            "taxi", "mototaxi", "moto taxi", "lotacao", "passagem",
            "estacionamento", "pedagio", "oficina", "borracharia", "pneu"},
        {"Moradia", "Aluguel", "aluguel", "condominio", "iptu", "imobiliaria"},
        {"Contas", "Conta de luz", "conta de luz", "energia", "luz"},
        {"Contas", "Conta de água", "conta de agua", "agua"},
        {"Contas", "Internet", "internet", "wifi"},
        {"Contas", "Telefone", "telefone", "celular", "recarga"},
        {"Contas", "Gás", "botijao de gas", "gas de cozinha", "botijao"},
        {"Contas", "Boleto", "boleto", "fatura"},
        {"Contas", "Contas", "contas", "conta"},
        {"Saúde", "Farmácia", "farmacia", "remedio", "drogaria"},
        {"Saúde", "Saúde", "plano de saude", "saude", "medico", "dentista",
            "exame", "consulta", "clinica", "hospital", "terapia",
            "psicologo", "academia", "veterinario"},
        {"Lazer", "Lazer", "cinema", "bar", "cerveja", "jogo", "game", "festa",
            "passeio", "show", "viagem", "hotel", "praia", "lazer"},
        {"Beleza", "Beleza", "salao", "barbearia", "barbeiro", "manicure",
            "unha", "corte de cabelo", "cabelo", "estetica", "perfume",
            "cosmetico", "beleza"},
        {"Educação", "Educação", "material escolar", "curso", "escola",
            "faculdade", "livro", "educacao"},
        {"Compras online", "Roupa", "roupa", "tenis", "sapato", "camiseta",
            "calca", "vestido"},
        {"Outros", "Ração", "racao", "petshop", "pet shop"},
        {"Outros", "Casa", "geladeira", "fogao", "sofa", "encanador",
            "eletricista", "pedreiro", "reforma"},
        {"Taxas", "Taxa", "taxa", "tarifa", "juros", "anuidade"},
        {"Rendimentos", "Rendimento", "rendimento", "dividendo"},
        {"Outros", "Outros", "outros"}
    };

    static final String[][] VERBS = {
        {"caixinha_guardar", "guardei", "poupei", "reservei na caixinha", "guarda", "guardar"},
        {"caixinha_retirar", "tirei da caixinha", "retirei da caixinha", "saquei da caixinha", "tira da caixinha"},
        {"entrada", "recebi", "ganhei", "entrou", "caiu", "vendi", "faturei", "lucrei", "recebo", "entrada"},
        {"gasto", "gastei", "paguei", "comprei", "saiu", "torrei", "quitei", "transferi", "mandei", "desembolsei", "pedi", "almociei", "jantei", "lanchei", "esta pago", "ta pago", "pago", "foi", "deu", "gasto"},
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
                    h.category = row[0]; h.categoryKind = CategoryKind.fromKey(row[0]); h.label = row[1];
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
                    h.type = ActionType.fromKey(row[0]); h.income = h.type == ActionType.INCOME
                            || h.type == ActionType.BOX_WITHDRAW;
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

    /**
     * Vocativo/cortesia em qualquer posição: "Bibo, me diz, por
     * favor, quanto tenho disponível", "quanto sobrou, bibo?",
     * "me mostra quanto gastei". Só sai a moldura da frase; valor,
     * categoria e palavra de pergunta ficam intactos.
     */
    static String removeCourtesy(String text, Result r) {
        String t = " " + text + " ";
        String[] thanks = {"muito obrigado", "muito obrigada", "obrigado",
                "obrigada", "valeu", "agradeco"};
        for (String phrase : thanks) {
            String replaced = t.replaceAll("\\b" + phrase + "\\b", " ");
            if (!replaced.equals(t)) { r.courtesy = true; r.thanks = true; t = replaced; }
        }
        String[] courtesy = {
            "por favor", "por gentileza", "fazendo favor", "bibo",
            "me diz", "me fala", "me mostra", "me conta", "me responde",
            "me informa", "diz ai", "fala ai", "mostra ai", "conta ai",
            "bom dia", "boa tarde", "boa noite"
        };
        for (String phrase : courtesy) {
            String replaced = t.replaceAll("\\b" + phrase + "\\b", " ");
            if (!replaced.equals(t)) { r.courtesy = true; t = replaced; }
        }
        String greeted = t.replaceAll("^\\s*(oi|ola|opa|ei|e ai|fala)\\b", " ");
        if (!greeted.equals(t)) { r.courtesy = true; t = greeted; }
        return t.replaceAll("\\s+", " ").trim();
    }

    static boolean bypass(String t) {
        if (t.contains("%") || t.contains("por cento")) return true;
        if (Pattern.compile("\\b(posso|consigo|da para|vale a pena)\\b.*\\b(gastar|comprar|pagar)\\b").matcher(t).find()) return true;
        if (Pattern.compile("\\b(vou|vai|quero|preciso|pretendo)\\b.*\\b(pagar|gastar|comprar|receber|guardar|viajar)\\b").matcher(t).find()
                && !Pattern.compile("\\b(gastei|recebi|paguei|ganhei|comprei)\\b").matcher(t).find()) return true;
        // negação NÃO é bypass da mensagem inteira: "não gastei 50,
        // gastei 30" suprime só o 50 (ver cláusulas de supressão).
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

    static boolean incomeCategory(CategoryKind cat) {
        return cat == CategoryKind.SALARIO_FREELA || cat == CategoryKind.RENDIMENTOS;
    }

    static CatHit nearestCat(String text, List<CatHit> cats, MoneyHit money) {
        CatHit best = null;
        int bestDist = Integer.MAX_VALUE;
        for (CatHit c : cats) {
            int d = catDistance(text, c, money);
            // empate: categoria depois do valor ("30 na farmácia")
            // vence a do vizinho anterior ("mercado e 30")
            boolean tieAfter = d == bestDist && best != null
                    && c.start >= money.end && best.end <= money.start;
            if (d <= 4 && (d < bestDist || tieAfter)) {
                best = c; bestDist = d;
            }
        }
        return best;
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
        return assignCategories(text, monies, cats, null);
    }

    /**
     * barriers: cláusulas de supressão. Categoria de um lado da
     * cláusula não atravessa para o valor do outro lado ("gastei 40
     * na farmácia, não registra, gastei 20" não pinta o 20 de
     * farmácia).
     */
    static List<CatHit> assignCategories(String text,
            List<MoneyHit> monies, List<CatHit> cats, List<Span> barriers) {
        List<CatHit> best = new ArrayList<CatHit>();
        for (int i = 0; i < monies.size(); i++) best.add(null);
        int[] bestScore = {-1, Integer.MAX_VALUE};
        assignRec(text, monies, cats, barriers, 0, new boolean[cats.size()],
                new ArrayList<CatHit>(), 0, 0, best, bestScore);
        return best;
    }

    static boolean crossesBarrier(List<Span> barriers, int a, int b) {
        if (barriers == null) return false;
        int from = Math.min(a, b), to = Math.max(a, b);
        for (Span s : barriers) {
            if (s.start >= from && s.end <= to) return true;
            if (s.start < to && s.end > from
                    && !(s.start >= a && s.end <= b)
                    && !(s.start >= b && s.end <= a)) {
                // cláusula entre os dois pontos
                if ((a <= s.start && b >= s.end)
                        || (b <= s.start && a >= s.end)) return true;
            }
        }
        return false;
    }

    static void assignRec(String text, List<MoneyHit> monies,
            List<CatHit> cats, List<Span> barriers, int idx, boolean[] used,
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
        assignRec(text, monies, cats, barriers, idx + 1, used, current,
                assigned, cost, best, bestScore);
        current.remove(current.size() - 1);
        for (int ci = 0; ci < cats.size(); ci++) {
            if (used[ci]) continue;
            if (crossesBarrier(barriers, cats.get(ci).start,
                    monies.get(idx).start)
                    || crossesBarrier(barriers, cats.get(ci).end,
                    monies.get(idx).end)) continue;
            int dist = catDistance(text, cats.get(ci), monies.get(idx));
            if (dist > 4) continue;
            used[ci] = true;
            current.add(cats.get(ci));
            assignRec(text, monies, cats, barriers, idx + 1, used, current,
                    assigned + 1, cost + dist, best, bestScore);
            current.remove(current.size() - 1);
            used[ci] = false;
        }
    }

    // ---------- tempo por ação ----------

    static class TimeHit extends Span {
        PeriodKind period = PeriodKind.NONE;
        int dayOffset = 0;
        boolean hasDayOffset = false;
        int weekday = 0;
        int weekdayDirection = 0;
        int explicitDay = 0;
        int explicitMonth = 0;
        int explicitYear = 0;
        boolean dayLevel() {
            return hasDayOffset || explicitDay > 0 || weekday > 0;
        }
    }

    static final String[] MONTH_NAMES = {
        "janeiro", "fevereiro", "marco", "abril", "maio", "junho",
        "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"
    };

    static int monthIndex(String name) {
        for (int i = 0; i < MONTH_NAMES.length; i++) {
            if (MONTH_NAMES[i].equals(name)) return i + 1;
        }
        return 0;
    }

    static boolean overlapsAny(List<TimeHit> hits, int start, int end) {
        for (TimeHit h : hits) if (start < h.end && end > h.start) return true;
        return false;
    }

    /** Datas explícitas: 05/12, 05/12/2026, dia 5, dia 5 de dezembro, 5 de dezembro. */
    static List<TimeHit> explicitDateHits(String text) {
        List<TimeHit> out = new ArrayList<TimeHit>();
        String months = "(janeiro|fevereiro|marco|abril|maio|junho|julho|"
                + "agosto|setembro|outubro|novembro|dezembro)";
        Matcher m = Pattern.compile(
                "\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b").matcher(text);
        while (m.find()) {
            int d = Integer.parseInt(m.group(1));
            int mo = Integer.parseInt(m.group(2));
            if (d < 1 || d > 31 || mo < 1 || mo > 12) continue;
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            h.explicitDay = d; h.explicitMonth = mo;
            h.period = PeriodKind.MES_NOMEADO;
            if (m.group(3) != null) {
                int y = Integer.parseInt(m.group(3));
                h.explicitYear = y < 100 ? y + 2000 : y;
            }
            out.add(h);
        }
        m = Pattern.compile("\\bdia\\s+(\\d{1,2})(?:\\s+de\\s+" + months
                + ")?(?:\\s+de\\s+(\\d{4}))?\\b").matcher(text);
        while (m.find()) {
            int d = Integer.parseInt(m.group(1));
            if (d < 1 || d > 31 || overlapsAny(out, m.start(), m.end())) continue;
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            h.explicitDay = d;
            if (m.group(2) != null) {
                h.explicitMonth = monthIndex(m.group(2));
                h.period = PeriodKind.MES_NOMEADO;
            }
            if (m.group(3) != null) h.explicitYear = Integer.parseInt(m.group(3));
            out.add(h);
        }
        m = Pattern.compile("\\b(\\d{1,2})\\s+de\\s+" + months
                + "(?:\\s+de\\s+(\\d{4}))?\\b").matcher(text);
        while (m.find()) {
            int d = Integer.parseInt(m.group(1));
            if (d < 1 || d > 31 || overlapsAny(out, m.start(), m.end())) continue;
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            h.explicitDay = d;
            h.explicitMonth = monthIndex(m.group(2));
            h.period = PeriodKind.MES_NOMEADO;
            if (m.group(3) != null) h.explicitYear = Integer.parseInt(m.group(3));
            out.add(h);
        }
        return out;
    }

    static int weekdayOffset(int weekday, int direction) {
        int today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        if (direction > 0) {
            int diff = (weekday - today + 7) % 7;
            return diff == 0 ? 7 : diff;
        }
        int diff = (today - weekday + 7) % 7;
        if (diff == 0) return direction == 0 ? 0 : -7;
        return -diff;
    }

    /**
     * Tempos relativos, dia da semana e período grosso. Recebe o
     * texto já sem as datas explícitas (mascaradas) para "05/12"
     * não virar dois tempos; as datas entram na lista final.
     */
    static List<TimeHit> timeHits(String text, List<TimeHit> dates) {
        List<TimeHit> out = new ArrayList<TimeHit>(dates);
        // relativo de dia: específico antes de genérico
        String[][] relative = {
            {"depois de amanha", "2"}, {"antes de ontem", "-2"},
            {"anteontem", "-2"}, {"ontem", "-1"}, {"hoje", "0"},
            {"amanha", "1"}
        };
        for (String[] row : relative) {
            Matcher m = Pattern.compile("\\b" + row[0] + "\\b").matcher(text);
            while (m.find()) {
                if (overlapsAny(out, m.start(), m.end())) continue;
                TimeHit h = new TimeHit();
                h.start = m.start(); h.end = m.end(); h.text = m.group();
                h.dayOffset = Integer.parseInt(row[1]);
                h.hasDayOffset = true;
                h.period = h.dayOffset == 0 ? PeriodKind.HOJE
                        : h.dayOffset == -1 ? PeriodKind.ONTEM : PeriodKind.NONE;
                out.add(h);
            }
        }
        Matcher m = Pattern.compile(
                "\\b(?:ha|faz)\\s+(\\d{1,3})\\s+dias\\b|\\b(\\d{1,3})\\s+dias\\s+atras\\b")
                .matcher(text);
        while (m.find()) {
            if (overlapsAny(out, m.start(), m.end())) continue;
            String num = m.group(1) != null ? m.group(1) : m.group(2);
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            h.dayOffset = -Integer.parseInt(num);
            h.hasDayOffset = true;
            out.add(h);
        }
        // dia da semana: 1=domingo .. 7=sábado (Calendar)
        String[] dayNames = {"domingo", "segunda", "terca", "quarta",
                "quinta", "sexta", "sabado"};
        String days = "(domingo|segunda|terca|quarta|quinta|sexta|sabado)";
        m = Pattern.compile("\\b(proxima|proximo)\\s+" + days
                + "(?:\\s+feira)?\\b").matcher(text);
        while (m.find()) {
            if (overlapsAny(out, m.start(), m.end())) continue;
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            for (int i = 0; i < dayNames.length; i++) {
                if (dayNames[i].equals(m.group(2))) h.weekday = i + 1;
            }
            h.weekdayDirection = 1;
            h.dayOffset = weekdayOffset(h.weekday, 1);
            h.hasDayOffset = true;
            out.add(h);
        }
        m = Pattern.compile("\\b(?:(nesta|nessa)\\s+)?" + days
                + "(?:\\s+feira)?(?:\\s+(passada|passado|que\\s+vem))?\\b")
                .matcher(text);
        while (m.find()) {
            if (overlapsAny(out, m.start(), m.end())) continue;
            String after = text.substring(m.end(),
                    Math.min(text.length(), m.end() + 12)).trim();
            // "segunda via/vez/mão" é ordinal, não dia da semana
            if (after.startsWith("via") || after.startsWith("vez")
                    || after.startsWith("mao") || after.startsWith("parcela")) {
                continue;
            }
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            for (int i = 0; i < dayNames.length; i++) {
                if (dayNames[i].equals(m.group(2))) h.weekday = i + 1;
            }
            String suffix = m.group(3);
            h.weekdayDirection = suffix != null && suffix.startsWith("que") ? 1
                    : suffix != null ? -1
                    : m.group(1) != null ? 0 : -1;
            h.dayOffset = weekdayOffset(h.weekday, h.weekdayDirection);
            h.hasDayOffset = true;
            out.add(h);
        }
        // período grosso (sem dia exato)
        Object[][] periods = {
            {"semana passada", PeriodKind.SEMANA_PASSADA},
            {"essa semana", PeriodKind.SEMANA},
            {"esta semana", PeriodKind.SEMANA},
            {"mes passado", PeriodKind.MES_PASSADO},
            {"esse mes", PeriodKind.MES},
            {"este mes", PeriodKind.MES},
            {"ano passado", PeriodKind.ANO},
            {"esse ano", PeriodKind.ANO},
        };
        for (Object[] row : periods) {
            Matcher pm = Pattern.compile("\\b" + row[0] + "\\b").matcher(text);
            while (pm.find()) {
                if (overlapsAny(out, pm.start(), pm.end())) continue;
                TimeHit h = new TimeHit();
                h.start = pm.start(); h.end = pm.end(); h.text = pm.group();
                h.period = (PeriodKind) row[1];
                out.add(h);
            }
        }
        // mês nomeado sem dia: "em dezembro gastei 500"
        m = Pattern.compile("\\bem\\s+(janeiro|fevereiro|marco|abril|maio|"
                + "junho|julho|agosto|setembro|outubro|novembro|dezembro)\\b")
                .matcher(text);
        while (m.find()) {
            if (overlapsAny(out, m.start(), m.end())) continue;
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            h.explicitMonth = monthIndex(m.group(1));
            h.period = PeriodKind.MES_NOMEADO;
            out.add(h);
        }
        Collections.sort(out, new Comparator<TimeHit>() {
            public int compare(TimeHit a, TimeHit b) { return a.start - b.start; }
        });
        return out;
    }

    static int timeDistance(String text, TimeHit h, MoneyHit money) {
        if (h.end <= money.start) return tokenDistance(text, h.end, money.start);
        if (h.start >= money.end) return tokenDistance(text, money.end, h.start);
        return 0;
    }

    static class TimeAssignment {
        TimeHit hit;
        boolean inherited = false;
    }

    /**
     * Associação temporal por ação, por território de cláusula:
     * a fronteira entre duas ações é o conector/verbo que abre a
     * ação seguinte, então tempo no fim da cláusula ("mercado
     * ontem e gastei 40 hoje") fica com a ação dele e tempo no
     * começo ("e hoje gastei 40") abre a seguinte. Com um tempo
     * só na mensagem, ele vale para todas e as vizinhas herdam
     * (timeInherited). Território sem tempo herda o da ação
     * anterior. Dentro do território, dia exato vence período
     * grosso ("semana passada, na segunda" = segunda; "mês
     * passado dia 5" = dia 5 com mês do contexto).
     */
    static List<TimeAssignment> assignTimes(String text,
            List<MoneyHit> monies, List<TimeHit> hits) {
        List<TimeAssignment> out = new ArrayList<TimeAssignment>();
        for (int i = 0; i < monies.size(); i++) out.add(new TimeAssignment());
        if (hits.isEmpty() || monies.isEmpty()) return out;
        if (hits.size() == 1) {
            int nearestMoney = 0;
            int best = Integer.MAX_VALUE;
            for (int i = 0; i < monies.size(); i++) {
                int d = timeDistance(text, hits.get(0), monies.get(i));
                if (d < best) { best = d; nearestMoney = i; }
            }
            for (int i = 0; i < monies.size(); i++) {
                out.get(i).hit = hits.get(0);
                out.get(i).inherited = monies.size() > 1 && i != nearestMoney;
            }
            return out;
        }
        // fronteiras entre ações vizinhas
        List<Span> tokens = new ArrayList<Span>();
        Matcher tm = Pattern.compile("\\S+").matcher(text);
        while (tm.find()) {
            Span sp = new Span();
            sp.start = tm.start(); sp.end = tm.end(); sp.text = tm.group();
            tokens.add(sp);
        }
        int[] boundary = new int[Math.max(0, monies.size() - 1)];
        for (int i = 0; i + 1 < monies.size(); i++) {
            int from = monies.get(i).end;
            int to = monies.get(i + 1).start;
            int b = -1;
            for (Span tok : tokens) {
                if (tok.start < from || tok.end > to) continue;
                if (tok.text.equals("e") || tok.text.equals("mas")
                        || tok.text.equals("porem")) { b = tok.start; break; }
            }
            if (b < 0) {
                for (Span tok : tokens) {
                    if (tok.start < from || tok.end > to) continue;
                    if (isPositiveVerbToken(tok.text)) { b = tok.start; break; }
                }
            }
            boundary[i] = b >= 0 ? b : (from + to) / 2;
        }
        for (int i = 0; i < monies.size(); i++) {
            int territoryStart = i == 0 ? 0 : boundary[i - 1];
            int territoryEnd = i + 1 < monies.size()
                    ? boundary[i] : Integer.MAX_VALUE;
            TimeHit best = null;
            int bestDist = Integer.MAX_VALUE;
            for (TimeHit h : hits) {
                if (h.start < territoryStart || h.start >= territoryEnd) {
                    continue;
                }
                int d = timeDistance(text, h, monies.get(i));
                boolean better = best == null
                        || (h.dayLevel() && !best.dayLevel())
                        || (h.dayLevel() == best.dayLevel() && d < bestDist);
                if (better) { best = h; bestDist = d; }
            }
            if (best != null) {
                out.get(i).hit = best;
            } else if (i > 0 && out.get(i - 1).hit != null) {
                out.get(i).hit = out.get(i - 1).hit;
                out.get(i).inherited = true;
            }
        }
        return out;
    }

    static void applyTime(Action a, String text, MoneyHit money,
            TimeAssignment ta, List<TimeHit> hits) {
        if (ta == null || ta.hit == null) return;
        TimeHit h = ta.hit;
        a.period = h.period;
        a.dayOffset = h.dayOffset;
        a.hasDayOffset = h.hasDayOffset;
        a.weekday = h.weekday;
        a.weekdayDirection = h.weekdayDirection;
        a.explicitDay = h.explicitDay;
        a.explicitMonth = h.explicitMonth;
        a.explicitYear = h.explicitYear;
        a.timeInherited = ta.inherited;
        // "mes passado dia 5" / "dia 5 em dezembro": o mês vem do
        // contexto vizinho quando a data só citou o dia.
        if (a.explicitDay > 0 && a.explicitMonth == 0 && money != null) {
            for (TimeHit other : hits) {
                if (other == h || other.dayLevel()) continue;
                if (timeDistance(text, other, money) > 8) continue;
                if (other.explicitMonth > 0) {
                    a.explicitMonth = other.explicitMonth;
                    a.period = PeriodKind.MES_NOMEADO;
                    break;
                }
                if (other.period == PeriodKind.MES_PASSADO
                        || other.period == PeriodKind.MES) {
                    Calendar cal = Calendar.getInstance();
                    int month = cal.get(Calendar.MONTH) + 1;
                    int year = cal.get(Calendar.YEAR);
                    if (other.period == PeriodKind.MES_PASSADO) {
                        month--;
                        if (month == 0) { month = 12; year--; }
                    }
                    a.explicitMonth = month;
                    a.explicitYear = year;
                    a.period = PeriodKind.MES_NOMEADO;
                    break;
                }
            }
        }
    }

    static String maskSpans(String text, List<? extends Span> spans) {
        char[] chars = text.toCharArray();
        for (Span s : spans) {
            for (int i = s.start; i < Math.min(s.end, chars.length); i++) {
                chars[i] = ' ';
            }
        }
        return new String(chars);
    }

    // ---------- negação / cancelamento / já registrado ----------

    static final int SUPPRESS_CANCEL = 0;
    static final int SUPPRESS_ALREADY = 1;
    static final int SUPPRESS_NEGATED = 2;

    static class Clause extends Span {
        int kind = SUPPRESS_CANCEL;
    }

    static boolean isPositiveVerbToken(String tok) {
        String[] verbs = {"gastei", "paguei", "recebi", "ganhei", "comprei",
            "guardei", "vendi", "faturei", "transferi", "mandei", "quitei",
            "torrei", "desembolsei", "pedi", "almociei", "jantei", "lanchei",
            "registra", "lanca", "anota", "adiciona", "coloca", "salva",
            "marca", "cadastra", "cancela", "desconsidera",
            "foi", "deu", "pago", "entrou", "caiu", "saiu", "recebo"};
        for (String v : verbs) if (v.equals(tok)) return true;
        return false;
    }

    static boolean isMoneyToken(String tok) {
        return tok.matches("(r\\$)?\\d[\\d.,/]*");
    }

    /**
     * Cláusulas que mandam não lançar, com escopo próprio: a
     * cláusula vai do "não registra/já registrei/não gastei" até
     * antes do próximo verbo de ação vizinha, então "não registra
     * os 40 da farmácia, gastei 20 no mercado" suprime só os 40 e
     * "gastei 50 mas não lança" suprime o 50 anterior.
     */
    static List<Clause> suppressionClauses(String text) {
        Object[][] patterns = {
            {SUPPRESS_ALREADY, "\\bja\\s+(registrei|lancei|anotei|adicionei|coloquei|salvei|marquei|cadastrei)\\b"},
            {SUPPRESS_ALREADY, "\\bja\\s+(esta|foi)\\s+(registrado|lancado|anotado|salvo|cadastrado)\\b"},
            {SUPPRESS_ALREADY, "\\b(registrado|lancado|anotado)\\s+ja\\b"},
            {SUPPRESS_CANCEL, "\\bnao\\s+(registra|registre|registrar|lanca|lance|lancar|anota|anote|anotar|adiciona|adicione|adicionar|coloca|coloque|colocar|salva|salve|salvar|marca|marque|marcar|cadastra|cadastre|cadastrar|poe|bota|bote)\\b"},
            {SUPPRESS_CANCEL, "\\bnao\\s+(precisa|preciso|quero|vai|era\\s+para)\\s+(registrar|lancar|anotar|adicionar|colocar|salvar|marcar|cadastrar)\\b"},
            {SUPPRESS_CANCEL, "\\bsem\\s+(registrar|lancar|anotar|adicionar)\\b"},
            {SUPPRESS_CANCEL, "\\b(cancela|cancelar|desconsidera|desconsiderar)\\b"},
            {SUPPRESS_CANCEL, "\\b(esquece|esquecer)\\s+(isso|esse|essa|os|as|o|a|tudo|valor)\\b"},
            {SUPPRESS_CANCEL, "\\b(apaga|apagar|remove|remover|exclui|excluir)\\s+(isso|esse|essa|os|as|o|a)\\b"},
            {SUPPRESS_CANCEL, "\\bdeixa\\s+(isso\\s+para\\s+la|para\\s+la|quieto)\\b"},
            {SUPPRESS_NEGATED, "\\b(nao|nem|nunca|jamais)\\s+(gastei|paguei|recebi|ganhei|comprei|guardei|vendi|faturei|transferi|mandei|quitei|torrei|desembolsei|almociei|jantei|lanchei|foi|deu|entrou|caiu|saiu)\\b"},
        };
        List<Clause> raw = new ArrayList<Clause>();
        for (Object[] row : patterns) {
            Matcher m = Pattern.compile((String) row[1]).matcher(text);
            while (m.find()) {
                Clause c = new Clause();
                c.kind = (Integer) row[0];
                c.start = m.start(); c.end = m.end(); c.text = m.group();
                raw.add(c);
            }
        }
        Collections.sort(raw, new Comparator<Clause>() {
            public int compare(Clause a, Clause b) { return a.start - b.start; }
        });
        // tokens com posição, para fechar o escopo de cada cláusula
        List<Span> tokens = new ArrayList<Span>();
        Matcher tm = Pattern.compile("\\S+").matcher(text);
        while (tm.find()) {
            Span s = new Span();
            s.start = tm.start(); s.end = tm.end(); s.text = tm.group();
            tokens.add(s);
        }
        List<Clause> out = new ArrayList<Clause>();
        for (Clause c : raw) {
            boolean overlaps = false;
            for (Clause kept : out) {
                if (c.start < kept.end && c.end > kept.start) overlaps = true;
            }
            if (overlaps) continue;
            int end = c.end;
            int consumed = 0;
            boolean refSeen = false;
            for (int i = 0; i < tokens.size(); i++) {
                Span tok = tokens.get(i);
                if (tok.start < c.end) continue;
                if (consumed >= 9) break;
                String word = tok.text;
                String next = i + 1 < tokens.size() ? tokens.get(i + 1).text : "";
                if (isPositiveVerbToken(word)) break;
                if ((word.equals("nao") || word.equals("nem")
                        || word.equals("ja"))
                        && (isPositiveVerbToken(next)
                        || next.matches("registrei|lancei|anotei|gastei|paguei|recebi|ganhei|comprei"))) {
                    break;
                }
                if (word.equals("e") || word.equals("mas")
                        || word.equals("porem")) {
                    boolean articleNext = next.equals("a") || next.equals("o")
                            || next.equals("as") || next.equals("os");
                    if (isPositiveVerbToken(next) || isMoneyToken(next)
                            || (refSeen && !articleNext)) break;
                }
                if (isMoneyToken(word)) {
                    if (refSeen) break;
                    refSeen = true;
                }
                end = tok.end;
                consumed++;
            }
            c.end = end;
            c.text = text.substring(c.start, c.end);
            out.add(c);
        }
        return out;
    }

    // ---------- pergunta de saldo com vocativo ----------

    /**
     * "qual o valor disponível" / "como tá o disponível" viram o
     * texto que a MainActivity reconhece como saldo ("quanto
     * tenho" / "saldo"), sem roubar pergunta de gasto/entrada.
     */
    static void normalizeSaldoQuestions(Result r) {
        for (Question q : r.questions) {
            String t = q.text;
            if (!t.contains("disponivel")) continue;
            if (t.contains("quanto tenho") || t.contains("saldo")
                    || t.contains("sobr") || t.contains("restou")
                    || t.contains("gastei") || t.contains("recebi")
                    || t.contains("entrou") || t.contains("saiu")) continue;
            String suffix = t.contains("esse mes") ? " esse mes"
                    : t.contains("essa semana") ? " essa semana"
                    : t.contains("hoje") ? " hoje" : "";
            q.text = "quanto tenho disponivel" + suffix;
        }
    }

    /**
     * "me diz meu saldo" (sem palavra de pergunta) ainda é pergunta
     * de saldo. Devolve o trecho para mascarar, ou null. Saldo
     * citado com valor ("meu saldo é 300") é afirmação, não
     * pergunta, e fica para o statedBalance.
     */
    static Span saldoPhraseSpan(String actionText) {
        Matcher m = Pattern.compile(
                "\\b(meu saldo|saldo disponivel|saldo atual|valor disponivel|quanto tenho disponivel)\\b")
                .matcher(actionText);
        if (!m.find()) return null;
        String after = actionText.substring(m.end(),
                Math.min(actionText.length(), m.end() + 14)).trim();
        if (after.matches("(e\\s+)?(r\\$\\s*)?\\d.*")) return null;
        Span s = new Span();
        s.start = m.start(); s.end = m.end(); s.text = m.group();
        return s;
    }

    public static Result parse(String message) {
        return parse(message, ResolveMode.NONE);
    }

    /**
     * resolveMode: "" normal, "soma" junta dois valores da mesma
     * categoria num lançamento só, "separado" lança os dois separados.
     * É a resposta do usuário ao esclarecimento, nunca chute do parser.
     */
    public static Result parse(String message, ResolveMode resolveMode) {
        if (resolveMode == null) resolveMode = ResolveMode.NONE;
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
        // "me diz meu saldo": sem palavra de pergunta, ainda é
        // pergunta de saldo; o trecho sai do texto de ação.
        boolean hasSaldoQuestion = false;
        for (Question q : r.questions) {
            if (q.text.contains("saldo") || q.text.contains("disponivel")
                    || q.text.contains("quanto tenho")) hasSaldoQuestion = true;
        }
        if (!hasSaldoQuestion) {
            Span saldo = saldoPhraseSpan(actionText);
            if (saldo != null) {
                Question q = new Question();
                q.text = "quanto tenho disponivel";
                q.position = saldo.start;
                r.questions.add(q);
                Collections.sort(r.questions, new Comparator<Question>() {
                    public int compare(Question a, Question b) {
                        return a.position - b.position;
                    }
                });
                List<Span> one = new ArrayList<Span>();
                one.add(saldo);
                actionText = maskSpans(actionText, one);
            }
        }
        normalizeSaldoQuestions(r);
        // conectores fracos não carregam sentido financeiro
        // ("depois de amanhã" é tempo, não conector: fica)
        actionText = (" " + actionText + " ")
                .replaceAll("\\s+(e mais|mais|tambem|ai|entao|depois(?!\\s+de\\s+amanha))\\s+", " ")
                .replaceAll("\\s+", " ").trim();

        // negação/cancelamento/já registrado: cláusula mascarada
        // não gera ação nem rouba categoria/verbo da ação vizinha;
        // o alvo suprimido é resolvido abaixo, com sinal explícito.
        List<Clause> clauses = suppressionClauses(actionText);
        List<Span> barriers = new ArrayList<Span>(clauses);
        for (Clause c : clauses) {
            if (c.kind == SUPPRESS_ALREADY) r.alreadyRegistered = true;
            else if (c.kind == SUPPRESS_NEGATED) r.negated = true;
            else r.cancelled = true;
        }
        String masked = maskSpans(actionText, barriers);
        // data explícita mascarada: "05/12" não vira valor 5 e 12
        List<TimeHit> dates = explicitDateHits(masked);
        String masked2 = maskSpans(masked, dates);
        List<TimeHit> timeHits = timeHits(masked2, dates);

        // saldo citado não é lançamento: "estou com 300 paguei 45"
        Matcher balance = Pattern.compile(
            "\\b(estou com|estava com|tenho|saldo de|saldo e)\\s+(r\\$\\s*)?(\\d[\\d.,]*)")
            .matcher(masked2);
        List<MoneyHit> mainMonies = moneyHits(masked2);
        MoneyHit stated = null;
        if (balance.find() && !masked2.contains("tenho que")) {
            String beforeBalance = masked2.substring(
                    Math.max(0, balance.start() - 6), balance.start()).trim();
            boolean negatedBalance = beforeBalance.endsWith("nao")
                    || beforeBalance.endsWith("nem");
            for (MoneyHit h : mainMonies) {
                if (h.start >= balance.start() && h.start < balance.end() + 2) {
                    stated = h;
                    // "não tenho 300" não é saldo citado nem gasto:
                    // o valor sai dos candidatos com sinal de negação
                    if (negatedBalance) r.negated = true;
                    else r.statedBalanceCents = h.cents;
                    break;
                }
            }
        }
        if (stated != null) mainMonies.remove(stated);

        List<CatHit> cats = categoryHits(masked2);
        List<VerbHit> verbs = verbHits(masked2);

        // resolve o alvo de cada cláusula de supressão
        List<MoneyHit> suppressedMain = new ArrayList<MoneyHit>();
        List<MoneyHit> suppressedRefs = new ArrayList<MoneyHit>();
        for (Clause clause : clauses) {
            String clauseText = actionText.substring(clause.start, clause.end);
            List<MoneyHit> refs = moneyHits(clauseText);
            for (MoneyHit ref : refs) {
                ref.start += clause.start;
                ref.end += clause.start;
            }
            List<CatHit> clauseCats = categoryHits(clauseText);
            String clauseLabel = clauseCats.isEmpty() ? "" : clauseCats.get(0).label;
            String clauseCategory = clauseCats.isEmpty()
                    ? null : clauseCats.get(0).category;
            if (!refs.isEmpty()) {
                for (MoneyHit ref : refs) {
                    // referência a valor já citado ("gastei 40 na
                    // farmácia, não registra os 40") suprime o
                    // lançamento anterior, sem contar o valor 2x;
                    // categoria citada diferente não casa.
                    MoneyHit target = null;
                    for (int pass = 0; pass < 2 && target == null; pass++) {
                        for (MoneyHit cand : mainMonies) {
                            if (cand.start >= clause.start
                                    || cand.cents != ref.cents
                                    || suppressedMain.contains(cand)) continue;
                            CatHit candCat = nearestCat(masked2, cats, cand);
                            boolean sameCat = candCat != null
                                    && clauseCategory != null
                                    && candCat.category.equals(clauseCategory);
                            boolean noCat = candCat == null
                                    || clauseCategory == null;
                            if (pass == 0 ? !sameCat : !noCat) continue;
                            if (target == null || cand.start > target.start) {
                                target = cand;
                            }
                        }
                    }
                    if (target != null) {
                        suppressedMain.add(target);
                        CatHit targetCat = nearestCat(masked2, cats, target);
                        r.suppressedValues.add(target.cents);
                        r.suppressedLabels.add(!clauseLabel.isEmpty()
                                ? clauseLabel
                                : targetCat != null ? targetCat.label : "");
                    } else {
                        suppressedRefs.add(ref);
                        r.suppressedValues.add(ref.cents);
                        r.suppressedLabels.add(clauseLabel);
                    }
                }
            } else if (clauseText.matches(".*\\b(tudo|todos|todas)\\b.*")
                    && clause.kind != SUPPRESS_NEGATED) {
                for (MoneyHit cand : mainMonies) {
                    if (cand.start < clause.start
                            && !suppressedMain.contains(cand)) {
                        suppressedMain.add(cand);
                        CatHit candCat = nearestCat(masked2, cats, cand);
                        r.suppressedValues.add(cand.cents);
                        r.suppressedLabels.add(candCat != null
                                ? candCat.label : clauseLabel);
                    }
                }
            } else if (clauseCategory != null) {
                MoneyHit target = null;
                for (MoneyHit cand : mainMonies) {
                    if (cand.start >= clause.start
                            || suppressedMain.contains(cand)) continue;
                    CatHit candCat = nearestCat(masked2, cats, cand);
                    if (candCat != null
                            && candCat.category.equals(clauseCategory)
                            && (target == null || cand.start > target.start)) {
                        target = cand;
                    }
                }
                if (target != null) {
                    suppressedMain.add(target);
                    r.suppressedValues.add(target.cents);
                    r.suppressedLabels.add(clauseLabel);
                }
            } else if (clause.kind != SUPPRESS_NEGATED) {
                // cancelamento posterior sem valor citado:
                // "gastei 50 mas não lança", "recebi 500, já registrei"
                MoneyHit target = null;
                for (MoneyHit cand : mainMonies) {
                    if (cand.start < clause.start
                            && !suppressedMain.contains(cand)
                            && (target == null || cand.start > target.start)) {
                        target = cand;
                    }
                }
                if (target != null) {
                    suppressedMain.add(target);
                    CatHit targetCat = nearestCat(masked2, cats, target);
                    r.suppressedValues.add(target.cents);
                    r.suppressedLabels.add(targetCat != null
                            ? targetCat.label : "");
                }
            }
        }
        r.suppressedCount = r.suppressedValues.size();
        List<MoneyHit> monies = new ArrayList<MoneyHit>();
        for (MoneyHit h : mainMonies) {
            if (!suppressedMain.contains(h)) monies.add(h);
        }
        // todo valor citado aparece: ação, suprimido ou ambiguidade
        List<MoneyHit> allMonies = new ArrayList<MoneyHit>(mainMonies);
        allMonies.addAll(suppressedRefs);
        Collections.sort(allMonies, new Comparator<MoneyHit>() {
            public int compare(MoneyHit a, MoneyHit b) { return a.start - b.start; }
        });
        for (MoneyHit h : allMonies) r.allValues.add(h.cents);
        if (r.statedBalanceCents > 0) r.allValues.add(0, r.statedBalanceCents);

        // pergunta pura ou lista de categorias em pergunta: caminho normal
        boolean hasActionVerb = false;
        for (VerbHit v : verbs) if (v.type != ActionType.AMBIGUOUS) hasActionVerb = true;
        if (monies.isEmpty() && !hasActionVerb) {
            if (r.hasSuppressed()) r.handled = true;
            return r;
        }
        if (monies.isEmpty() && !r.questions.isEmpty() && !hasActionVerb) {
            if (r.hasSuppressed()) r.handled = true;
            return r;
        }

        // dois valores disputando uma categoria só:
        // "gastei 25 e 30 no mercado" e "mercado 25 30"
        if (monies.size() >= 2 && cats.size() == 1 && resolveMode == ResolveMode.NONE
                && !crossesBarrier(barriers, cats.get(0).start,
                        monies.get(0).start)) {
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
                r.ambiguityKind = AmbiguityKind.VALORES_MESMA_CATEGORIA;
                r.ambiguityDetail = only.label;
                for (MoneyHit h : monies) r.ambiguityValues.add(h.cents);
                return r;
            }
        }

        List<CatHit> assignedCats = assignCategories(masked2, monies, cats, barriers);
        List<TimeAssignment> timeAssignments = assignTimes(masked2, monies, timeHits);
        Action previous = null;
        for (int mi = 0; mi < monies.size(); mi++) {
            MoneyHit money = monies.get(mi);
            CatHit bestCat = assignedCats.get(mi);
            if (bestCat == null && resolveMode != ResolveMode.NONE) {
                // resposta "soma"/"separado": reaproveita a categoria
                // disputada para o segundo valor, como o usuário mandou
                int bestDist = Integer.MAX_VALUE;
                for (CatHit c : cats) {
                    if (crossesBarrier(barriers, c.start, money.start)) continue;
                    int dist = catDistance(masked2, c, money);
                    if (dist < bestDist) { bestDist = dist; bestCat = c; }
                }
                if (bestDist > 4) bestCat = null;
            }

            // verbo real mais próximo antes; "pix" só é sinal ambíguo
            // quando nenhum verbo de verdade acompanha o valor
            VerbHit verb = null;
            for (VerbHit v : verbs) {
                if (v.type == ActionType.AMBIGUOUS) continue;
                // verbo do outro lado de cláusula suprimida não
                // comanda este valor ("recebi 40, não registra,
                // 20 no mercado" o 20 é gasto pelo par implícito)
                if (crossesBarrier(barriers, v.end, money.start)) continue;
                if (v.end <= money.start
                        && (verb == null || v.start > verb.start)) verb = v;
            }
            boolean verbFar = verb != null
                    && tokenDistance(masked2, verb.end, money.start) > 7;
            if (verb == null || verbFar) {
                for (VerbHit v : verbs) {
                    if (v.type == ActionType.AMBIGUOUS) continue;
                    if (v.start >= money.end
                            && tokenDistance(masked2, money.end, v.start) <= 4) {
                        verb = v; verbFar = false; break;
                    }
                }
            }
            if (verb == null || verbFar) {
                for (VerbHit v : verbs) {
                    if (v.type != ActionType.AMBIGUOUS) continue;
                    if (Math.abs(v.start - money.start) <= 24) {
                        verb = v; verbFar = false; break;
                    }
                }
            }

            Action a = new Action();
            a.cents = money.cents;
            a.position = money.start;
            applyTime(a, masked2, money, timeAssignments.get(mi), timeHits);
            a.source = money.raw;

            boolean pairStartsNew = bestCat != null && bestCat.end <= money.start
                    && previous != null && mi > 0;
            if (verb != null && !verbFar && verb.type != ActionType.AMBIGUOUS
                    && !(pairStartsNew && verb.income && !incomeCategory(bestCat.categoryKind)
                    && previous != null && verb.start < previous.position)) {
                a.type = verb.type;
                a.income = verb.income;
                if (verb.type == ActionType.COMMAND) {
                    if (bestCat == null) {
                        r.handled = true;
                        r.ambiguityKind = AmbiguityKind.DIRECAO;
                        r.ambiguityValues.add(money.cents);
                        r.actions.clear();
                        return r;
                    }
                    a.income = incomeCategory(bestCat.categoryKind);
                    a.type = a.income ? ActionType.INCOME : ActionType.EXPENSE;
                    a.implicitVerb = true;
                }
            } else if (bestCat != null) {
                // verbo implícito: "mercado 50", "50 na farmácia",
                // "recebi 900 aluguel 650" (par novo vira gasto)
                a.income = incomeCategory(bestCat.categoryKind);
                a.type = a.income ? ActionType.INCOME : ActionType.EXPENSE;
                a.implicitVerb = true;
            } else if (verb != null && verb.type == ActionType.AMBIGUOUS) {
                // "pix 50 da Maria" sem dizer se entrou ou saiu
                String around = masked2.substring(
                        Math.max(0, money.start - 20),
                        Math.min(masked2.length(), money.end + 24));
                if (around.contains(" para ") || around.contains(" pro ")) {
                    a.type = ActionType.EXPENSE; a.income = false;
                } else {
                    r.handled = true;
                    r.ambiguityKind = AmbiguityKind.DIRECAO;
                    r.ambiguityValues.add(money.cents);
                    r.actions.clear();
                    return r;
                }
            } else {
                r.handled = true;
                r.ambiguityKind = AmbiguityKind.VALOR_SEM_CONTEXTO;
                r.ambiguityValues.add(money.cents);
                r.actions.clear();
                return r;
            }

            if (bestCat != null) {
                bestCat.claimed = true;
                a.setCategory(bestCat.category);
                a.description = bestCat.label;
            } else {
                a.setCategory(a.income ? "Salário/Freela" : "Outros");
                a.description = a.income ? "Entrada pelo Bibo" : "Outros";
                // pessoa citada: "recebi 500 da maria", "paguei 200 para o joao"
                Matcher person = Pattern.compile(
                    "\\b(?:da|do|de|para o|para a|para)\\s+([a-z]{3,})\\b")
                    .matcher(masked2.substring(money.end,
                            Math.min(masked2.length(), money.end + 28)));
                if (person.find()) {
                    String name = person.group(1);
                    String[] stop = {"mercado","farmacia","conta","luz","agua",
                        "internet","aluguel","freela","trabalho","caixinha","pix"};
                    boolean isStop = false;
                    for (String s : stop) if (s.equals(name)) isStop = true;
                    if (!isStop) {
                        a.description = Character.toUpperCase(name.charAt(0))
                                + name.substring(1);
                        if (!a.income) a.setCategory("Outros");
                    }
                }
            }
            if (masked2.contains("caixinha")
                    && (a.type == ActionType.BOX_SAVE || a.type == ActionType.BOX_WITHDRAW)) {
                a.setCategory("Caixinha");
                a.description = a.type == ActionType.BOX_SAVE
                        ? "Guardado na caixinha" : "Retirada da caixinha";
            }
            // soma pedida pelo usuário junta no lançamento anterior
            if (resolveMode == ResolveMode.SUM && previous != null
                    && previous.description.equals(a.description)
                    && previous.type == a.type) {
                previous.cents += a.cents;
            } else {
                r.actions.add(a);
                previous = a;
            }
        }

        // ação sem valor no meio de outras: "paguei a luz recebi 500"
        // vira fixo sem valor para o app casar com o custo cadastrado;
        // verbo financeiro solto sem valor nenhum não some em silêncio.
        // valor suprimido não ressuscita como fixo sem valor
        if (monies.isEmpty() && hasActionVerb && r.questions.isEmpty()
                && suppressedMain.isEmpty()) {
            for (VerbHit v : verbs) {
                if (v.type == ActionType.EXPENSE && !cats.isEmpty()) {
                    Action a = new Action();
                    a.type = ActionType.FIXED; a.income = false; a.cents = -1;
                    a.setCategory(cats.get(0).category);
                    a.description = cats.get(0).label;
                    a.position = v.start;
                    MoneyHit anchor = new MoneyHit();
                    anchor.start = v.start; anchor.end = v.end;
                    List<MoneyHit> one = new ArrayList<MoneyHit>();
                    one.add(anchor);
                    applyTime(a, masked2, anchor,
                            assignTimes(masked2, one, timeHits).get(0), timeHits);
                    r.actions.add(a);
                    break;
                }
            }
            if (r.actions.isEmpty()) {
                if (r.hasSuppressed()) r.handled = true;
                return r;
            }
        }

        if (!r.actions.isEmpty() || r.hasAmbiguity()
                || r.hasSuppressed()) r.handled = true;
        return r;
    }
}
