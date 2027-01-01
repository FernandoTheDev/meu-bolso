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

    // 1.9.0: regex pré-compiladas com cache limitado. O parser
    // compilava dezenas de padrões por frase; padrão é imutável e
    // thread-safe, matcher continua novo por uso.
    private static final java.util.Map<String, Pattern> PATTERN_CACHE =
            new java.util.concurrent.ConcurrentHashMap<String, Pattern>();

    static Pattern pattern(String regex) {
        Pattern p = PATTERN_CACHE.get(regex);
        if (p == null) {
            if (PATTERN_CACHE.size() > 512) PATTERN_CACHE.clear();
            p = Pattern.compile(regex);
            PATTERN_CACHE.put(regex, p);
        }
        return p;
    }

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
        /** Período passado sem dia ("mês passado"): não vira hoje. */
        public boolean dateImprecise = false;
        /** Parcelas citadas ("3 parcelas de 50"): 0 = não é parcelado. */
        public int installments = 0;
        public boolean implicitVerb = false;
        public String verbWord = "";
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
        /** Hipótese/simulação: ações são cenário, nunca proposta. */
        public boolean simulation = false;
        /** Autocorreção aplicada ("quer dizer 35"): valor antigo fora. */
        public boolean corrected = false;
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
        Matcher m = pattern("[A-Za-zÀ-ÿ]+|[^A-Za-zÀ-ÿ]+").matcher(s);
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
            } else if ((c == '.' || c == ',' || c == '/' || c == ':')
                    && i > 0 && i + 1 < n.length()
                    && Character.isDigit(n.charAt(i - 1))
                    && Character.isDigit(n.charAt(i + 1))) {
                out.append(c);
            } else {
                out.append(' ');
            }
        }
        return out.toString().replaceAll("([a-z])\\1{2,}", "$1")
                .replaceAll("\\s+", " ").trim();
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
        {"Alimentação/Delivery", "Café", "cafezinho", "cafeteria", "cafes", "cafe"},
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
        {"Compras online", "Roupa", "roupa", "tenis", "sapato", "camisetas", "camiseta",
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
        {"caixinha_retirar", "tirei da caixinha", "retirei da caixinha", "saquei da caixinha", "tira da caixinha", "tirar da caixinha", "retirar da caixinha", "sacar da caixinha", "tira", "retirar", "tirar"},
        {"entrada", "devolveram", "reembolsaram", "estornaram", "ressarciram", "recebi", "ganhei", "entrou", "caiu", "vendi", "faturei", "lucrei", "recebo", "receber", "entrada"},
        {"gasto", "devolvi", "devolver", "gastei", "paguei", "comprei", "saiu", "torrei", "quitei", "transferi", "mandei", "desembolsei", "pedi", "almociei", "jantei", "lanchei", "esta pago", "ta pago", "pago", "foi", "deu", "gastar", "pagar", "comprar", "gasto"},
        {"comando", "adiciona", "adicionar", "lanca", "lancar", "registra", "anota", "coloca"},
        {"ambiguo", "movimentei", "mexi", "pix"}
    };

    static List<MoneyHit> moneyHits(String text) {
        List<MoneyHit> out = new ArrayList<MoneyHit>();
        Pattern p = pattern(
            "(r\\$\\s*)?(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?"
            + "|\\d+\\.\\d{2}(?!\\d)|\\d+(?:,\\d{1,2})?)"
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
            // centavos em long, sem double: decimal com vírgula ou
            // ponto de 2 casas ("1000.50"), milhar com ponto de 3
            long cents = parseMoneyToken(num);
            if (cents < 0) continue;
            if (mult != null && (mult.equals("mil") || mult.equals("k"))) {
                cents *= 1000;
            }
            if (mult != null && mult.startsWith("milh")) cents *= 1000000;
            boolean currency = m.group(1) != null || mult != null || num.contains(",");
            if (!currency && cents >= 202000 && cents <= 203500
                    && (before.trim().endsWith("em") || before.contains("ano"))) continue;
            if (cents > 10000000000000L) continue; // teto anti-overflow
            MoneyHit h = new MoneyHit();
            h.cents = cents;
            h.start = m.start(); h.end = m.end(); h.raw = m.group();
            if (h.cents > 0) out.add(h);
        }
        // valores por extenso: "cinquenta no mercado", "mil e meio",
        // "dois mil e quinhentos", "vinte e cinco e cinquenta" (25,50)
        if (out.isEmpty()) {
            Map<String, Long> small = new HashMap<String, Long>();
            String[][] smallPairs = {{"um","1"},{"dois","2"},{"tres","3"},
                {"quatro","4"},{"cinco","5"},{"seis","6"},{"sete","7"},
                {"oito","8"},{"nove","9"},{"dez","10"},{"onze","11"},
                {"doze","12"},{"treze","13"},{"quatorze","14"},{"quinze","15"},
                {"vinte","20"},{"trinta","30"},{"quarenta","40"},
                {"cinquenta","50"},{"sessenta","60"},{"setenta","70"},
                {"oitenta","80"},{"noventa","90"},{"cem","100"},
                {"cento","100"},{"duzentos","200"},{"trezentos","300"},
                {"quatrocentos","400"},{"quinhentos","500"},
                {"seiscentos","600"},{"setecentos","700"},
                {"oitocentos","800"},{"novecentos","900"}};
            for (String[] pair : smallPairs) {
                small.put(pair[0], Long.parseLong(pair[1]));
            }
            String word = "(um|dois|tres|quatro|cinco|seis|sete|oito|nove|dez"
                    + "|onze|doze|treze|quatorze|quinze|vinte|trinta|quarenta"
                    + "|cinquenta|sessenta|setenta|oitenta|noventa|cem|cento"
                    + "|duzentos|trezentos|quatrocentos|quinhentos|seiscentos"
                    + "|setecentos|oitocentos|novecentos)";
            // "mil e meio" = 1500; "dois mil e meio" = 2500
            Matcher mm = pattern(
                    "\\b(?:" + word + "\\s+)?mil\\s+e\\s+meio\\b")
                    .matcher(text);
            while (mm.find()) {
                long base = mm.group(1) != null ? small.get(mm.group(1)) : 1;
                MoneyHit h = new MoneyHit();
                h.cents = (base * 1000 + 500) * 100;
                h.start = mm.start(); h.end = mm.end(); h.raw = mm.group();
                out.add(h);
            }
            // "dois milhoes", "tres mil", "dois mil e quinhentos"
            mm = pattern(
                    "\\b" + word + "\\s+(milhoes|milhao|mil)\\b"
                    + "(?:\\s+e\\s+" + word + ")?").matcher(text);
            while (mm.find()) {
                boolean overlap = false;
                for (MoneyHit h : out) {
                    if (mm.start() < h.end && mm.end() > h.start) overlap = true;
                }
                if (overlap) continue;
                long mult = mm.group(2).startsWith("milh") ? 1000000 : 1000;
                long v = small.get(mm.group(1)) * mult;
                if (mm.group(3) != null) v += small.get(mm.group(3));
                MoneyHit h = new MoneyHit();
                h.cents = v * 100;
                h.start = mm.start(); h.end = mm.end(); h.raw = mm.group();
                out.add(h);
            }
            // "vinte e cinco e cinquenta" = 25,50 (reais e centavos)
            mm = pattern(
                    "\\b(vinte|trinta|quarenta|cinquenta|sessenta|setenta"
                    + "|oitenta|noventa)\\s+e\\s+"
                    + "(um|dois|tres|quatro|cinco|seis|sete|oito|nove)"
                    + "\\s+e\\s+(dez|vinte|trinta|quarenta|cinquenta"
                    + "|sessenta|setenta|oitenta|noventa)\\b").matcher(text);
            while (mm.find()) {
                MoneyHit h = new MoneyHit();
                h.cents = (small.get(mm.group(1)) + small.get(mm.group(2))) * 100
                        + small.get(mm.group(3));
                h.start = mm.start(); h.end = mm.end(); h.raw = mm.group();
                out.add(h);
            }
        }
        if (out.isEmpty()) {
            Matcher wm = pattern(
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

    // padrões pré-compilados uma vez: compilar regex por categoria/
    // verbo a cada frase era a maior alocação do parser
    static final Pattern[][] CATEGORY_PATTERNS = compileRows(CATEGORIES, 2);
    static final Pattern[][] VERB_PATTERNS = compileRows(VERBS, 1);

    static Pattern[][] compileRows(String[][] rows, int from) {
        Pattern[][] out = new Pattern[rows.length][];
        for (int r = 0; r < rows.length; r++) {
            out[r] = new Pattern[Math.max(0, rows[r].length - from)];
            for (int i = from; i < rows[r].length; i++) {
                out[r][i - from] = pattern(
                        "\\b" + Pattern.quote(rows[r][i]) + "\\b");
            }
        }
        return out;
    }

    static List<CatHit> categoryHits(String text) {
        List<CatHit> out = new ArrayList<CatHit>();
        for (int r = 0; r < CATEGORIES.length; r++) {
            String[] row = CATEGORIES[r];
            for (int i = 2; i < row.length; i++) {
                Matcher m = CATEGORY_PATTERNS[r][i - 2].matcher(text);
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
        for (int r = 0; r < VERBS.length; r++) {
            String[] row = VERBS[r];
            for (int i = 1; i < row.length; i++) {
                Matcher m = VERB_PATTERNS[r][i - 1].matcher(text);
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
        // percentual em relato ("gastei 90 com 10% de desconto") é
        // entidade numérica, não calculadora: só desvia quando é
        // pergunta/cálculo sem verbo financeiro no passado.
        if ((t.contains("%") || t.contains("por cento"))
                && !pattern("\\b(gastei|recebi|paguei|ganhei|comprei|guardei|devolvi)\\b")
                        .matcher(t).find()) return true;
        if (pattern("\\b(posso|consigo|da para|vale a pena)\\b.*\\b(gastar|comprar|pagar)\\b").matcher(t).find()) return true;
        if (pattern("\\b(vou|vai|quero|preciso|pretendo)\\b.*\\b(pagar|gastar|comprar|receber|guardar|viajar)\\b").matcher(t).find()
                && !pattern("\\b(gastei|recebi|paguei|ganhei|comprei)\\b").matcher(t).find()) return true;
        // negação NÃO é bypass da mensagem inteira: "não gastei 50,
        // gastei 30" suprime só o 50 (ver cláusulas de supressão).
        if (t.contains("quanto custa") || t.contains("qual o preco")) return true;
        return false;
    }

    static class Span { int start; int end; String text; }

    static List<Span> questionSpans(String t) {
        List<Span> spans = new ArrayList<Span>();
        // pergunta invertida: "sobrou quanto", "deu quanto", "ficou quanto"
        Matcher inv = pattern(
            "\\b(sobrou|restou|ficou|deu|entrou|saiu)\\s+quanto\\b").matcher(t);
        while (inv.find()) {
            Span s = new Span(); s.start = inv.start(); s.end = inv.end();
            s.text = "quanto " + inv.group(1);
            if (inv.group(1).equals("deu") || inv.group(1).equals("ficou")) s.text = "quanto sobrou";
            spans.add(s);
        }
        Matcher m = pattern(
            "\\b(quanto|quantos|quantas|qual|quais|quem|onde|como|porque|quando)\\b").matcher(t);
        while (m.find()) {
            boolean inside = false;
            for (Span s : spans) if (m.start() >= s.start && m.start() < s.end) inside = true;
            if (inside) continue;
            int end = t.length();
            // a pergunta termina onde começa outra ação clara depois dela,
            // mas verbo dentro da própria pergunta ("quanto gastei") fica.
            Matcher next = pattern(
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

    /**
     * Identidade semântica de uma ação: o rótulo textual citado
     * ("padaria") é a identidade; a categoria normalizada
     * ("Mercado", onde padaria e mercado caem juntos) é só o
     * agrupamento. Exclusividade, negação e exceção resolvem pelo
     * rótulo quando algum candidato tem esse rótulo exato, e só
     * caem para a categoria quando nenhum tem ("só registra o
     * supermercado" casando com a ação dita "mercado"). Comparar
     * só categoria fazia "só a padaria" manter mercado+padaria e
     * "não lança o mercado" suprimir justamente a padaria.
     */
    static boolean identityMatches(CatHit candCat, String targetLabel,
            String targetCategory, boolean exactLabelExists) {
        if (candCat == null) return false;
        if (exactLabelExists) {
            return targetLabel != null
                    && targetLabel.equalsIgnoreCase(candCat.label);
        }
        return targetCategory != null
                && targetCategory.equals(candCat.category);
    }

    static boolean exactLabelExists(List<CatHit> assigned,
            String targetLabel) {
        if (targetLabel == null || targetLabel.isEmpty()) return false;
        for (CatHit c : assigned) {
            if (c != null && targetLabel.equalsIgnoreCase(c.label)) {
                return true;
            }
        }
        return false;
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
        if (monies.isEmpty() || cats.isEmpty()) return best;
        // DP sobre as duas listas ordenadas por posição: atribuição
        // ótima sem cruzamento. Complexidade de TEMPO O(n x m), com
        // n valores e m categorias — não é linear: cada célula da
        // tabela é visitada uma vez. O que ela substituiu era
        // exponencial (backtracking), que travava com lista de ~12
        // gastos numa mensagem só. Memória O(n x m) bytes para a
        // escolha de cada célula (necessária ao backtracking) mais
        // O(m) das duas linhas rolantes de atribuídos/custo.
        // A distância valor-categoria de cada célula é O(1): os
        // tokens do texto são indexados uma vez e cada valor/
        // categoria vira índice de token, em vez de substring+split
        // por célula (que tornava a DP O(n x m x comprimento)).
        int n = monies.size(), m = cats.size();
        List<Span> tokens = new ArrayList<Span>();
        Matcher tm = pattern("\\S+").matcher(text);
        while (tm.find()) {
            Span sp = new Span();
            sp.start = tm.start(); sp.end = tm.end(); sp.text = tm.group();
            tokens.add(sp);
        }
        // índice do primeiro token com início >= posição, e do
        // último token com fim <= posição, por busca binária
        int[] moneyTok = new int[n], moneyTokEnd = new int[n];
        int[] catTok = new int[m], catTokEnd = new int[m];
        for (int i = 0; i < n; i++) {
            moneyTok[i] = tokenIndexAt(tokens, monies.get(i).start);
            moneyTokEnd[i] = tokenIndexAt(tokens, monies.get(i).end - 1);
        }
        for (int j = 0; j < m; j++) {
            catTok[j] = tokenIndexAt(tokens, cats.get(j).start);
            catTokEnd[j] = tokenIndexAt(tokens, cats.get(j).end - 1);
        }
        byte[][] choice = new byte[n + 1][m + 1]; // 1 pula valor, 2 pula cat, 3 casa
        for (int i = 1; i <= n; i++) choice[i][0] = 1;
        for (int j = 1; j <= m; j++) choice[0][j] = 2;
        int[] prevA = new int[m + 1], prevC = new int[m + 1];
        int[] curA = new int[m + 1], curC = new int[m + 1];
        for (int i = 1; i <= n; i++) {
            curA[0] = 0; curC[0] = 0;
            for (int j = 1; j <= m; j++) {
                int bestA = prevA[j];
                int bestC = prevC[j];
                byte bestChoice = 1;
                if (curA[j - 1] > bestA
                        || (curA[j - 1] == bestA && curC[j - 1] < bestC)) {
                    bestA = curA[j - 1];
                    bestC = curC[j - 1];
                    bestChoice = 2;
                }
                CatHit cat = cats.get(j - 1);
                MoneyHit money = monies.get(i - 1);
                // tokens estritamente entre valor e categoria,
                // igual ao catDistance antigo, mas em O(1)
                int dist;
                if (cat.end <= money.start) {
                    dist = Math.max(0, moneyTok[i - 1] - catTokEnd[j - 1] - 1);
                } else if (cat.start >= money.end) {
                    dist = Math.max(0, catTok[j - 1] - moneyTokEnd[i - 1] - 1);
                } else {
                    dist = 0;
                }
                if (dist <= 4
                        && !crossesBarrier(barriers, cat.start, money.start)
                        && !crossesBarrier(barriers, cat.end, money.end)) {
                    int a = prevA[j - 1] + 1;
                    int c = prevC[j - 1] + dist;
                    if (a > bestA || (a == bestA && c <= bestC)) {
                        bestA = a;
                        bestC = c;
                        bestChoice = 3;
                    }
                }
                curA[j] = bestA;
                curC[j] = bestC;
                choice[i][j] = bestChoice;
            }
            int[] tmpA = prevA; prevA = curA; curA = tmpA;
            int[] tmpC = prevC; prevC = curC; curC = tmpC;
        }
        int i = n, j = m;
        while (i > 0 && j > 0) {
            if (choice[i][j] == 3) {
                best.set(i - 1, cats.get(j - 1));
                i--; j--;
            } else if (choice[i][j] == 2) {
                j--;
            } else {
                i--;
            }
        }
        return best;
    }

    /** Índice do token que contém a posição (ou do próximo token). */
    static int tokenIndexAt(List<Span> tokens, int pos) {
        int lo = 0, hi = tokens.size() - 1, ans = tokens.size();
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (tokens.get(mid).end > pos) { ans = mid; hi = mid - 1; }
            else lo = mid + 1;
        }
        return ans;
    }

    static boolean crossesBarrier(List<Span> barriers, int a, int b) {
        if (barriers == null) return false;
        int from = Math.min(a, b), to = Math.max(a, b);
        for (Span s : barriers) {
            if (s.start >= from && s.end <= to) return true;
            if (s.start < to && s.end > from
                    && !(s.start >= a && s.end <= b)
                    && !(s.start >= b && s.end <= a)) {
                if ((a <= s.start && b >= s.end)
                        || (b <= s.start && a >= s.end)) return true;
            }
        }
        return false;
    }

    // ---------- tempo por ação ----------

    static class TimeHit extends Span {
        boolean invalid = false;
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
    static List<TimeHit> explicitDateHits(String text, long nowMs) {
        List<TimeHit> out = new ArrayList<TimeHit>();
        String months = "(janeiro|fevereiro|marco|abril|maio|junho|julho|"
                + "agosto|setembro|outubro|novembro|dezembro)";
        Matcher m = pattern(
                "\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b").matcher(text);
        while (m.find()) {
            int d = Integer.parseInt(m.group(1));
            int mo = Integer.parseInt(m.group(2));
            if (d < 1 || d > 31 || mo < 1 || mo > 12) continue;
            int yr = m.group(3) != null ? Integer.parseInt(m.group(3)) : 0;
            if (yr > 0 && yr < 100) yr += 2000;
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            h.explicitDay = d; h.explicitMonth = mo;
            h.period = PeriodKind.MES_NOMEADO;
            h.explicitYear = yr;
            // 29/02/2026, 31/04: data que não existe nunca vira outra
            h.invalid = FinanceTime.resolveYearMonth(d, mo, yr, nowMs) == null;
            out.add(h);
        }
        m = pattern("\\bdia\\s+(\\d{1,2})(?:\\s+de\\s+" + months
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
            h.invalid = FinanceTime.resolveYearMonth(d, h.explicitMonth,
                    h.explicitYear, nowMs) == null;
            out.add(h);
        }
        m = pattern("\\b(\\d{1,2})\\s+de\\s+" + months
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
            h.invalid = FinanceTime.resolveYearMonth(d, h.explicitMonth,
                    h.explicitYear, nowMs) == null;
            out.add(h);
        }
        return out;
    }

    static int weekdayOffset(int weekday, int direction, long nowMs) {
        int today = FinanceTime.cal(nowMs).get(Calendar.DAY_OF_WEEK);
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
    static List<TimeHit> timeHits(String text, List<TimeHit> dates, long nowMs) {
        List<TimeHit> out = new ArrayList<TimeHit>(dates);
        // relativo de dia: específico antes de genérico
        String[][] relative = {
            {"depois de amanha", "2"}, {"antes de ontem", "-2"},
            {"anteontem", "-2"}, {"ontem", "-1"}, {"hoje", "0"},
            {"amanha", "1"}
        };
        for (String[] row : relative) {
            Matcher m = pattern("\\b" + row[0] + "\\b").matcher(text);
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
        Matcher m = pattern(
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
        m = pattern("\\b(proxima|proximo)\\s+" + days
                + "(?:\\s+feira)?\\b").matcher(text);
        while (m.find()) {
            if (overlapsAny(out, m.start(), m.end())) continue;
            TimeHit h = new TimeHit();
            h.start = m.start(); h.end = m.end(); h.text = m.group();
            for (int i = 0; i < dayNames.length; i++) {
                if (dayNames[i].equals(m.group(2))) h.weekday = i + 1;
            }
            h.weekdayDirection = 1;
            h.dayOffset = weekdayOffset(h.weekday, 1, nowMs);
            h.hasDayOffset = true;
            out.add(h);
        }
        m = pattern("\\b(?:(nesta|nessa)\\s+)?" + days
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
            h.dayOffset = weekdayOffset(h.weekday, h.weekdayDirection, nowMs);
            h.hasDayOffset = true;
            out.add(h);
        }
        // período grosso (sem dia exato)
        Object[][] periods = {
            {"semana retrasada", PeriodKind.SEMANA_RETRASADA},
            {"semana passada", PeriodKind.SEMANA_PASSADA},
            {"mes retrasado", PeriodKind.MES_RETRASADO},
            {"ultimos 7 dias", PeriodKind.DIAS_7},
            {"ultimos 15 dias", PeriodKind.DIAS_15},
            {"ultimos 30 dias", PeriodKind.DIAS_30},
            {"ultimos 60 dias", PeriodKind.DIAS_60},
            {"ultimos 90 dias", PeriodKind.DIAS_90},
            {"ultimos 365 dias", PeriodKind.DIAS_365},
            {"essa semana", PeriodKind.SEMANA},
            {"esta semana", PeriodKind.SEMANA},
            {"mes passado", PeriodKind.MES_PASSADO},
            {"esse mes", PeriodKind.MES},
            {"este mes", PeriodKind.MES},
            {"ano passado", PeriodKind.ANO_PASSADO},
            {"esse ano", PeriodKind.ANO},
        };
        for (Object[] row : periods) {
            Matcher pm = pattern("\\b" + row[0] + "\\b").matcher(text);
            while (pm.find()) {
                if (overlapsAny(out, pm.start(), pm.end())) continue;
                TimeHit h = new TimeHit();
                h.start = pm.start(); h.end = pm.end(); h.text = pm.group();
                h.period = (PeriodKind) row[1];
                out.add(h);
            }
        }
        // mês nomeado sem dia: "em dezembro gastei 500"
        m = pattern("\\bem\\s+(janeiro|fevereiro|marco|abril|maio|"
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
        Matcher tm = pattern("\\S+").matcher(text);
        while (tm.find()) {
            Span sp = new Span();
            sp.start = tm.start(); sp.end = tm.end(); sp.text = tm.group();
            tokens.add(sp);
        }
        int[] boundary = new int[Math.max(0, monies.size() - 1)];
        for (int i = 0; i + 1 < monies.size(); i++) {
            int from = monies.get(i).end;
            int to = monies.get(i + 1).start;
            int nextEnd = monies.get(i + 1).end;
            int afterNext = i + 2 < monies.size()
                    ? monies.get(i + 2).start : Integer.MAX_VALUE;
            boundary[i] = clauseBoundary(text, tokens, hits, from, to,
                    i == 0 ? 0 : boundary[i - 1], nextEnd, afterNext);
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

    /**
     * Fronteira semântica entre duas ações vizinhas, associação
     * temporal BIDIRECIONAL: marcador pode abrir a cláusula
     * seguinte ("ontem recebi 500 hoje paguei 200") ou fechar a
     * anterior ("recebi 500 ontem e paguei 200 hoje"), com vírgula,
     * conector ou nada no meio. Quem decide não é a posição
     * isolada do marcador, e sim o conjunto:
     * - ação anterior já tem tempo próprio antes do vão: o último
     *   marcador antes do verbo seguinte abre a seguinte;
     * - dois marcadores no vão: o primeiro fecha a anterior e o
     *   último abre a seguinte ("recebi 500 ontem hoje paguei 200");
     * - um marcador só no vão e a ação seguinte já tem marcador
     *   próprio depois do valor/categoria dela: o do vão fecha a
     *   anterior ("recebi 500 ontem e paguei 200 hoje",
     *   "recebi 1000 ontem paguei 250 de aluguel hoje");
     * - um marcador só, depois de conector e colado no verbo
     *   seguinte, sem tempo próprio da seguinte: abre a seguinte
     *   ("recebi 500 e hoje paguei 200");
     * - nos demais casos o marcador colado depois do valor/
     *   categoria anterior fecha a anterior.
     * Sem verbo (par implícito) vale a mesma leitura: marcador no
     * vão fecha a anterior, salvo se ela já tem tempo próprio ou
     * há dois marcadores, quando o último abre a seguinte
     * ("mercado 50 ontem farmácia 30 hoje").
     */
    static int clauseBoundary(String text, List<Span> tokens,
            List<TimeHit> hits, int from, int to, int prevTerritoryStart,
            int nextMoneyEnd, int afterNextMoneyStart) {
        // verbo que governa o próximo valor: último verbo do vão
        Span verb = null;
        for (Span tok : tokens) {
            if (tok.start < from || tok.end > to) continue;
            if (isPositiveVerbToken(tok.text)) verb = tok;
        }
        boolean prevHasTime = false;
        for (TimeHit h : hits) {
            if (h.start >= prevTerritoryStart && h.end <= from) {
                prevHasTime = true;
            }
        }
        boolean nextHasOwnTime = false;
        for (TimeHit h : hits) {
            if (h.start >= nextMoneyEnd && h.start < afterNextMoneyStart) {
                nextHasOwnTime = true;
            }
        }
        int gapLimit = verb != null ? verb.start : to;
        List<TimeHit> gap = new ArrayList<TimeHit>();
        for (TimeHit h : hits) {
            if (h.start >= from && h.end <= gapLimit) gap.add(h);
        }
        if (!gap.isEmpty()) {
            TimeHit last = gap.get(gap.size() - 1);
            boolean opensNext;
            if (prevHasTime || gap.size() >= 2) {
                opensNext = true;
            } else if (nextHasOwnTime) {
                opensNext = false;
            } else {
                // abre a seguinte só se vem depois de conector e
                // colado no verbo dela; colado no valor/categoria
                // anterior, fecha a anterior
                String before = text.substring(from, last.start).trim();
                String between = verb != null
                        ? text.substring(last.end, verb.start).trim() : "";
                opensNext = verb != null
                        && (before.equals("e") || before.equals("mas")
                            || before.equals("ai") || before.equals("depois"))
                        && (between.isEmpty() || between.equals("e")
                            || between.equals("mas") || between.equals("ai"));
            }
            if (opensNext) {
                // conector colado antes do marcador também abre
                int b = last.start;
                for (Span tok : tokens) {
                    if (tok.end <= last.start && tok.start >= from
                            && (tok.text.equals("e") || tok.text.equals("mas"))) {
                        if (text.substring(tok.end, last.start)
                                .trim().isEmpty()) b = tok.start;
                    }
                }
                return b;
            }
            // fecha a anterior: fronteira no conector/verbo depois
            // do marcador, para o marcador ficar no território dela
            for (Span tok : tokens) {
                if (tok.start >= last.end && tok.end <= to
                        && (tok.text.equals("e") || tok.text.equals("mas")
                            || tok.text.equals("porem")
                            || isPositiveVerbToken(tok.text))) {
                    return tok.start;
                }
            }
            return verb != null ? verb.start : last.end;
        }
        if (verb != null) {
            for (Span tok : tokens) {
                if (tok.start < from || tok.end > verb.start) continue;
                if (tok.text.equals("e") || tok.text.equals("mas")
                        || tok.text.equals("porem")) return tok.start;
            }
            return verb.start;
        }
        for (Span tok : tokens) {
            if (tok.start < from || tok.end > to) continue;
            if (tok.text.equals("e") || tok.text.equals("mas")
                    || tok.text.equals("porem")) return tok.start;
        }
        return (from + to) / 2;
    }

    static void applyTime(Action a, String text, MoneyHit money,
            TimeAssignment ta, List<TimeHit> hits, long nowMs) {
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
        // período passado sem dia definido não vira lançamento de hoje
        a.dateImprecise = a.explicitDay == 0 && !a.hasDayOffset
                && (a.period == PeriodKind.MES_PASSADO
                || a.period == PeriodKind.MES_RETRASADO
                || a.period == PeriodKind.SEMANA_PASSADA
                || a.period == PeriodKind.SEMANA_RETRASADA
                || a.period == PeriodKind.ANO
                || a.period == PeriodKind.ANO_PASSADO
                || a.period == PeriodKind.DIAS_7
                || a.period == PeriodKind.DIAS_15
                || a.period == PeriodKind.DIAS_30
                || a.period == PeriodKind.DIAS_60
                || a.period == PeriodKind.DIAS_90
                || a.period == PeriodKind.DIAS_365
                || a.period == PeriodKind.MES_NOMEADO);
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
                    Calendar cal = FinanceTime.cal(nowMs);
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
            Matcher m = pattern((String) row[1]).matcher(text);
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
        Matcher tm = pattern("\\S+").matcher(text);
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
        Matcher m = pattern(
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


    // ---------- entidades numéricas / escopos / simulação ----------

    static class EntityScan {
        String masked;
        int parcelCount = 0;
        long parcelCents = -1;   // valor de cada parcela
        long parcelTotalCents = -1; // total parcelado, quando citado
        int parcelPos = -1;
        long correctionCents = -1;
        int correctionPos = -1;
        String correctionLabel = null;
        String correctionCategory = null;
        java.util.List<Long> correctionChain =
                new java.util.ArrayList<Long>();
        boolean globalCancel = false;
        String exclusiveCategory = null;
        String exclusiveLabel = null;
        long exclusiveCents = -1;
        boolean exclusive = false;
        int eachQty = 0;          // "2 camisetas de 30 cada"
        long eachCents = -1;
        int scaleNum = 0;         // metade / percentual de um valor
        int scaleDen = 1;
        int scalePos = -1;
        boolean percentNoBase = false;
        boolean zeroValue = false;
        int cancelIndex = -2;     // -1 último, 0 primeiro, 1 segundo...
        String exceptCategory = null; // "tudo menos aluguel"
        String exceptLabel = null;
        boolean alreadyFirst = false; // "já lancei o primeiro"
    }

    static String maskRange(String text, int start, int end) {
        char[] chars = text.toCharArray();
        for (int i = Math.max(0, start); i < Math.min(end, chars.length); i++) {
            chars[i] = ' ';
        }
        return new String(chars);
    }

    static long parseMoneyToken(String num) {
        return Money.parseTokenCents(num);
    }

    /**
     * Etapa de entidades: separa dinheiro de quantidade, horário,
     * porcentagem, prazo, identificador e parcela ANTES de criar ação.
     * Número que não é dinheiro sai mascarado (mesmo comprimento, para
     * nenhuma posição deslocar) e nunca vira lançamento. Parcela e
     * autocorreção voltam estruturadas para a etapa de validação.
     */
    static EntityScan scanEntities(String text) {
        EntityScan scan = new EntityScan();
        String t = text;
        // fração de valor citado: "metade da dívida de 1000",
        // "30% de 1500" — o valor citado escala, não entra inteiro
        Matcher fm = pattern(
                "\\bmetade\\s+(?:da|do|de)\\b[^0-9]{0,24}"
                + "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)")
                .matcher(t);
        if (fm.find()) {
            scan.scaleNum = 1; scan.scaleDen = 2; scan.scalePos = fm.start();
        } else {
            fm = pattern(
                    "\\b(\\d{1,3})\\s*%\\s+(?:de|da|do)\\s+"
                    + "(?:r\\$\\s*)?"
                    + "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)")
                    .matcher(t);
            if (fm.find()) {
                scan.scaleNum = Integer.parseInt(fm.group(1));
                scan.scaleDen = 100; scan.scalePos = fm.start();
            } else if (pattern("\\d\\s*%").matcher(t).find()
                    && pattern("\\b(gastei|paguei|recebi|ganhei|comprei|guardei)\\b")
                            .matcher(t).find()) {
                // "gastei 30% do que recebi": sem base, pergunta
                scan.percentNoBase = true;
            }
        }
        // "50 dos 200 que tinha": o segundo é contexto de saldo
        fm = pattern(
                "\\b(?:dos|das)\\s+(?:r\\$\\s*)?"
                + "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)"
                + "\\s+que\\s+(?:tinha|tenho|restou|sobrou)\\b").matcher(t);
        while (fm.find()) t = maskRange(t, fm.start(1), fm.end(1));
        // "2 camisetas de 30 cada": quantidade vezes preço unitário
        fm = pattern(
                "\\b(\\d{1,3})\\s+[a-z]{3,}s?\\s+de\\s+(?:r\\$\\s*)?"
                + "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)"
                + "\\s+cada\\b").matcher(t);
        if (fm.find()) {
            scan.eachQty = Integer.parseInt(fm.group(1));
            scan.eachCents = parseMoneyToken(fm.group(2));
        }
        if (pattern("\\b0(?:,00)?\\b").matcher(t).find()
                && pattern("\\b(gastei|paguei|recebi|ganhei|comprei)\\b")
                        .matcher(t).find()) {
            scan.zeroValue = true;
        }
        // seleção posicional: "esquece o primeiro", "cancela só o
        // último", "tudo menos aluguel", "já lancei o primeiro"
        fm = pattern(
                "\\b(?:esquece|cancela|apaga|remove|desconsidera)\\s+"
                + "(?:so\\s+)?(?:o\\s+|a\\s+)?"
                + "(primeiro|primeira|segundo|segunda|terceiro|terceira|ultimo|ultima)\\b")
                .matcher(t);
        if (fm.find()) {
            String w = fm.group(1);
            scan.cancelIndex = w.startsWith("primeir") ? 0
                    : w.startsWith("segund") ? 1
                    : w.startsWith("terceir") ? 2 : -1;
            t = maskRange(t, fm.start(), fm.end());
        }
        fm = pattern("\\btudo\\s+menos\\s+(?:o\\s+|a\\s+)?([a-z ]{3,24})")
                .matcher(t);
        if (fm.find()) {
            List<CatHit> exceptCats = categoryHits(fm.group(1));
            if (!exceptCats.isEmpty()) {
                scan.exceptCategory = exceptCats.get(0).category;
                scan.exceptLabel = exceptCats.get(0).label;
            }
            t = maskRange(t, fm.start(), fm.end());
        }
        if (pattern("\\bja\\s+(?:lancei|registrei|anotei)\\s+o\\s+primeiro\\b")
                .matcher(t).find()) {
            scan.alreadyFirst = true;
        }
        // horário, porcentagem, prazo
        Matcher m = pattern(
                "\\b\\d{1,2}:\\d{2}\\b|\\b\\d+(?:,\\d+)?\\s*(?:%|por\\s+cento)\\b"
                + "|\\b\\d+\\s+(?:dias|meses|anos|semanas|horas|minutos)\\b")
                .matcher(t);
        while (m.find()) t = maskRange(t, m.start(), m.end());
        // identificador: código/pedido/protocolo/número + dígitos,
        // sequência longa de dígitos sem moeda (telefone, id)
        m = pattern(
                "\\b(?:codigo|pedido|protocolo|numero|nro|id|cpf|telefone|celular)"
                + "\\s*(?:n\\s*)?(\\d[\\d.\\-]*)").matcher(t);
        while (m.find()) t = maskRange(t, m.start(1), m.end(1));
        m = pattern("(?<!r\\$\\s)(?<!\\d)\\d{8,}(?!\\d)").matcher(t);
        while (m.find()) t = maskRange(t, m.start(), m.end());
        // parcelas: "3 parcelas de 50", "3 vezes de 50"
        m = pattern(
                "\\b(\\d{1,2})\\s*(?:parcelas|vezes)\\s+de\\s+(?:r\\$\\s*)?"
                + "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)")
                .matcher(t);
        if (m.find()) {
            scan.parcelCount = Integer.parseInt(m.group(1));
            scan.parcelCents = parseMoneyToken(m.group(2));
            scan.parcelPos = m.start();
            t = maskRange(t, m.start(1), m.end(1));
        } else {
            // "parcelei 600 em 3 vezes", "dividi 900 em 3x"
            m = pattern(
                    "\\b(?:parcelei|parcelado|dividi|dividido)\\b[^0-9]{0,12}"
                    + "(?:r\\$\\s*)?(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)"
                    + "\\s+em\\s+(\\d{1,2})\\s*(?:vezes|x|parcelas)?\\b")
                    .matcher(t);
            if (m.find()) {
                scan.parcelTotalCents = parseMoneyToken(m.group(1));
                scan.parcelCount = Integer.parseInt(m.group(2));
                scan.parcelCents = scan.parcelCount > 0
                        ? scan.parcelTotalCents / scan.parcelCount : -1;
                scan.parcelPos = m.start();
                t = maskRange(t, m.start(2), m.end(2));
            }
        }
        // quantidade: número + substantivo no plural que não é moeda
        // nem tempo ("2 cafés por 12", "50 com 2 camisetas",
        // "comprei 2 cafés 12 reais"). O dinheiro é o outro número.
        m = pattern("\\b(\\d{1,3})\\s+([a-z]{3,}s)\\b").matcher(t);
        List<int[]> qty = new ArrayList<int[]>();
        while (m.find()) {
            String noun = m.group(2);
            if (noun.equals("reais") || noun.equals("contos")
                    || noun.equals("dias") || noun.equals("meses")
                    || noun.equals("anos") || noun.equals("semanas")
                    || noun.equals("vezes") || noun.equals("parcelas")
                    || noun.equals("horas") || noun.equals("minutos")
                    || noun.equals("milhoes") || noun.equals("depois")
                    || noun.equals("antes") || noun.equals("mais")
                    || noun.equals("menos") || noun.equals("apenas")) continue;
            qty.add(new int[]{m.start(1), m.end(1)});
        }
        int digitTokens = 0;
        Matcher dt = pattern("\\d[\\d.,]*").matcher(t);
        while (dt.find()) digitTokens++;
        if (digitTokens > qty.size()) {
            for (int[] q : qty) t = maskRange(t, q[0], q[1]);
        }
        // autocorreção de valor, em cadeia: "quer dizer 35",
        // "registra 100, não, 90, quer dizer 80" — o último vence,
        // os intermediários são nomeados como substituídos
        m = pattern(
                "\\b(?:quer\\s+dizer|na\\s+verdade|corrigindo|retificando"
                + "|corrige\\s+para|nao)\\s*,?\\s+(?:foi\\s+|e\\s+)?(?:r\\$\\s*)?"
                + "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)")
                .matcher(t);
        List<int[]> correctionSpans = new ArrayList<int[]>();
        while (m.find()) {
            // "não" solto só é correção se já houve valor antes dele
            boolean bareNao = m.group().startsWith("nao");
            if (bareNao && !pattern("\\d")
                    .matcher(t.substring(0, m.start())).find()) continue;
            if (bareNao && scan.correctionCents < 0
                    && correctionSpans.isEmpty()) {
                // primeiro "não, 90": intermediário da cadeia
            }
            long v = parseMoneyToken(m.group(1));
            // "quer dizer 50 no mercado": o rótulo depois do valor
            // identifica QUAL ação corrigir, não a última citada
            String after = t.substring(m.end(),
                    Math.min(t.length(), m.end() + 28));
            List<CatHit> corrCats = categoryHits(after);
            if (!corrCats.isEmpty() && corrCats.get(0).start <= 4) {
                scan.correctionLabel = corrCats.get(0).label;
                scan.correctionCategory = corrCats.get(0).category;
                correctionSpans.add(new int[]{m.end(),
                        m.end() + corrCats.get(0).end});
            }
            if (scan.correctionCents > 0) {
                scan.correctionChain.add(scan.correctionCents);
            }
            scan.correctionCents = v;
            scan.correctionPos = m.start();
            correctionSpans.add(new int[]{m.start(), m.end()});
        }
        for (int[] span : correctionSpans) t = maskRange(t, span[0], span[1]);
        scan.globalCancel = isGlobalCancel(t);
        // exclusividade: "só registra a farmácia", "registra só o mercado"
        m = pattern(
                "\\b(?:so|somente|apenas)\\s+(?:registra|registre|lanca|lance"
                + "|anota|adiciona|coloca)\\s+(?:a\\s+|o\\s+|as\\s+|os\\s+)?"
                + "([a-z0-9 ]{3,30})"
                + "|\\b(?:registra|registre|lanca|lance|anota|adiciona|coloca)"
                + "\\s+(?:so|somente|apenas)\\s+(?:a\\s+|o\\s+|as\\s+|os\\s+)?"
                + "([a-z0-9 ]{3,30})"
                + "|\\b(?:mas|porem)\\s+(?:so|somente|apenas)\\s+"
                + "(?:a\\s+|o\\s+|as\\s+|os\\s+)([a-z ]{3,30})").matcher(t);
        if (m.find()) {
            String target = m.group(1) != null ? m.group(1)
                    : m.group(2) != null ? m.group(2) : m.group(3);
            List<CatHit> targetCats = categoryHits(target);
            scan.exclusive = true;
            if (!targetCats.isEmpty()) {
                scan.exclusiveCategory = targetCats.get(0).category;
                scan.exclusiveLabel = targetCats.get(0).label;
            }
            List<MoneyHit> targetMoney = moneyHits(target);
            if (!targetMoney.isEmpty()) {
                scan.exclusiveCents = targetMoney.get(0).cents;
            }
            t = maskRange(t, m.start(), m.end());
        }
        scan.masked = t;
        return scan;
    }

    /**
     * Hipótese explícita vira simulação: cenário calculado, nenhuma
     * proposta de lançamento. "Posso gastar?" continua consulta de
     * viabilidade do caminho normal, não simulação estruturada.
     */
    /** Cancelamento global, detectado no texto sem máscara. */
    static boolean isGlobalCancel(String t) {
        return pattern(
                "\\bnao\\s+(?:registra|registre|registrar|lanca|lance|lancar"
                + "|anota|anote|adiciona|adicione|coloca|coloque)\\s+"
                + "(?:nada|nenhum|nenhuma|nenhum\\s+dos\\s+dois"
                + "|nenhuma\\s+das\\s+duas|nenhum\\s+deles|nenhuma\\s+delas)\\b"
                + "|\\b(?:cancela|desconsidera)\\s+(?:tudo|todos|todas|os\\s+dois|as\\s+duas)\\b")
                .matcher(t).find();
    }

    static boolean isSimulation(String t) {
        return pattern(
                "\\b(?:simula|simule|simulando|simulacao|hipoteticamente"
                + "|supondo|imaginando\\s+que|finge\\s+que)\\b"
                + "|\\b(?:se\\s+eu|caso\\s+eu|e\\s+se\\s+eu)\\s+"
                + "(?:gastar|pagar|comprar|receber|guardar|devolver|for)\\b")
                .matcher(t).find();
    }

    static String maskSimulationMarkers(String t) {
        Matcher m = pattern(
                "\\b(?:simula|simule|simulando|simulacao|hipoteticamente"
                + "|supondo|imaginando\\s+que|finge\\s+que|se\\s+eu|caso\\s+eu"
                + "|e\\s+se\\s+eu)\\b").matcher(t);
        String out = t;
        while (m.find()) out = maskRange(out, m.start(), m.end());
        return out;
    }

    public static Result parse(String message) {
        return parse(message, ResolveMode.NONE, System.currentTimeMillis());
    }

    public static Result parse(String message, ResolveMode resolveMode) {
        return parse(message, resolveMode, System.currentTimeMillis());
    }

    /**
     * resolveMode: "" normal, "soma" junta dois valores da mesma
     * categoria num lançamento só, "separado" lança os dois separados.
     * É a resposta do usuário ao esclarecimento, nunca chute do parser.
     */
    public static Result parse(String message, ResolveMode resolveMode,
            long nowMs) {
        if (resolveMode == null) resolveMode = ResolveMode.NONE;
        Result r = new Result();
        if (message == null) return r;
        if (message.length() > 10000) {
            r.handled = true;
            r.ambiguityKind = AmbiguityKind.VALOR_SEM_CONTEXTO;
            r.ambiguityDetail = "mensagem longa demais";
            return r;
        }
        r.normalized = expandAbbreviations(message);
        String t = plain(message);
        t = removeCourtesy(t, r);
        if (t.isEmpty()) return r;
        r.simulation = isSimulation(t);
        if (!r.simulation && bypass(t)) return r;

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
        if (r.simulation) {
            actionText = maskSimulationMarkers(actionText)
                    .replaceAll("\\s+", " ").trim();
        }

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
        List<TimeHit> dates = explicitDateHits(masked, nowMs);
        String masked2 = maskSpans(masked, dates);
        List<TimeHit> timeHits = timeHits(masked2, dates, nowMs);
        // entidades: quantidade/horário/percentual/prazo/identificador
        // saem antes de virar valor; parcela e autocorreção estruturadas
        EntityScan scan = scanEntities(masked2);
        masked2 = scan.masked;
        // cláusula de supressão vem mascarada em masked2: o escopo
        // global é lido do texto de ação original
        if (isGlobalCancel(actionText)) scan.globalCancel = true;
        if (scan.cancelIndex == -2) {
            Matcher sel = pattern(
                    "\\b(?:esquece|cancela|apaga|remove|desconsidera)\\s+"
                    + "(?:so\\s+)?(?:o\\s+|a\\s+)?"
                    + "(primeiro|primeira|segundo|segunda|terceiro|terceira|ultimo|ultima)\\b")
                    .matcher(actionText);
            if (sel.find()) {
                String w = sel.group(1);
                scan.cancelIndex = w.startsWith("primeir") ? 0
                        : w.startsWith("segund") ? 1
                        : w.startsWith("terceir") ? 2 : -1;
            }
        }
        if (!scan.alreadyFirst && pattern(
                "\\bja\\s+(?:lancei|registrei|anotei)\\s+o\\s+primeiro\\b")
                .matcher(actionText).find()) {
            scan.alreadyFirst = true;
        }
        if (scan.globalCancel) r.cancelled = true;

        // saldo citado não é lançamento: "estou com 300 paguei 45"
        Matcher balance = pattern(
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
        // identidade de cada valor resolvida UMA vez pela
        // atribuição global, antes de negação/exclusividade/
        // exceção: cada ação carrega seu CatHit (rótulo textual +
        // categoria), e as resoluções abaixo comparam identidade,
        // não só categoria normalizada
        List<CatHit> mainAssigned = assignCategories(masked2, mainMonies,
                cats, barriers);
        java.util.Map<MoneyHit, CatHit> catOf =
                new java.util.IdentityHashMap<MoneyHit, CatHit>();
        for (int i = 0; i < mainMonies.size(); i++) {
            CatHit assigned = mainAssigned.get(i);
            catOf.put(mainMonies.get(i), assigned != null ? assigned
                    : nearestCat(masked2, cats, mainMonies.get(i)));
        }

        // resolve o alvo de cada cláusula de supressão
        List<MoneyHit> suppressedMain = new ArrayList<MoneyHit>();
        List<MoneyHit> suppressedRefs = new ArrayList<MoneyHit>();
        for (Clause clause : clauses) {
            String clauseText = actionText.substring(clause.start, clause.end);
            if (scan.cancelIndex != -2
                    && clauseText.matches(".*\\b(primeiro|primeira|segundo"
                            + "|segunda|terceiro|terceira|ultimo|ultima)\\b.*")) {
                continue;
            }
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
                            CatHit candCat = catOf.get(cand);
                            boolean sameCat = identityMatches(candCat,
                                    clauseLabel, clauseCategory,
                                    exactLabelExists(mainAssigned,
                                            clauseLabel));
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
                        CatHit targetCat = catOf.get(target);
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
                        CatHit candCat = catOf.get(cand);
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
                    CatHit candCat = catOf.get(cand);
                    if (identityMatches(candCat, clauseLabel,
                            clauseCategory,
                            exactLabelExists(mainAssigned, clauseLabel))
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
                    CatHit targetCat = catOf.get(target);
                    r.suppressedValues.add(target.cents);
                    r.suppressedLabels.add(targetCat != null
                            ? targetCat.label : "");
                }
            }
        }
        if (scan.globalCancel) {
            // "não registra nada/nenhum dos dois": nenhuma ação pendente,
            // e cada valor suprimido é nomeado, nunca silencioso
            for (MoneyHit cand : mainMonies) {
                if (suppressedMain.contains(cand)) continue;
                suppressedMain.add(cand);
                CatHit candCat = catOf.get(cand);
                r.suppressedValues.add(cand.cents);
                r.suppressedLabels.add(candCat != null ? candCat.label : "");
            }
        }
        r.suppressedCount = r.suppressedValues.size();
        List<MoneyHit> monies = new ArrayList<MoneyHit>();
        for (MoneyHit h : mainMonies) {
            if (!suppressedMain.contains(h)) monies.add(h);
        }
        // "2 camisetas de 30 cada": total = quantidade x unitário
        if (scan.eachQty > 1 && scan.eachCents > 0) {
            for (MoneyHit h : monies) {
                if (h.cents == scan.eachCents) {
                    h.cents = scan.eachCents * scan.eachQty;
                    break;
                }
            }
        }
        // metade/percentual de valor citado escala o lançamento
        if (scan.scaleNum > 0) {
            for (MoneyHit h : monies) {
                if (h.start >= scan.scalePos) {
                    h.cents = (h.cents * scan.scaleNum + scan.scaleDen / 2)
                            / scan.scaleDen;
                    break;
                }
            }
        }
        // seleção posicional e exceção, com suprimido nomeado
        if (scan.cancelIndex != -2 && !monies.isEmpty()) {
            int idx = scan.cancelIndex < 0 ? monies.size() - 1
                    : Math.min(scan.cancelIndex, monies.size() - 1);
            MoneyHit target = monies.remove(idx);
            CatHit targetCat = catOf.get(target);
            r.suppressedValues.add(target.cents);
            r.suppressedLabels.add(targetCat != null ? targetCat.label : "");
            r.cancelled = true;
            r.suppressedCount = r.suppressedValues.size();
        }
        if (scan.alreadyFirst && monies.size() > 1) {
            MoneyHit target = monies.remove(0);
            CatHit targetCat = catOf.get(target);
            r.suppressedValues.add(target.cents);
            r.suppressedLabels.add(targetCat != null ? targetCat.label : "");
            r.alreadyRegistered = true;
            r.suppressedCount = r.suppressedValues.size();
        }
        if (scan.exceptCategory != null) {
            List<MoneyHit> keptExcept = new ArrayList<MoneyHit>();
            for (MoneyHit cand : monies) {
                CatHit candCat = catOf.get(cand);
                if (identityMatches(candCat, scan.exceptLabel,
                        scan.exceptCategory,
                        exactLabelExists(mainAssigned, scan.exceptLabel))) {
                    r.suppressedValues.add(cand.cents);
                    r.suppressedLabels.add(candCat.label);
                } else {
                    keptExcept.add(cand);
                }
            }
            monies = keptExcept;
            r.cancelled = true;
            r.suppressedCount = r.suppressedValues.size();
        }
        if (scan.exclusive && !monies.isEmpty()) {
            // "só registra a farmácia": só o alvo fica pendente, o
            // resto é suprimido com sinal explícito
            List<MoneyHit> kept = new ArrayList<MoneyHit>();
            for (MoneyHit cand : monies) {
                CatHit candCat = catOf.get(cand);
                boolean match = identityMatches(candCat,
                        scan.exclusiveLabel, scan.exclusiveCategory,
                        exactLabelExists(mainAssigned,
                                scan.exclusiveLabel))
                        || (scan.exclusiveCents > 0
                        && cand.cents == scan.exclusiveCents
                        && scan.exclusiveCategory == null);
                if (match) {
                    kept.add(cand);
                } else {
                    r.suppressedValues.add(cand.cents);
                    r.suppressedLabels.add(candCat != null
                            ? candCat.label : "");
                }
            }
            if (kept.isEmpty()) {
                r.handled = true;
                r.ambiguityKind = AmbiguityKind.CATEGORIA;
                r.ambiguityDetail = scan.exclusiveLabel != null
                        ? scan.exclusiveLabel : "";
                for (MoneyHit cand : monies) {
                    r.ambiguityValues.add(cand.cents);
                }
                r.suppressedCount = r.suppressedValues.size();
                for (MoneyHit cand : monies) r.allValues.add(cand.cents);
                return r;
            }
            monies = kept;
            r.cancelled = true;
            r.suppressedCount = r.suppressedValues.size();
        }
        // todo valor citado aparece: ação, suprimido ou ambiguidade
        List<MoneyHit> allMonies = new ArrayList<MoneyHit>(mainMonies);
        allMonies.addAll(suppressedRefs);
        Collections.sort(allMonies, new Comparator<MoneyHit>() {
            public int compare(MoneyHit a, MoneyHit b) { return a.start - b.start; }
        });
        for (MoneyHit h : allMonies) r.allValues.add(h.cents);
        if (scan.correctionCents > 0) r.allValues.add(scan.correctionCents);
        if (r.statedBalanceCents > 0) r.allValues.add(0, r.statedBalanceCents);

        if (scan.percentNoBase && monies.isEmpty()) {
            r.handled = true;
            r.ambiguityKind = AmbiguityKind.VALOR_SEM_CONTEXTO;
            r.ambiguityDetail = "percentual sem base";
            return r;
        }
        if (scan.zeroValue && monies.isEmpty() && r.questions.isEmpty()) {
            r.handled = true;
            r.ambiguityKind = AmbiguityKind.VALOR_SEM_CONTEXTO;
            r.ambiguityDetail = "valor zero";
            return r;
        }
        // data explícita que não existe: pergunta, nunca desloca o dia
        for (TimeHit h : dates) {
            if (!h.invalid) continue;
            r.handled = true;
            r.ambiguityKind = AmbiguityKind.DATA_INVALIDA;
            r.ambiguityDetail = h.text;
            for (MoneyHit cand : monies) r.ambiguityValues.add(cand.cents);
            return r;
        }
        // parcela sem resolução: nunca registrar a contagem nem chutar
        // se é total ou uma parcela
        if (scan.parcelCount > 0 && resolveMode == ResolveMode.NONE
                && !monies.isEmpty()) {
            r.handled = true;
            r.ambiguityKind = AmbiguityKind.PARCELAS;
            r.ambiguityDetail = scan.parcelCount + "x";
            r.ambiguityValues.add(scan.parcelCents > 0
                    ? scan.parcelCents : monies.get(0).cents);
            if (scan.parcelTotalCents > 0) {
                r.ambiguityValues.add(scan.parcelTotalCents);
            }
            return r;
        }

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
            applyTime(a, masked2, money, timeAssignments.get(mi), timeHits, nowMs);
            a.source = money.raw;

            boolean pairStartsNew = bestCat != null && bestCat.end <= money.start
                    && previous != null && mi > 0;
            if (verb != null && !verbFar && verb.type != ActionType.AMBIGUOUS
                    && !(pairStartsNew && verb.income && !incomeCategory(bestCat.categoryKind)
                    && previous != null && verb.start < previous.position)) {
                a.type = verb.type;
                a.income = verb.income;
                a.verbWord = verb.word;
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
                Matcher person = pattern(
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
                            assignTimes(masked2, one, timeHits).get(0), timeHits, nowMs);
                    r.actions.add(a);
                    break;
                }
            }
            if (r.actions.isEmpty()) {
                if (r.hasSuppressed()) r.handled = true;
                return r;
            }
        }

        // autocorreção: o valor corrigido substitui o da ação alvo,
        // categoria e direção preservadas, valor antigo nomeado
        if (scan.correctionCents > 0 && !r.actions.isEmpty()) {
            Action target = null;
            if (scan.correctionLabel != null) {
                boolean exact = false;
                for (Action a : r.actions) {
                    if (scan.correctionLabel.equalsIgnoreCase(
                            a.description)) exact = true;
                }
                for (Action a : r.actions) {
                    boolean match = exact
                            ? scan.correctionLabel.equalsIgnoreCase(
                                    a.description)
                            : scan.correctionCategory != null
                                    && scan.correctionCategory
                                            .equals(a.category);
                    if (match && (target == null
                            || a.position > target.position)) target = a;
                }
            }
            if (target == null) {
                for (Action a : r.actions) {
                    if (a.position < scan.correctionPos
                            && (target == null
                            || a.position > target.position)) target = a;
                }
            }
            if (target == null) target = r.actions.get(r.actions.size() - 1);
            for (Long intermediate : scan.correctionChain) {
                r.suppressedValues.add(intermediate);
                r.suppressedLabels.add(target.description);
            }
            r.suppressedValues.add(target.cents);
            r.suppressedLabels.add(target.description);
            r.suppressedCount = r.suppressedValues.size();
            target.cents = scan.correctionCents;
            r.corrected = true;
            r.negated = true;
        }
        // "não foi 50 no mercado, foi 30": a correção herda a categoria
        // da cláusula negada em vez de cair em Outros
        for (Action a : r.actions) {
            if (!"Outros".equals(a.category)) continue;
            for (Clause clause : clauses) {
                if (clause.kind != SUPPRESS_NEGATED
                        || clause.end > a.position) continue;
                List<CatHit> clauseCats = categoryHits(
                        actionText.substring(clause.start, clause.end));
                if (!clauseCats.isEmpty()) {
                    a.setCategory(clauseCats.get(0).category);
                    a.description = clauseCats.get(0).label;
                }
            }
        }
        // devolução/estorno: direção pelo sujeito, nunca duas entradas
        for (Action a : r.actions) {
            if ("devolvi".equals(a.verbWord) || "devolver".equals(a.verbWord)) {
                a.income = false;
                if ("Outros".equals(a.category)) a.description = "Devolução";
            } else if ("devolveram".equals(a.verbWord)
                    || "reembolsaram".equals(a.verbWord)
                    || "estornaram".equals(a.verbWord)
                    || "ressarciram".equals(a.verbWord)) {
                a.income = true;
                a.type = ActionType.INCOME;
                if ("Entrada pelo Bibo".equals(a.description)) {
                    a.description = "Reembolso";
                }
            }
            // parcela resolvida pelo usuário: soma = total,
            // separado = uma parcela; contagem nunca é valor
            if (scan.parcelCount > 0 && resolveMode != ResolveMode.NONE
                    && a.cents == (scan.parcelTotalCents > 0
                    ? scan.parcelTotalCents : scan.parcelCents)) {
                a.installments = scan.parcelCount;
                if (resolveMode == ResolveMode.SUM
                        && scan.parcelTotalCents < 0) {
                    a.cents = scan.parcelCents * scan.parcelCount;
                } else if (resolveMode == ResolveMode.SEPARATE
                        && scan.parcelTotalCents > 0) {
                    a.cents = scan.parcelCents;
                }
            }
        }
        if (!r.actions.isEmpty() || r.hasAmbiguity()
                || r.hasSuppressed() || r.simulation) r.handled = true;
        return r;
    }
}
