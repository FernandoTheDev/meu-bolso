package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Categorização inteligente e adaptativa, 100% offline e leve.
 *
 * Sem modelo de IA novo e sem dependência: normalização da descrição do
 * banco, dicionário local de estabelecimentos conhecidos, regras por
 * palavra-chave e o aprendizado manual da pessoa (destinatário ->
 * categoria), guardado só no aparelho.
 *
 * Confiança: alta categoriza sozinha, média vira sugestão para confirmar
 * e baixa fica em Outros. Intermediário financeiro (Mercado Pago,
 * PagSeguro, PicPay, Stone...) é meio de pagamento, nunca o
 * estabelecimento: quem aprende é o destinatário de verdade.
 */
public final class Categorizer {

    private Categorizer() { }

    // Confiança: enum CatConfidence (Types.java).

    // Origem da categoria: enum CatSource (Types.java), código estável.

    public static class Result {
        public String cat = "Outros";   // categoria aplicada ou sugerida
        public CategoryKind catKind = CategoryKind.OUTROS;
        public void setCat(String c) { cat = c; catKind = CategoryKind.fromKey(c); }
        public CatConfidence confidence = CatConfidence.NONE;
        public String key = "";         // chave do destinatário/estabelecimento
        public String label = "";       // nome legível da chave
        public CatSource source = CatSource.NONE;
    }

    /** Associação aprendida com a pessoa, por perfil e direção do dinheiro. */
    public static class Association {
        public String profileId = "";
        public String key = "";
        public String label = "";
        public String cat = "Outros";
        public CategoryKind catKind = CategoryKind.OUTROS;
        public void setCat(String c) { cat = c; catKind = CategoryKind.fromKey(c); }
        public boolean income = false;
        public boolean auto = true;     // true aplica sozinho, false só sugere
        public long updatedTs = 0;
    }

    // ---------- classificação ----------

    public static Result classify(String desc, String descRaw, String pluggyCat,
                                  int opFlags, boolean income,
                                  String profileId, List<Association> learned) {
        Result r = new Result();
        String text = desc == null || desc.trim().isEmpty() ? descRaw : desc;
        r.key = extractKey(text);
        if (r.key.isEmpty() && descRaw != null && !descRaw.equals(text)) {
            r.key = extractKey(descRaw);
        }
        r.label = labelOf(r.key);
        String full = normalize(text + " " + (descRaw == null ? "" : descRaw));
        // Intermediário fora do texto de classificação: "Mercado Pago"
        // não pode virar categoria Mercado nem compra.
        for (String mid : INTERMEDIARIES) {
            if (mid.length() > 3) full = full.replace(mid, " ");
        }
        full = full.replaceAll("\\s+", " ").trim();

        // 1) Aprendizado manual manda mais que qualquer regra.
        Association a = find(learned, profileId, r.key, income);
        if (a != null) {
            r.setCat(a.cat);
            r.label = a.label == null || a.label.isEmpty() ? r.label : a.label;
            if (a.auto) {
                r.confidence = CatConfidence.HIGH;
                r.source = CatSource.LEARNED;
            } else {
                r.confidence = CatConfidence.MEDIUM;
                r.source = CatSource.SUGGESTED;
            }
            return r;
        }

        // 2) Tipo de operação inequívoco da instituição.
        if (OpFlag.has(opFlags, OpFlag.TARIFA) || OpFlag.has(opFlags, OpFlag.ENCARGOS)) {
            return high(r, "Taxas");
        }
        if (OpFlag.has(opFlags, OpFlag.RENDIMENTO)) return high(r, "Rendimentos");
        if (!income && PluggyImport.isDebtPaymentSignal(full, opFlags)) {
            return high(r, PluggyImport.CAT_DEBT);
        }
        if (!income && containsAny(" " + full + " ", "tarifa", "juros",
                " iof", "anuidade", "encargos", "taxa de", "taxas")) {
            return high(r, "Taxas");
        }
        if (income && OpFlag.has(opFlags, OpFlag.FOLHA)) {
            return high(r, "Salário/Freela");
        }

        // 3) Dicionário de estabelecimentos conhecidos: alta confiança.
        //    Marca de gasto não categoriza entrada (reembolso/payout de
        //    plataforma não é compra); entrada só por regra de renda.
        if (!income) {
            String byDict = dictionary(full, r.key);
            if (byDict != null) return high(r, byDict);
        } else {
            String n = " " + full + " ";
            if (containsAny(n, "rendimento", "cashback", "dividendo")) {
                return high(r, "Rendimentos");
            }
            if (containsAny(n, "salario", "folha de pagamento", "honorario",
                    "freela", "pro labore", "prolabore")) {
                return high(r, "Salário/Freela");
            }
        }

        // 4) Categoria da Pluggy, quando ela vem (plano pago): alta.
        String byPluggy = pluggyCategory(pluggyCat, income);
        if (byPluggy != null) return high(r, byPluggy);

        // 5) Palavra-chave genérica: sugere, não aplica sozinha.
        if (!income) {
            String byKeyword = keyword(full);
            if (byKeyword != null) {
                r.setCat(byKeyword);
                r.confidence = CatConfidence.MEDIUM;
                r.source = CatSource.SUGGESTED;
                return r;
            }
        }
        return r; // Outros, sem sugestão
    }

    static Result high(Result r, String cat) {
        r.setCat(cat);
        r.confidence = CatConfidence.HIGH;
        r.source = CatSource.AUTO;
        return r;
    }

    public static Association find(List<Association> learned, String profileId,
                                   String key, boolean income) {
        if (learned == null || key == null || key.isEmpty()) return null;
        for (Association a : learned) {
            if (a.income == income && key.equals(a.key)
                    && (profileId == null ? "" : profileId).equals(a.profileId)) {
                return a;
            }
        }
        return null;
    }

    /** Cria ou atualiza a associação; retorna a associação gravada. */
    public static Association learn(List<Association> learned, String profileId,
                                    String key, String label, String cat,
                                    boolean income, boolean auto, long nowTs) {
        Association a = find(learned, profileId, key, income);
        if (a == null) {
            a = new Association();
            a.profileId = profileId == null ? "" : profileId;
            a.key = key;
            learned.add(a);
        }
        a.label = label == null || label.isEmpty() ? labelOf(key) : label;
        a.setCat(cat);
        a.income = income;
        a.auto = auto;
        a.updatedTs = nowTs;
        return a;
    }

    public static boolean remove(List<Association> learned, String profileId,
                                 String key, boolean income) {
        Association a = find(learned, profileId, key, income);
        return a != null && learned.remove(a);
    }

    // ---------- dicionário local (enxuto, brasileiro) ----------

    // {trecho normalizado, categoria}. Específico antes de genérico:
    // "amazon prime" antes de "amazon", "uber eats" antes de "uber",
    // "mercado livre" antes de qualquer "mercado".
    private static final String[][] DICTIONARY = {
            {"ifood", "Alimentação/Delivery"}, {"rappi", "Alimentação/Delivery"},
            {"aiqfome", "Alimentação/Delivery"}, {"uber eats", "Alimentação/Delivery"},
            {"ze delivery", "Alimentação/Delivery"},
            {"amazon prime", "Streaming/Assinaturas"},
            {"prime video", "Streaming/Assinaturas"},
            {"netflix", "Streaming/Assinaturas"}, {"spotify", "Streaming/Assinaturas"},
            {"youtube premium", "Streaming/Assinaturas"},
            {"google youtube", "Streaming/Assinaturas"},
            {"disney plus", "Streaming/Assinaturas"}, {"disneyplus", "Streaming/Assinaturas"},
            {"hbo max", "Streaming/Assinaturas"}, {"globoplay", "Streaming/Assinaturas"},
            {"paramount", "Streaming/Assinaturas"}, {"apple tv", "Streaming/Assinaturas"},
            {"deezer", "Streaming/Assinaturas"}, {"crunchyroll", "Streaming/Assinaturas"},
            {"twitch", "Streaming/Assinaturas"}, {"google one", "Streaming/Assinaturas"},
            {"icloud", "Streaming/Assinaturas"}, {"microsoft 365", "Streaming/Assinaturas"},
            {"openai", "Streaming/Assinaturas"}, {"chatgpt", "Streaming/Assinaturas"},
            {"canva", "Streaming/Assinaturas"}, {"adobe", "Streaming/Assinaturas"},
            {"playstation", "Streaming/Assinaturas"}, {"xbox", "Streaming/Assinaturas"},
            {"nintendo", "Streaming/Assinaturas"}, {"steam games", "Streaming/Assinaturas"},
            {"mercado livre", "Compras online"}, {"mercadolivre", "Compras online"},
            {"shopee", "Compras online"}, {"amazon", "Compras online"},
            {"aliexpress", "Compras online"}, {"shein", "Compras online"},
            {"magazine luiza", "Compras online"}, {"magalu", "Compras online"},
            {"americanas", "Compras online"}, {"casas bahia", "Compras online"},
            {"kabum", "Compras online"}, {"pichau", "Compras online"},
            {"netshoes", "Compras online"}, {"dafiti", "Compras online"},
            {"renner", "Compras online"}, {"riachuelo", "Compras online"},
            {"centauro", "Compras online"},
            {"uber", "Transporte"}, {"99 tecnologia", "Transporte"},
            {"99app", "Transporte"}, {"99 app", "Transporte"},
            {"cabify", "Transporte"}, {"indrive", "Transporte"},
            {"blablacar", "Transporte"}, {"shell box", "Transporte"},
            {"posto ipiranga", "Transporte"}, {"ipiranga", "Transporte"},
            {"petrobras", "Transporte"}, {"sem parar", "Transporte"},
            {"veloe", "Transporte"}, {"bilhete unico", "Transporte"},
            {"latam", "Transporte"}, {"azul linhas", "Transporte"},
            {"gol linhas", "Transporte"}, {"voepass", "Transporte"},
            {"droga raia", "Saúde"}, {"drogasil", "Saúde"},
            {"pague menos", "Saúde"}, {"ultrafarma", "Saúde"},
            {"drogaria", "Saúde"}, {"unimed", "Saúde"}, {"hapvida", "Saúde"},
            {"amil", "Saúde"}, {"odonto", "Saúde"},
            {"carrefour", "Mercado"}, {"atacadao", "Mercado"},
            {"assai", "Mercado"}, {"pao de acucar", "Mercado"},
            {"guanabara", "Mercado"}, {"prezunic", "Mercado"},
            {"supernosso", "Mercado"}, {"extrabom", "Mercado"},
            {"perim", "Mercado"}, {"casagrande", "Mercado"},
            {"carone", "Mercado"}, {"epa supermercado", "Mercado"},
            {"bh supermercado", "Mercado"}, {"hipermercado", "Mercado"},
            {"supermercado", "Mercado"},
            {"o boticario", "Beleza"}, {"boticario", "Beleza"},
            {"quem disse berenice", "Beleza"}, {"sephora", "Beleza"},
            {"natura cosmeticos", "Beleza"}, {"barbearia", "Beleza"},
            {"cinemark", "Lazer"}, {"kinoplex", "Lazer"},
            {"airbnb", "Lazer"}, {"booking com", "Lazer"},
            {"decolar", "Lazer"}, {"sympla", "Lazer"}, {"eventim", "Lazer"},
            {"betano", "Jogos de azar"}, {"pixbet", "Jogos de azar"},
            {"sportingbet", "Jogos de azar"}, {"bet365", "Jogos de azar"},
            {"blaze", "Jogos de azar"}, {"cassino", "Jogos de azar"},
            {"vivo", "Contas"}, {"claro", "Contas"},
            {"tim brasil", "Contas"}, {"tim movel", "Contas"},
            {"enel", "Contas"}, {"edp", "Contas"}, {"cemig", "Contas"},
            {"copel", "Contas"}, {"sabesp", "Contas"}, {"cesan", "Contas"},
            {"quinto andar", "Moradia"}, {"quintoandar", "Moradia"},
            {"alura", "Educação"}, {"udemy", "Educação"},
            {"duolingo", "Educação"}, {"coursera", "Educação"},
    };

    static String dictionary(String fullNormalized, String key) {
        String hay = " " + fullNormalized + " ";
        String keyHay = " " + key + " ";
        for (String[] entry : DICTIONARY) {
            String needle = entry[0];
            // "99" e "tim"/"claro" só como token inteiro da chave, para não
            // casar dentro de nome de pessoa ou código.
            if (needle.length() <= 3) {
                if (keyHay.contains(" " + needle + " ")) return entry[1];
                continue;
            }
            if (hay.contains(needle) || keyHay.contains(needle)) return entry[1];
        }
        // 99 sozinho na chave (ex.: "99" vindo de "99*CORRIDA" ou "99APP").
        if (key.equals("99") || key.startsWith("99 ")) return "Transporte";
        return null;
    }

    /** Palavra genérica: confiança média, vira sugestão. */
    static String keyword(String fullNormalized) {
        String n = " " + fullNormalized + " ";
        if (containsAny(n, "tarifa", "taxa ", " taxas", "juros", " iof",
                "anuidade", "encargos")) return "Taxas";
        if (containsAny(n, "aposta", "jogos de azar", "loteria",
                "lotofacil", "mega sena", " bet ")) return "Jogos de azar";
        if (containsAny(n, "salao", "manicure", "cabeleireiro", "estetica",
                "beleza", "cosmetico", "perfumaria")) return "Beleza";
        if (containsAny(n, "farmacia", "hospital", "clinica", "dentista",
                "laboratorio", "plano de saude", "veterinario")) return "Saúde";
        if (containsAny(n, "padaria", "acougue", "hortifruti", "mercearia",
                "mercado", "atacado")) return "Mercado";
        if (containsAny(n, "delivery", "lanchonete", "pizzaria",
                "hamburgueria", "restaurante")) return "Alimentação/Delivery";
        if (containsAny(n, "posto", "gasolina", "combustivel", "onibus",
                "metro", "estacionamento", "pedagio", "taxi")) return "Transporte";
        if (containsAny(n, "aluguel", "condominio", "imobiliaria")) return "Moradia";
        if (containsAny(n, "conta de luz", "conta de agua", "energia",
                "saneamento", "internet", "telefone", "celular",
                "assinatura")) return "Contas";
        if (containsAny(n, "escola", "faculdade", "universidade", "curso",
                "mensalidade escolar")) return "Educação";
        if (containsAny(n, "cinema", "hotel", "viagem", "ingresso",
                "streaming")) return "Lazer";
        if (containsAny(n, "loja", "shopping", "ecommerce", "e commerce")) {
            return "Compras online";
        }
        return null;
    }

    static String pluggyCategory(String pluggyCat, boolean income) {
        String n = " " + normalize(pluggyCat) + " ";
        if (n.trim().isEmpty()) return null;
        if (containsAny(n, "salary", "income", "salario", "renda")) {
            return income ? "Salário/Freela" : null;
        }
        if (containsAny(n, "grocer", "supermarket", "mercado")) return "Mercado";
        if (containsAny(n, "restaurant", "food delivery", "delivery")) {
            return "Alimentação/Delivery";
        }
        if (containsAny(n, "transport", "fuel", "taxi", "parking")) return "Transporte";
        if (containsAny(n, "health", "pharmacy", "medical", "saude")) return "Saúde";
        if (containsAny(n, "housing", "rent", "moradia")) return "Moradia";
        if (containsAny(n, "utilit", "bill", "phone", "internet")) return "Contas";
        if (containsAny(n, "subscription", "streaming")) return "Streaming/Assinaturas";
        if (containsAny(n, "shopping", "ecommerce", "online")) return "Compras online";
        if (containsAny(n, "beauty", "beleza")) return "Beleza";
        if (containsAny(n, "education", "educacao")) return "Educação";
        if (containsAny(n, "gambling", "jogos")) return "Jogos de azar";
        if (containsAny(n, "loan", "debt", "financing", "emprestimo",
                "financiamento", "divida")) {
            return income ? null : PluggyImport.CAT_DEBT;
        }
        if (containsAny(n, "fee", "charge", "taxa", "tarifa")) return "Taxas";
        if (containsAny(n, "entertainment", "leisure", "lazer", "travel")) return "Lazer";
        return null;
    }

    // ---------- chave do destinatário ----------

    // Meio de pagamento, nunca estabelecimento nem destinatário aprendido.
    private static final String[] INTERMEDIARIES = {
            "mercado pago", "mercadopago", "pagseguro", "pagbank", "picpay",
            "stone", "cielo", "rede", "getnet", "sumup", "infinitepay",
            "pag seguro", "mp", "pag", "pgto"
    };

    private static final String[] NOISE = {
            "pix", "pagamento", "pagamentos", "compra", "compras", "cartao",
            "credito", "debito", "transferencia", "ted", "doc", "boleto",
            "enviado", "enviada", "recebido", "recebida", "realizado",
            "estorno", "reembolso", "devolucao", "refund",
            "fatura", "renegociacao", "renegociado", "renegociada",
            "divida", "dividas", "emprestimo", "financiamento",
            "quitacao", "acordo", "atrasada", "atrasado", "parcial",
            "minimo", "parcela", "consignado", "amortizacao",
            "realizada", "efetuado", "efetuada", "com", "via", "pelo", "pela",
            "de", "da", "do", "das", "dos", "e", "em", "no", "na", "nos",
            "nas", "para", "por", "ao", "a", "o", "as", "os", "um", "uma",
            "ltda", "me", "eireli", "epp", "sa", "s", "comercio", "servicos",
            "brasil", "br", "com", "www", "http", "https"
    };

    private static final String[] UFS = {
            "ac", "al", "ap", "am", "ba", "ce", "df", "es", "go", "ma", "mt",
            "ms", "mg", "pa", "pb", "pr", "pe", "pi", "rj", "rn", "rs", "ro",
            "rr", "sc", "sp", "se", "to"
    };

    /**
     * Chave estável de quem recebeu (ou pagou): sem acento/caixa/pontuação,
     * sem prefixo de Pix/pagamento/cartão, sem intermediário, sem código,
     * CPF/CNPJ mascarado, cidade/UF e sufixo de empresa.
     * "Pix enviado para Maria Oliveira" -> "maria oliveira".
     * "Pagamento via Mercado Pago para Maria Oliveira" -> "maria oliveira".
     * "MP *IFOOD" -> "ifood". "Compra cartão NETFLIX.COM" -> "netflix".
     */
    public static String extractKey(String desc) {
        if (desc == null) return "";
        String n = normalize(desc).replace('*', ' ');
        n = n.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (n.isEmpty()) return "";

        // Destinatário explícito depois de "para" / remetente depois de "de"
        // quando a descrição é de transferência ou pagamento.
        String segment = n;
        int para = n.lastIndexOf(" para ");
        if (para > 0 && containsAny(" " + n.substring(0, para) + " ",
                "pix", "pagamento", "transferencia", "ted", "debito")) {
            segment = n.substring(para + 6).trim();
        } else {
            int de = n.indexOf(" recebido de ");
            if (de < 0) de = n.indexOf(" recebida de ");
            if (de >= 0) segment = n.substring(de + 13).trim();
        }

        // Intermediário no começo ("mp ifood", "pagseguro maria oliveira",
        // "stone padaria central") sai; o que sobra é o estabelecimento.
        segment = stripIntermediary(segment);

        List<String> tokens = new ArrayList<String>();
        for (String tok : segment.split(" ")) {
            if (tok.isEmpty()) continue;
            if (hasDigit(tok) && !tok.equals("99") && !tok.equals("99app")) continue;
            if (contains(NOISE, tok)) continue;
            tokens.add(tok);
        }
        // Cidade/UF no fim: "... linhares es" perde os dois últimos tokens
        // quando sobra nome suficiente.
        if (tokens.size() >= 3
                && contains(UFS, tokens.get(tokens.size() - 1))) {
            tokens.remove(tokens.size() - 1);
            tokens.remove(tokens.size() - 1);
        } else if (tokens.size() >= 2
                && contains(UFS, tokens.get(tokens.size() - 1))) {
            tokens.remove(tokens.size() - 1);
        }
        // Intermediário que sobrou sozinho não é chave de ninguém.
        String key = join(tokens);
        if (contains(INTERMEDIARIES, key)) return "";
        return key;
    }

    static String stripIntermediary(String segment) {
        String s = segment;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String mid : INTERMEDIARIES) {
                if (s.equals(mid)) return "";
                if (s.startsWith(mid + " ")) {
                    s = s.substring(mid.length()).trim();
                    changed = true;
                }
            }
        }
        return s;
    }

    public static String labelOf(String key) {
        if (key == null || key.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String tok : key.split(" ")) {
            if (tok.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(tok.charAt(0)));
            if (tok.length() > 1) sb.append(tok.substring(1));
        }
        return sb.toString();
    }

    // ---------- persistência do aprendizado (JSON puro) ----------

    public static String encode(List<Association> learned) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        if (learned != null) {
            for (Association a : learned) {
                if (!first) sb.append(',');
                first = false;
                sb.append("{\"prof\":\"").append(PluggyImport.jsonEscape(a.profileId))
                        .append("\",\"key\":\"").append(PluggyImport.jsonEscape(a.key))
                        .append("\",\"label\":\"").append(PluggyImport.jsonEscape(a.label))
                        .append("\",\"cat\":\"").append(PluggyImport.jsonEscape(a.cat))
                        .append("\",\"in\":").append(a.income)
                        .append(",\"auto\":").append(a.auto)
                        .append(",\"ts\":").append(a.updatedTs).append('}');
            }
        }
        return sb.append(']').toString();
    }

    public static List<Association> decode(String json) {
        List<Association> out = new ArrayList<Association>();
        Object root = PluggyImport.parseJson(json == null ? "[]" : json);
        if (!(root instanceof List)) return out;
        for (Object item : (List<?>) root) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) item;
            Association a = new Association();
            a.profileId = PluggyImport.str(m.get("prof"));
            a.key = PluggyImport.str(m.get("key"));
            a.label = PluggyImport.str(m.get("label"));
            a.setCat(PluggyImport.str(m.get("cat")));
            a.income = Boolean.TRUE.equals(m.get("in"));
            a.auto = !Boolean.FALSE.equals(m.get("auto"));
            a.updatedTs = m.get("ts") instanceof Number
                    ? ((Number) m.get("ts")).longValue() : 0;
            if (!a.key.isEmpty() && !a.cat.isEmpty()
                    && find(out, a.profileId, a.key, a.income) == null) {
                out.add(a);
            }
        }
        return out;
    }

    // ---------- utilidades ----------

    static String normalize(String s) {
        return PluggyImport.normalize(s);
    }

    static boolean containsAny(String text, String... needles) {
        for (String needle : needles) if (text.contains(needle)) return true;
        return false;
    }

    static boolean contains(String[] arr, String value) {
        for (String s : arr) if (s.equals(value)) return true;
        return false;
    }

    static boolean hasDigit(String tok) {
        for (int i = 0; i < tok.length(); i++) {
            if (Character.isDigit(tok.charAt(i))) return true;
        }
        return false;
    }

    static String join(List<String> tokens) {
        StringBuilder sb = new StringBuilder();
        for (String tok : tokens) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(tok);
        }
        return sb.toString();
    }
}
