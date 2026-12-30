package br.com.fernandothedev.exemplo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Open Finance pessoal via Pluggy Passport: lógica pura, sem Android.
 *
 * Aqui mora tudo que precisa ser correto e testável fora do aparelho:
 * leitura do JSON da Pluggy, sinal de cada lançamento (conta bancária x
 * cartão), categoria, data, paginação por cursor e o plano de importação
 * idempotente (criar, atualizar, respeitar exclusão manual).
 *
 * A parte Android (tela, HTTP, criptografia do segredo) fica em
 * OpenFinance.java. Nenhuma credencial passa por esta classe além de
 * montar o corpo da autenticação, que nunca é gravado nem registrado.
 */
public final class PluggyImport {

    private PluggyImport() { }

    public static final String API_BASE = "https://api.pluggy.ai";
    public static final String PASSPORT_URL = "https://passport.pluggy.ai";
    public static final int MAX_ITEM_IDS = 5;
    public static final int MAX_PAGES_PER_ACCOUNT = 20;

    // ---------- modelos normalizados ----------

    public static class Account {
        public String id = "";
        public String type = "";        // BANK | CREDIT
        public String subtype = "";
        public String displayName = "";
        public long balanceCents = 0;
        public boolean hasBalance = false;
        public String currency = "BRL";
        public long creditLimitCents = 0; // 0 = a Pluggy não informou
        public int dueDay = 0;            // 0 = não informado
        public int closingDay = 0;        // 0 = não informado

        public boolean isCredit() { return "CREDIT".equalsIgnoreCase(type); }
    }

    public static class Tx {
        public String externalId = "";  // pluggy:<perfil>:<id da transação>
        public String accountExternalId = "";
        public boolean income;
        public long cents;
        public String desc = "";
        public String cat = "Outros";
        public long ts;
        public String tags = "open-finance";
        public boolean cardPayment = false; // perna de pagamento de fatura
    }

    public static class Page {
        public final List<Tx> txs = new ArrayList<Tx>();
        public String next = null;      // URL validada da próxima página
        public int skippedZero = 0;
        public int skippedInvalid = 0;
    }

    /** Resultado do plano de importação sobre os lançamentos que já existem. */
    public static class Plan {
        public final List<Tx> toCreate = new ArrayList<Tx>();
        public final List<Tx> toUpdate = new ArrayList<Tx>();
        public int skippedTombstone = 0;
        public int duplicatesInPayload = 0;
    }

    // ---------- identidade estável ----------

    public static String accountExternalId(String profileId, String accountId) {
        return "pluggy:" + safe(profileId) + ":" + safe(accountId);
    }

    public static String txExternalId(String profileId, String txId,
                                      String accountId, long ts, long cents,
                                      String desc) {
        String id = safe(txId);
        if (!id.isEmpty()) return "pluggy:" + safe(profileId) + ":" + id;
        // Sem id da Pluggy: hash estável do conteúdo, para re-sincronizar
        // reconhecer o mesmo lançamento em vez de duplicar.
        String base = safe(accountId) + "|" + ts + "|" + cents + "|" + safe(desc);
        return "pluggy:" + safe(profileId) + ":hash" + Integer.toHexString(base.hashCode());
    }

    static String safe(String s) { return s == null ? "" : s.trim(); }

    // ---------- itemIds digitados pela pessoa ----------

    public static class ItemIds {
        public final List<String> ids = new ArrayList<String>();
        public String error = null;
    }

    /**
     * Aceita um itemId por linha ou separados por vírgula/espaço.
     * Validação tolerante de UUID: hex com ou sem hífens, 32 a 36 chars.
     */
    public static ItemIds parseItemIds(String text) {
        ItemIds out = new ItemIds();
        if (text == null) text = "";
        String[] parts = text.split("[\\s,;]+");
        for (String raw : parts) {
            String id = raw.trim();
            if (id.isEmpty()) continue;
            if (!isUuidish(id)) {
                out.error = "Um dos itemIds não parece válido: confira se copiou "
                        + "o código inteiro do Passport, um por linha.";
                out.ids.clear();
                return out;
            }
            if (!out.ids.contains(id)) out.ids.add(id);
        }
        if (out.ids.isEmpty()) {
            out.error = "Cole pelo menos um itemId do Passport.";
        } else if (out.ids.size() > MAX_ITEM_IDS) {
            out.error = "O Passport pessoal aceita até " + MAX_ITEM_IDS
                    + " bancos por pessoa. Deixe no máximo " + MAX_ITEM_IDS + " itemIds.";
            out.ids.clear();
        }
        return out;
    }

    static boolean isUuidish(String s) {
        if (s.length() < 32 || s.length() > 36) return false;
        int hex = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '-') continue;
            boolean isHex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!isHex) return false;
            hex++;
        }
        return hex == 32;
    }

    // ---------- autenticação ----------

    /** Corpo do POST /auth. Nunca gravar nem registrar este texto. */
    public static String authBody(String clientId, String clientSecret) {
        return "{\"clientId\":\"" + jsonEscape(safe(clientId))
                + "\",\"clientSecret\":\"" + jsonEscape(clientSecret == null ? "" : clientSecret)
                + "\"}";
    }

    /** A Pluggy já respondeu apiKey e accessToken; aceita os dois. */
    public static String parseAuthToken(String json) {
        Object root = parseJson(json);
        if (!(root instanceof Map)) return null;
        Map<?, ?> m = (Map<?, ?>) root;
        String token = str(m.get("apiKey"));
        if (token.isEmpty()) token = str(m.get("accessToken"));
        return token.isEmpty() ? null : token;
    }

    // ---------- contas ----------

    public static List<Account> parseAccounts(String json) {
        List<Account> out = new ArrayList<Account>();
        Object root = parseJson(json);
        List<?> results = resultsOf(root);
        for (Object item : results) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) item;
            Account ac = new Account();
            ac.id = str(m.get("id"));
            if (ac.id.isEmpty()) continue;
            ac.type = str(m.get("type"));
            ac.subtype = str(m.get("subtype"));
            ac.currency = str(m.get("currencyCode"));
            if (ac.currency.isEmpty()) ac.currency = "BRL";
            if (m.get("balance") instanceof Number) {
                ac.hasBalance = true;
                ac.balanceCents = centsOf(((Number) m.get("balance")).doubleValue());
            }
            String name = str(m.get("marketingName"));
            if (name.isEmpty()) name = str(m.get("name"));
            if (name.isEmpty()) name = ac.isCredit() ? "Cartão de crédito" : "Conta bancária";
            ac.displayName = name + maskedSuffix(str(m.get("number")));
            Object credit = m.get("creditData");
            if (credit instanceof Map) {
                Map<?, ?> c = (Map<?, ?>) credit;
                ac.creditLimitCents = firstCents(c, "creditLimit", "limit", "totalLimit");
                ac.dueDay = dayOfDate(firstStr(c, "balanceDueDate", "dueDate"));
                ac.closingDay = dayOfDate(firstStr(c, "balanceCloseDate", "closeDate"));
            }
            out.add(ac);
        }
        return out;
    }

    /** Só os 4 últimos dígitos, nunca o número inteiro da conta/cartão. */
    static String maskedSuffix(String number) {
        String digits = number == null ? "" : number.replaceAll("[^0-9]", "");
        if (digits.length() < 4) return "";
        return " ••" + digits.substring(digits.length() - 4);
    }

    // ---------- transações ----------

    /**
     * Uma página de GET /v2/transactions. O sinal segue a regra do tipo de
     * conta: no banco, crédito entra e débito sai; no cartão, compra é
     * gasto e pagamento de fatura é a perna que zera a fatura, marcada
     * para não contar como renda nem como gasto de novo.
     */
    public static Page parseTransactions(String json, Account account, String profileId) {
        Page page = new Page();
        Object root = parseJson(json);
        if (root instanceof Map) {
            Object next = ((Map<?, ?>) root).get("next");
            if (next instanceof String) page.next = validateNextUrl((String) next);
        }
        for (Object item : resultsOf(root)) {
            if (!(item instanceof Map)) { page.skippedInvalid++; continue; }
            Map<?, ?> m = (Map<?, ?>) item;
            double amount = m.get("amount") instanceof Number
                    ? ((Number) m.get("amount")).doubleValue() : 0;
            long cents = Math.abs(centsOf(amount));
            if (cents == 0) { page.skippedZero++; continue; }
            long ts = parseDate(str(m.get("date")));
            if (ts <= 0) { page.skippedInvalid++; continue; }
            String desc = cleanDesc(firstStr(m, "description", "descriptionRaw"));
            String pluggyCat = str(m.get("category"));
            String type = str(m.get("type")).toUpperCase(Locale.US);

            Tx t = new Tx();
            t.cents = cents;
            t.ts = ts;
            t.desc = desc;
            t.accountExternalId = accountExternalId(profileId, account.id);
            t.externalId = txExternalId(profileId, str(m.get("id")), account.id,
                    ts, cents, desc);

            if (account.isCredit()) {
                boolean creditLeg = "CREDIT".equals(type)
                        || (type.isEmpty() && amount < 0);
                if (creditLeg && isRefund(desc, pluggyCat)) {
                    t.income = true;
                    t.cat = "Outros";
                    t.tags = "open-finance,estorno";
                } else if (creditLeg) {
                    // Pagamento da fatura: entra na conta do cartão para
                    // abater o que foi comprado, sem virar renda do mês.
                    t.income = true;
                    t.cardPayment = true;
                    t.cat = "Cartão de crédito";
                    t.tags = "open-finance,pagamento-fatura";
                    if (desc.isEmpty()) t.desc = "Pagamento de fatura";
                } else {
                    t.income = false;
                    t.cat = mapCategory(pluggyCat, desc, false);
                    t.tags = tagsFor(pluggyCat);
                }
            } else {
                if ("CREDIT".equals(type)) t.income = true;
                else if ("DEBIT".equals(type)) t.income = false;
                else t.income = amount > 0;
                if (!t.income && isInvoicePayment(desc, pluggyCat)) {
                    // A compra já contou como gasto no cartão; pagar a
                    // fatura pelo banco não pode contar o gasto de novo.
                    t.cardPayment = true;
                    t.cat = "Cartão de crédito";
                    t.tags = "open-finance,pagamento-fatura";
                } else {
                    t.cat = mapCategory(pluggyCat, desc, t.income);
                    t.tags = tagsFor(pluggyCat);
                }
            }
            String currency = str(m.get("currencyCode"));
            if (!currency.isEmpty() && !"BRL".equalsIgnoreCase(currency)) {
                t.tags += ",moeda-" + currency.toLowerCase(Locale.US);
            }
            if (t.desc.isEmpty()) t.desc = t.income ? "Entrada do banco" : "Gasto do banco";
            page.txs.add(t);
        }
        return page;
    }

    static boolean isRefund(String desc, String cat) {
        String n = normalize(desc + " " + cat);
        return n.contains("estorno") || n.contains("refund") || n.contains("reembolso");
    }

    static boolean isInvoicePayment(String desc, String cat) {
        String n = normalize(desc + " " + cat);
        return n.contains("pagamento de fatura") || n.contains("pagamento fatura")
                || n.contains("pagto fatura") || n.contains("fatura cartao")
                || n.contains("credit card payment")
                || n.contains("pagamento cartao de credito")
                || n.contains("pagamento de cartao");
    }

    static String tagsFor(String pluggyCat) {
        String slug = normalize(pluggyCat).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isEmpty()) return "open-finance";
        if (slug.length() > 40) slug = slug.substring(0, 40);
        return "open-finance," + slug;
    }

    public static String cleanDesc(String desc) {
        String d = safe(desc).replaceAll("\\s+", " ");
        if (d.length() > 120) d = d.substring(0, 120).trim();
        return d;
    }

    /**
     * Categoria da Pluggy (geralmente em inglês) para as categorias do
     * Bolso. O que não casa vira Outros, com a categoria original guardada
     * nas tags para não perder a informação.
     */
    public static String mapCategory(String pluggyCat, String desc, boolean income) {
        String n = normalize(pluggyCat);
        if (income && (n.contains("salary") || n.contains("salario")
                || n.contains("income") || n.contains("renda"))) {
            return "Salário/Freela";
        }
        if (n.contains("grocer") || n.contains("mercado") || n.contains("supermarket")
                || n.contains("food and drink") || n.contains("alimentacao")) {
            return "Mercado";
        }
        if (n.contains("transport") || n.contains("transporte") || n.contains("fuel")
                || n.contains("combustivel") || n.contains("taxi") || n.contains("parking")
                || n.contains("estacionamento")) {
            return "Transporte";
        }
        if (n.contains("housing") || n.contains("moradia") || n.contains("rent")
                || n.contains("aluguel")) {
            return "Moradia";
        }
        if (n.contains("utilit") || n.contains("bill") || n.contains("conta")
                || n.contains("phone") || n.contains("telefone") || n.contains("internet")
                || n.contains("energy") || n.contains("energia") || n.contains("water")
                || n.contains("agua")) {
            return "Contas";
        }
        if (n.contains("health") || n.contains("saude") || n.contains("pharmacy")
                || n.contains("farmacia") || n.contains("medical")) {
            return "Saúde";
        }
        if (n.contains("leisure") || n.contains("lazer") || n.contains("entertainment")
                || n.contains("restaurant") || n.contains("restaurante")
                || n.contains("travel") || n.contains("viagem")) {
            return "Lazer";
        }
        if (income) return "Outros";
        return "Outros";
    }

    // ---------- paginação por cursor ----------

    /**
     * O campo next da Pluggy vem como query string pronta ou URL. Só
     * aceita o próprio host da API e o caminho de transações: um next
     * adulterado não pode mandar o app, com a chave, para outro lugar.
     */
    public static String validateNextUrl(String next) {
        if (next == null) return null;
        String n = next.trim();
        if (n.isEmpty() || "null".equalsIgnoreCase(n)) return null;
        if (n.startsWith("?")) return API_BASE + "/v2/transactions" + n;
        if (n.startsWith("/v2/transactions")) return API_BASE + n;
        if (n.startsWith(API_BASE + "/v2/transactions")) return n;
        return null;
    }

    // ---------- plano de importação idempotente ----------

    /**
     * Decide, sem tocar em nada, o que criar e o que atualizar.
     * existingRefIds: refIds dos lançamentos já no aparelho.
     * tombstones: refIds que a pessoa excluiu na mão e não quer de volta.
     */
    public static Plan plan(List<Tx> incoming, Set<String> existingRefIds,
                            Set<String> tombstones) {
        Plan plan = new Plan();
        Set<String> seen = new HashSet<String>();
        for (Tx t : incoming) {
            if (!seen.add(t.externalId)) {
                plan.duplicatesInPayload++;
                continue;
            }
            if (tombstones != null && tombstones.contains(t.externalId)) {
                plan.skippedTombstone++;
                continue;
            }
            if (existingRefIds != null && existingRefIds.contains(t.externalId)) {
                plan.toUpdate.add(t);
            } else {
                plan.toCreate.add(t);
            }
        }
        return plan;
    }

    // ---------- erros HTTP em linguagem de gente ----------

    public static String httpErrorMessage(int code) {
        if (code == 401 || code == 403) {
            return "A Pluggy recusou as credenciais. Confira o Client ID e o "
                    + "Client Secret copiados do Passport e tente de novo.";
        }
        if (code == 404) {
            return "Não achei essa conexão na Pluggy. Confira o itemId: ele fica "
                    + "em Acesso via API, embaixo do banco conectado.";
        }
        if (code == 429) {
            return "A Pluggy pediu para esperar um pouco (limite de chamadas). "
                    + "Tente sincronizar de novo daqui a alguns minutos.";
        }
        if (code >= 500) {
            return "A Pluggy está com problema no servidor agora. "
                    + "Seus dados locais ficaram como estavam; tente mais tarde.";
        }
        return "A sincronização falhou (código " + code + "). "
                + "Seus dados locais ficaram como estavam.";
    }

    // ---------- datas e valores ----------

    public static long centsOf(double amount) {
        return Math.round(amount * 100.0);
    }

    /**
     * ISO 8601 da Pluggy para epoch. Data sem hora vira meio-dia em
     * America/Sao_Paulo, para o lançamento não cair no dia anterior.
     */
    public static long parseDate(String iso) {
        String s = safe(iso);
        if (s.length() < 10) return 0;
        try {
            int year = Integer.parseInt(s.substring(0, 4));
            int month = Integer.parseInt(s.substring(5, 7));
            int day = Integer.parseInt(s.substring(8, 10));
            if (s.length() == 10) {
                Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("America/Sao_Paulo"));
                cal.clear();
                cal.set(year, month - 1, day, 12, 0, 0);
                return cal.getTimeInMillis();
            }
            int hour = Integer.parseInt(s.substring(11, 13));
            int minute = Integer.parseInt(s.substring(14, 16));
            int second = s.length() >= 19 ? Integer.parseInt(s.substring(17, 19)) : 0;
            int millis = 0;
            int idx = 19;
            if (s.length() > idx && s.charAt(idx) == '.') {
                int end = idx + 1;
                while (end < s.length() && Character.isDigit(s.charAt(end))) end++;
                String frac = (s.substring(idx + 1, end) + "000").substring(0, 3);
                millis = Integer.parseInt(frac);
                idx = end;
            }
            long offsetMs = 0;
            if (s.length() > idx) {
                char sign = s.charAt(idx);
                if (sign == '+' || sign == '-') {
                    String off = s.substring(idx + 1).replace(":", "");
                    int oh = Integer.parseInt(off.substring(0, 2));
                    int om = off.length() >= 4 ? Integer.parseInt(off.substring(2, 4)) : 0;
                    offsetMs = (oh * 60L + om) * 60000L;
                    if (sign == '-') offsetMs = -offsetMs;
                }
            }
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            cal.clear();
            cal.set(year, month - 1, day, hour, minute, second);
            cal.set(Calendar.MILLISECOND, millis);
            return cal.getTimeInMillis() - offsetMs;
        } catch (Exception e) {
            return 0;
        }
    }

    static int dayOfDate(String iso) {
        String s = safe(iso);
        if (s.length() < 10) return 0;
        try {
            int d = Integer.parseInt(s.substring(8, 10));
            return d >= 1 && d <= 31 ? d : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------- JSON mínimo (leitura) ----------

    static List<?> resultsOf(Object root) {
        if (root instanceof Map) {
            Object r = ((Map<?, ?>) root).get("results");
            if (r instanceof List) return (List<?>) r;
        }
        if (root instanceof List) return (List<?>) root;
        return new ArrayList<Object>();
    }

    static String str(Object o) {
        return o instanceof String ? ((String) o).trim() : "";
    }

    static String firstStr(Map<?, ?> m, String... keys) {
        for (String k : keys) {
            String v = str(m.get(k));
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    static long firstCents(Map<?, ?> m, String... keys) {
        for (String k : keys) {
            if (m.get(k) instanceof Number) {
                return Math.abs(centsOf(((Number) m.get(k)).doubleValue()));
            }
        }
        return 0;
    }

    public static String jsonEscape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.US).trim();
    }

    /** Parser JSON pequeno: objeto, lista, texto, número, booleano, null. */
    public static Object parseJson(String json) {
        if (json == null) return null;
        try {
            int[] pos = {0};
            Object value = readValue(json, pos);
            skipWs(json, pos);
            return pos[0] == json.length() ? value : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void skipWs(String s, int[] pos) {
        while (pos[0] < s.length()) {
            char c = s.charAt(pos[0]);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos[0]++;
            else break;
        }
    }

    private static Object readValue(String s, int[] pos) {
        skipWs(s, pos);
        if (pos[0] >= s.length()) throw new IllegalArgumentException("fim");
        char c = s.charAt(pos[0]);
        if (c == '{') return readObject(s, pos);
        if (c == '[') return readArray(s, pos);
        if (c == '"') return readString(s, pos);
        if (s.startsWith("true", pos[0])) { pos[0] += 4; return Boolean.TRUE; }
        if (s.startsWith("false", pos[0])) { pos[0] += 5; return Boolean.FALSE; }
        if (s.startsWith("null", pos[0])) { pos[0] += 4; return null; }
        return readNumber(s, pos);
    }

    private static Map<String, Object> readObject(String s, int[] pos) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        pos[0]++; // {
        skipWs(s, pos);
        if (pos[0] < s.length() && s.charAt(pos[0]) == '}') { pos[0]++; return map; }
        while (true) {
            skipWs(s, pos);
            String key = readString(s, pos);
            skipWs(s, pos);
            if (pos[0] >= s.length() || s.charAt(pos[0]) != ':') {
                throw new IllegalArgumentException("esperava :");
            }
            pos[0]++;
            map.put(key, readValue(s, pos));
            skipWs(s, pos);
            if (pos[0] >= s.length()) throw new IllegalArgumentException("fim");
            char c = s.charAt(pos[0]++);
            if (c == '}') return map;
            if (c != ',') throw new IllegalArgumentException("esperava ,");
        }
    }

    private static List<Object> readArray(String s, int[] pos) {
        List<Object> list = new ArrayList<Object>();
        pos[0]++; // [
        skipWs(s, pos);
        if (pos[0] < s.length() && s.charAt(pos[0]) == ']') { pos[0]++; return list; }
        while (true) {
            list.add(readValue(s, pos));
            skipWs(s, pos);
            if (pos[0] >= s.length()) throw new IllegalArgumentException("fim");
            char c = s.charAt(pos[0]++);
            if (c == ']') return list;
            if (c != ',') throw new IllegalArgumentException("esperava ,");
        }
    }

    private static String readString(String s, int[] pos) {
        if (pos[0] >= s.length() || s.charAt(pos[0]) != '"') {
            throw new IllegalArgumentException("esperava texto");
        }
        pos[0]++;
        StringBuilder sb = new StringBuilder();
        while (pos[0] < s.length()) {
            char c = s.charAt(pos[0]++);
            if (c == '"') return sb.toString();
            if (c != '\\') { sb.append(c); continue; }
            if (pos[0] >= s.length()) break;
            char e = s.charAt(pos[0]++);
            switch (e) {
                case '"': sb.append('"'); break;
                case '\\': sb.append('\\'); break;
                case '/': sb.append('/'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'n': sb.append('\n'); break;
                case 'r': sb.append('\r'); break;
                case 't': sb.append('\t'); break;
                case 'u':
                    if (pos[0] + 4 > s.length()) throw new IllegalArgumentException("unicode");
                    sb.append((char) Integer.parseInt(s.substring(pos[0], pos[0] + 4), 16));
                    pos[0] += 4;
                    break;
                default: throw new IllegalArgumentException("escape");
            }
        }
        throw new IllegalArgumentException("texto sem fim");
    }

    private static Double readNumber(String s, int[] pos) {
        int start = pos[0];
        while (pos[0] < s.length()) {
            char c = s.charAt(pos[0]);
            if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.'
                    || c == 'e' || c == 'E') pos[0]++;
            else break;
        }
        if (start == pos[0]) throw new IllegalArgumentException("valor");
        return Double.valueOf(s.substring(start, pos[0]));
    }
}
