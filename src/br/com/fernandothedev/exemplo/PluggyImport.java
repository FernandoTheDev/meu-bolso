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
    public static final int MAX_PAGES_PER_ACCOUNT = 200;
    /** Janela de sobreposição do checkpoint: pendente que virou postado e
        correção do banco dentro dela ainda são relidos. */
    public static final long CHECKPOINT_OVERLAP_MS = 7L * 24 * 3600 * 1000;
    public static final TimeZone TZ_BR = TimeZone.getTimeZone("America/Sao_Paulo");
    /** Pagamento de fatura/dívida cujas compras não estão no app: é
        saída de fluxo do mês, sem ser despesa de consumo. */
    public static final String CAT_DEBT = "Dívidas e financiamentos";

    /** Converte o operationType externo em bits uma única vez, na borda.
        Depois disso a lógica só testa inteiro; nada de toUpperCase nem
        contains repetido por função. */
    public static int opFlags(String operationType) {
        String op = operationType == null ? ""
                : operationType.toUpperCase(Locale.US);
        int f = 0;
        if (op.contains("TARIFA")) f |= OpFlag.TARIFA.bit;
        if (op.contains("ENCARGOS")) f |= OpFlag.ENCARGOS.bit;
        if (op.contains("RENDIMENTO")) f |= OpFlag.RENDIMENTO.bit;
        if (op.contains("FOLHA_PAGAMENTO") || op.contains("PORTABILIDADE_SALARIO")) f |= OpFlag.FOLHA.bit;
        if (op.equals("ESTORNO")) f |= OpFlag.ESTORNO.bit;
        if (op.contains("FATURA")) f |= OpFlag.FATURA.bit;
        if (op.contains("OPERACAO_CREDITO") || op.contains("EMPRESTIMO")
                || op.contains("FINANCIAMENTO") || op.contains("RENEGOCIACAO")
                || op.contains("QUITACAO") || op.contains("AMORTIZACAO")
                || op.contains("CONSIGNADO")) f |= OpFlag.CREDITO.bit;
        if (op.contains("RESGATE")) f |= OpFlag.RESGATE.bit;
        if (op.contains("APLICACAO") || op.equals("APLIC_FINANCEIRA")
                || op.contains("RESGATE_APLIC")) f |= OpFlag.APLICACAO.bit;
        if (op.contains("SAQUE") || op.contains("WITHDRAWAL")
                || op.contains("ATM")) f |= OpFlag.SAQUE.bit;
        if (op.contains("YIELD") || op.contains("INTEREST")
                || op.contains("EARNING") || op.contains("DIVIDEND")
                || op.contains("CASHBACK") || op.contains("REMUNERACAO")
                || op.contains("JUROS")) f |= OpFlag.YIELD.bit;
        return f;
    }

    /** Configuração do usuário para movimentações de dinheiro nos
        indicadores do mês, igual à folha do Mercado Pago: desligado
        por padrão. Ligado, a pessoa escolhe incluir transferência
        para conta própria e/ou saque nas entradas/gastos do mês. */
    public static class FlowSettings {
        public boolean includeOwnTransfers = false;
        public boolean includeWithdrawals = false;
    }

    /**
     * Regra única de fluxo do mês: home, Estatísticas, assistente,
     * orçamento e auditoria leem daqui, sem caminho paralelo. Saldo e
     * extrato sempre mostram o lançamento; aqui decide só se ele entra
     * nos indicadores de entradas/gastos do mês.
     */
    public static boolean countsInFlow(boolean income, CategoryKind cat,
                                       TxKind kind, int tagMask,
                                       long ts, long nowMs,
                                       FlowSettings settings) {
        if (kind == TxKind.BOX || cat == CategoryKind.AJUSTE) return false;
        if (ts > endOfToday(nowMs)) return false;
        if (TagKind.has(tagMask, TagKind.DUPLICADO_PENDENTE)) return false;
        // Sombra comercial do Meu Caixa conciliada com o banco: o
        // dinheiro já conta no crédito bancário, a linha da loja
        // fica no extrato só como metadado comercial.
        if (TagKind.has(tagMask, TagKind.CONCILIADO_BANCO)) return false;
        if (TagKind.has(tagMask, TagKind.SAQUE)) {
            return settings != null && settings.includeWithdrawals;
        }
        if (TagKind.has(tagMask, TagKind.MOVIMENTACAO_INTERNA)) {
            // Só transferência para conta própria pode entrar pela
            // configuração. Resgate de cofrinho/reserva continua fora:
            // é dinheiro guardado voltando, não receita nova.
            return TagKind.has(tagMask, TagKind.CONTA_PROPRIA)
                    && settings != null && settings.includeOwnTransfers;
        }
        if (TagKind.has(tagMask, TagKind.PAGAMENTO_FATURA) || TagKind.has(tagMask, TagKind.ESTORNO)) {
            return false;
        }
        return true;
    }

    /** Motivo curto da decisão, para a auditoria por lançamento. */
    public static String auditReason(boolean income, CategoryKind cat,
                                     TxKind kind, int tagMask,
                                     long ts, long nowMs,
                                     FlowSettings settings,
                                     CatSource catSource) {
        boolean counts = countsInFlow(income, cat, kind, tagMask, ts, nowMs,
                settings);
        String reason;
        if (ts > endOfToday(nowMs)) {
            reason = "Data futura: ainda não entrou no mês";
        } else if (TagKind.has(tagMask, TagKind.CONCILIADO_BANCO)) {
            reason = "Conciliado com o banco: a venda já conta no "
                    + "crédito bancário, esta linha é o registro da loja";
        } else if (TagKind.has(tagMask, TagKind.RENDIMENTO_COFRINHO)) {
            reason = "Rendimento do cofrinho: fora das entradas, "
                    + "igual ao banco";
        } else if (TagKind.has(tagMask, TagKind.COFRINHO_FORA_ENTRADAS)) {
            reason = "Cofrinho: fora das entradas, igual ao banco";
        } else if (TagKind.has(tagMask, TagKind.RESGATE_COFRINHO)) {
            reason = "Resgate de cofrinho: movimentação interna, fora das receitas";
        } else if (TagKind.has(tagMask, TagKind.APLICACAO_COFRINHO)) {
            reason = "Aplicação/cofrinho: movimentação interna, fora dos gastos";
        } else if (TagKind.has(tagMask, TagKind.SAQUE)) {
            reason = counts
                    ? "Saque incluído pela sua configuração"
                    : "Saque: dinheiro mudou de lugar, fora dos gastos";
        } else if (TagKind.has(tagMask, TagKind.CONFIRMAR_RENDIMENTO)) {
            reason = "Rendimento do cofrinho: fora das entradas, "
                    + "igual ao banco";
        } else if (TagKind.has(tagMask, TagKind.CONTA_PROPRIA)) {
            reason = counts
                    ? "Transferência para conta própria incluída pela sua configuração"
                    : "Transferência para conta própria";
        } else if (TagKind.has(tagMask, TagKind.MOVIMENTACAO_INTERNA)) {
            reason = "Movimentação interna: fora dos indicadores";
        } else if (TagKind.has(tagMask, TagKind.ESTORNO)) {
            reason = income
                    ? "Estorno: abate o gasto, fora das receitas"
                    : "Estorno: gasto devolvido, fora dos gastos";
        } else if (TagKind.has(tagMask, TagKind.PAGAMENTO_FATURA)) {
            reason = "Fatura com compras já contabilizadas";
        } else if (TagKind.has(tagMask, TagKind.DIVIDA_EXTERNA)
                || cat == CategoryKind.DIVIDAS) {
            reason = income
                    ? "Empréstimo: fora das receitas"
                    : "Pagamento de dívida externa";
        } else if (TagKind.has(tagMask, TagKind.RENDIMENTO)
                || cat == CategoryKind.RENDIMENTOS) {
            reason = "Rendimento";
        } else if (cat == CategoryKind.AJUSTE) {
            reason = "Ajuste de saldo: fora dos indicadores";
        } else if (kind == TxKind.BOX) {
            reason = "Caixinha: fora dos indicadores";
        } else if (TagKind.has(tagMask, TagKind.DUPLICADO_PENDENTE)) {
            reason = "Duplicado pendente: fora dos indicadores";
        } else {
            reason = income ? "Receita de terceiro" : "Gasto do mês";
        }
        if (catSource == CatSource.MANUAL) {
            return "Manual: " + reason;
        }
        if (catSource == CatSource.LEARNED) {
            return "Aprendido: " + reason;
        }
        return reason;
    }

    // ---------- mês pela data do lançamento (split ano/mês, fuso BR) ----------

    /** Ano*12+mês (0-11) da data local do lançamento. É isto, e só isto,
        que decide em que mês um lançamento entra: nunca a data em que ele
        foi sincronizado, atualizado ou ajustado. */
    /**
     * Índice ano*12+mês0 em America/Sao_Paulo, sem alocar Calendar por
     * lançamento (caminho quente de agregação). Offset vem do TimeZone
     * (respeita horário de verão histórico) e a data civil sai por
     * aritmética de dias (algoritmo civil-from-days), sem objeto novo.
     */
    public static int monthIndex(long ts) {
        long local = ts + TZ_BR.getOffset(ts);
        long days = Math.floorDiv(local, 86400000L);
        long z = days + 719468L;
        long era = Math.floorDiv(z, 146097L);
        long doe = z - era * 146097L;
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        long y = yoe + era * 400;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153;
        long month = mp + (mp < 10 ? 3 : -9); // 1..12, dezembro = 12
        if (month <= 2) y++;
        return (int) (y * 12 + (month - 1));
    }

    public static boolean sameMonth(long ts, long nowMs) {
        return monthIndex(ts) == monthIndex(nowMs);
    }

    /** Início do mês local que contém ts. */
    public static long monthStart(long ts) {
        Calendar c = Calendar.getInstance(TZ_BR);
        c.setTimeInMillis(ts);
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Início do mês local seguinte ao que contém ts (fim exclusivo). */
    public static long nextMonthStart(long ts) {
        Calendar c = Calendar.getInstance(TZ_BR);
        c.setTimeInMillis(monthStart(ts));
        c.add(Calendar.MONTH, 1);
        return c.getTimeInMillis();
    }

    /** Fim do dia local de nowMs: lançamento futuro não conta no mês. */
    public static long endOfToday(long nowMs) {
        Calendar c = Calendar.getInstance(TZ_BR);
        c.setTimeInMillis(nowMs);
        c.set(Calendar.HOUR_OF_DAY, 23);
        c.set(Calendar.MINUTE, 59);
        c.set(Calendar.SECOND, 59);
        c.set(Calendar.MILLISECOND, 999);
        return c.getTimeInMillis();
    }

    // ---------- checkpoint incremental por perfil+conta ----------

    /** Último ponto de parada de uma conta: maior data de lançamento já
        processada e instante da última sincronização bem-sucedida dela. */
    public static class Checkpoint {
        public long lastTxTs = 0;
        public long lastSyncTs = 0;
    }

    /** Desde quando buscar: checkpoint menos a sobreposição. 0 = histórico. */
    public static long fetchSince(Checkpoint cp) {
        if (cp == null || cp.lastTxTs <= 0) return 0;
        return Math.max(0, cp.lastTxTs - CHECKPOINT_OVERLAP_MS);
    }

    /** Lançamento entra na leitura incremental se está na janela ou é
        pendente (pendente pode virar postado fora da janela de data). */
    public static boolean inFetchWindow(Tx t, long sinceMs) {
        return sinceMs <= 0 || t.ts >= sinceMs || t.status == PluggyStatus.PENDING;
    }

    /** Página inteira anterior à janela: parar de paginar. A Pluggy
        entrega do mais novo para o mais antigo; se um dia inverter, a
        página com qualquer lançamento na janela continua a leitura. */
    public static boolean pageBeforeWindow(List<Tx> pageTxs, long sinceMs) {
        if (sinceMs <= 0 || pageTxs == null || pageTxs.isEmpty()) return false;
        for (Tx t : pageTxs) if (inFetchWindow(t, sinceMs)) return false;
        return true;
    }

    /** Novo checkpoint só depois de sucesso; falha mantém o antigo, para
        a próxima sincronização reler o que não foi processado. O ponto de
        parada nunca anda para trás, inclusive na virada do mês. */
    public static Checkpoint advanceCheckpoint(Checkpoint old, List<Tx> fetched,
                                               long syncTs, boolean success) {
        Checkpoint out = new Checkpoint();
        if (old != null) {
            out.lastTxTs = old.lastTxTs;
            out.lastSyncTs = old.lastSyncTs;
        }
        if (!success) return out;
        if (fetched != null) {
            for (Tx t : fetched) {
                if (t.ts > out.lastTxTs && t.ts <= syncTs) out.lastTxTs = t.ts;
            }
        }
        out.lastSyncTs = syncTs;
        return out;
    }

    public static String encodeCheckpoints(Map<String, Checkpoint> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        if (map != null) {
            for (Map.Entry<String, Checkpoint> e : map.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(jsonEscape(e.getKey())).append("\":{\"tx\":")
                        .append(e.getValue().lastTxTs).append(",\"sync\":")
                        .append(e.getValue().lastSyncTs).append('}');
            }
        }
        return sb.append('}').toString();
    }

    public static Map<String, Checkpoint> decodeCheckpoints(String json) {
        Map<String, Checkpoint> out = new LinkedHashMap<String, Checkpoint>();
        Object root = parseJson(json == null || json.isEmpty() ? "{}" : json);
        if (!(root instanceof Map)) return out;
        for (Map.Entry<?, ?> e : ((Map<?, ?>) root).entrySet()) {
            if (!(e.getValue() instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) e.getValue();
            Checkpoint cp = new Checkpoint();
            cp.lastTxTs = m.get("tx") instanceof Number
                    ? ((Number) m.get("tx")).longValue() : 0;
            cp.lastSyncTs = m.get("sync") instanceof Number
                    ? ((Number) m.get("sync")).longValue() : 0;
            out.put(String.valueOf(e.getKey()), cp);
        }
        return out;
    }

    // ---------- modelos normalizados ----------

    public static class Account {
        public String id = "";
        public PluggyAccountKind type = PluggyAccountKind.UNKNOWN;
        public String typeRaw = "";
        public String subtype = "";
        public String displayName = "";
        public long balanceCents = 0;
        public boolean hasBalance = false;
        public String currency = "BRL";
        public long creditLimitCents = 0; // 0 = a Pluggy não informou
        public int dueDay = 0;            // 0 = não informado
        public int closingDay = 0;        // 0 = não informado

        public boolean isCredit() { return type == PluggyAccountKind.CREDIT; }
    }

    public static class Tx {
        public String externalId = "";  // pluggy:<perfil>:<id da transação>
        public String accountExternalId = "";
        public boolean income;
        public long cents;
        public String desc = "";
        public String cat = "Outros";
        public CategoryKind catKind = CategoryKind.OUTROS;
        public void setCat(String c) { cat = c; catKind = CategoryKind.fromKey(c); }
        public long ts;
        public String tags = "open-finance";
        public int tagMask = TagKind.OPEN_FINANCE.bit;
        public void setTags(String t) { tags = t == null ? "" : t; tagMask = TagKind.maskOf(tags); }
        public boolean cardPayment = false; // perna de pagamento de fatura
        public PluggyStatus status = PluggyStatus.UNKNOWN;
        public String operationType = "";   // borda externa; lógica usa opFlags
        public int opFlags = 0;
        // false = fica no extrato e no saldo, mas não é entrada nem gasto
        // do mês (movimentação interna, fatura, agendado futuro, duplicado).
        public boolean countsFlow = true;
        // Categorização adaptativa: origem, chave do destinatário e
        // sugestão pendente (confiança média, categoria ainda é Outros).
        public CatSource catSource = CatSource.NONE;
        public String catKey = "";
        public String suggestedCat = "";
        public CategoryKind suggestedCatKind = CategoryKind.CUSTOM;
        public void setSuggestedCat(String c) { suggestedCat = c == null ? "" : c; suggestedCatKind = CategoryKind.fromKey(suggestedCat); }
        public boolean suggestionDismissed = false;
        public String profileId = "";   // dono do lançamento (migração local)
    }

    /**
     * Prova de que as compras de um cartão já estão contabilizadas no
     * app: cartão vinculado no Open Finance com compras importadas ou
     * cartão local com compras/parcelas lançadas. Sem essa prova,
     * pagar a fatura é saída de dívida externa, não duplicação.
     */
    public static class CardEvidence {
        public String profileId = "";       // "" = vale para a casa toda
        public String name = "";            // nome do cartão/conta vinculada
        public String accountExternalId = "";
        public long purchaseCents = 0;      // compras já contabilizadas
        public long invoiceCents = 0;       // fatura conhecida, se houver
        public boolean hasPurchases = false;
    }

    /** Contexto para decidir fatura vinculada x dívida externa. */
    public static class DebtContext {
        public final List<CardEvidence> cards = new ArrayList<CardEvidence>();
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
        long h = 1469598103934665603L;
        for (int i = 0; i < base.length(); i++) {
            h ^= base.charAt(i);
            h *= 1099511628211L;
        }
        return "pluggy:" + safe(profileId) + ":hash" + Long.toHexString(h);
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
            ac.typeRaw = str(m.get("type")); ac.type = PluggyAccountKind.fromKey(ac.typeRaw);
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
            ac.displayName = cleanAccountName(name) + maskedSuffix(str(m.get("number")));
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

    /**
     * Nome exibido da conta vinculada, curto: "Mercado Pago (Conta
     * corrente)" vira "Mercado Pago", porque o subtítulo já diz o tipo
     * e o nome longo cortava na home.
     */
    public static String cleanAccountName(String name) {
        String n = safe(name).replaceAll("\\s+", " ");
        int paren = n.indexOf('(');
        if (paren > 0) n = n.substring(0, paren).trim();
        if (n.endsWith("-")) n = n.substring(0, n.length() - 1).trim();
        return n.isEmpty() ? safe(name) : n;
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
        return parseTransactions(json, account, profileId, "", System.currentTimeMillis());
    }

    public static Page parseTransactions(String json, Account account, String profileId,
                                         String ownerName, long nowMs) {
        return parseTransactions(json, account, profileId, ownerName, nowMs, null);
    }

    public static Page parseTransactions(String json, Account account, String profileId,
                                         String ownerName, long nowMs,
                                         List<Categorizer.Association> learned) {
        return parseTransactions(json, account, profileId, ownerName, nowMs,
                learned, null);
    }

    public static Page parseTransactions(String json, Account account, String profileId,
                                         String ownerName, long nowMs,
                                         List<Categorizer.Association> learned,
                                         DebtContext debtContext) {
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
            String descRaw = cleanDesc(str(m.get("descriptionRaw")));
            String pluggyCat = str(m.get("category"));
            String type = str(m.get("type")).toUpperCase(Locale.US);
            String status = str(m.get("status")).toUpperCase(Locale.US);
            String operationType = str(m.get("operationType")).toUpperCase(Locale.US);
            String extra = str(m.get("operationTypeAdditionalInfo"));
            // Texto completo para classificar: no Passport a category
            // costuma vir nula, então a descrição é a fonte principal.
            String classifyText = desc + " " + descRaw + " " + extra + " " + pluggyCat;

            Tx t = new Tx();
            t.cents = cents;
            t.ts = ts;
            t.desc = desc;
            t.accountExternalId = accountExternalId(profileId, account.id);
            // cents assinado: débito e crédito iguais sem id não colapsam
            t.externalId = txExternalId(profileId, str(m.get("id")), account.id,
                    ts, amount < 0 ? -cents : cents, desc);
            t.status = PluggyStatus.fromKey(status);
            t.operationType = operationType; t.opFlags = opFlags(operationType);
            t.profileId = profileId == null ? "" : profileId;

            if (account.isCredit()) {
                boolean creditLeg = "CREDIT".equals(type)
                        || (type.isEmpty() && amount < 0);
                if (creditLeg && (isRefund(classifyText, pluggyCat)
                        || OpFlag.has(t.opFlags, OpFlag.ESTORNO))) {
                    t.income = true;
                    applyClassification(t, Categorizer.classify(desc, descRaw + " " + extra,
                            pluggyCat, t.opFlags, false, profileId, learned));
                    t.countsFlow = false;
                    t.setCat("Estorno");
                    t.setTags("open-finance,estorno");
                } else if (creditLeg) {
                    // Pagamento da fatura: entra na conta do cartão para
                    // abater o que foi comprado, sem virar renda do mês.
                    t.income = true;
                    t.cardPayment = true;
                    t.countsFlow = false;
                    t.setCat("Cartão de crédito");
                    t.setTags("open-finance,pagamento-fatura");
                    if (desc.isEmpty()) t.desc = "Pagamento de fatura";
                } else {
                    t.income = false;
                    applyClassification(t, Categorizer.classify(desc, descRaw + " " + extra,
                            pluggyCat, t.opFlags, false, profileId, learned));
                    t.setTags(tagsFor(pluggyCat));
                }
            } else {
                if ("CREDIT".equals(type)) t.income = true;
                else if ("DEBIT".equals(type)) t.income = false;
                else t.income = amount > 0;
                // Escolha aprendida de Rendimentos vence o padrão de
                // rendimento do cofrinho fora das entradas: se a
                // pessoa recategorizou e mandou aplicar no futuro, a
                // sincronização obedece.
                Categorizer.Association yieldAssoc = t.income
                        && isSavingsYield(classifyText, t.opFlags)
                        ? learnedFor(learned, profileId, desc, descRaw,
                                true) : null;
                if (yieldAssoc != null && yieldAssoc.auto
                        && yieldAssoc.catKind == CategoryKind.RENDIMENTOS) {
                    applyLearnedCategory(t, yieldAssoc);
                // Sinal forte explícito (resgate, rendimento, saque,
                // aplicação, conta própria) decide antes do
                // aprendizado genérico de contraparte.
                } else if (applyStrongMovement(t, classifyText, ownerName)) {
                    // tratado: resgate fora das receitas, rendimento
                    // contando uma vez, saque fora dos gastos.
                } else {
                // Aprendizado da pessoa manda no resto: se ela já disse
                // que Nu Pagamentos é dívida externa ou conta própria,
                // a sincronização obedece.
                Categorizer.Association learnedAssoc = learnedFor(
                        learned, profileId, desc, descRaw, t.income);
                if (learnedAssoc != null && learnedAssoc.auto) {
                    applyLearnedCategory(t, learnedAssoc);
                } else if (learnedAssoc != null) {
                    t.setCat("Outros");
                    t.catSource = CatSource.SUGGESTED;
                    t.setSuggestedCat(learnedAssoc.cat);
                    t.catKey = learnedAssoc.key;
                    t.setTags("open-finance");
                    if (learnedAssoc.catKind == CategoryKind.DIVIDAS
                            || learnedAssoc.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
                        t.setTags(t.tags + ",confirmar-divida");
                    }
                } else if (applyDebtDecision(t, classifyText, pluggyCat,
                        ownerName, debtContext, false, false)) {
                    // Fatura/dívida decidida com sinais combinados:
                    // vinculada com compras no app fica fora do fluxo;
                    // externa conta como saída em Dívidas e
                    // financiamentos; ambígua conta e pede confirmação.
                } else if (isInvestmentAccount(account)
                        && !OpFlag.has(t.opFlags, OpFlag.RENDIMENTO)
                        && !normalize(classifyText).contains("rendimento")) {
                    // Conta de investimento: aplicar/resgatar é o dinheiro
                    // mudando de lugar, não gasto nem renda do mês.
                    t.countsFlow = false;
                    t.setCat("Movimentação interna");
                    t.setTags("open-finance,movimentacao-interna");
                } else if (isInternalMovement(classifyText, t.opFlags, ownerName)) {
                    // Dinheiro que só mudou de lugar (aplicação, resgate,
                    // caixinha/reserva, transferência entre contas próprias):
                    // continua no extrato e no saldo, fora do fluxo do mês.
                    // Era isto que inflava entradas E gastos sem mudar o saldo.
                    t.countsFlow = false;
                    t.setCat("Movimentação interna");
                    t.setTags("open-finance,movimentacao-interna");
                } else if (t.income && (isRefund(classifyText, pluggyCat)
                        || OpFlag.has(t.opFlags, OpFlag.ESTORNO))) {
                    // Estorno não é renda: devolve um gasto. Fora das
                    // entradas; se o gasto original estiver no extrato,
                    // o par sai do fluxo junto (markRefundPairs).
                    t.countsFlow = false;
                    t.setCat("Estorno");
                    t.setTags("open-finance,estorno");
                } else {
                    applyClassification(t, Categorizer.classify(desc, descRaw + " " + extra,
                            pluggyCat, t.opFlags, t.income, profileId, learned));
                    t.setTags(tagsFor(pluggyCat));
                }
                }
            }
            if (t.catKind == CategoryKind.MOVIMENTACAO_INTERNA
                    && !TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA)) {
                t.setTags(t.tags + ",movimentacao-interna");
            }
            String currency = str(m.get("currencyCode"));
            if (!currency.isEmpty() && !"BRL".equalsIgnoreCase(currency)) {
                // sem cotação offline, moeda estrangeira não conta
                // como se fosse real no fluxo do mês
                t.countsFlow = false;
                t.setTags(t.tags + ",moeda-" + currency.toLowerCase(Locale.US));
            }
            if (PluggyStatus.fromKey(status) == PluggyStatus.PENDING && ts > nowMs) {
                // Agendado/parcela futura: ainda não mexeu no mês. Compra de
                // cartão pendente já realizada tem data passada e conta.
                t.countsFlow = false;
                t.setTags(t.tags + ",pendente-futuro");
            }
            if (t.desc.isEmpty()) t.desc = t.income ? "Entrada do banco" : "Gasto do banco";
            page.txs.add(t);
        }
        return page;
    }

    static boolean isInvestmentAccount(Account account) {
        String sub = account.subtype == null ? ""
                : account.subtype.toUpperCase(Locale.US);
        return sub.contains("INVEST");
    }

    static boolean isRefund(String desc, String cat) {
        String n = normalize(desc + " " + cat);
        // "Devolução de Pix enviado ZAMP S.A." é estorno com outro nome:
        // sem "devolucao" aqui, a devolução contava como entrada e o
        // gasto original continuava contando, inflando os dois lados.
        return n.contains("estorno") || n.contains("refund")
                || n.contains("reembolso") || n.contains("devolucao")
                || n.contains("chargeback");
    }

    // ---------- estados do swipe para sincronizar (lógica pura) ----------

    /** Texto curto do indicador enquanto a pessoa puxa a home. */
    public static String pullLabel(float pullPx, float thresholdPx,
                                   boolean syncing, boolean configured) {
        if (syncing) return "Sincronizando...";
        if (!configured) return "Configure o Open Finance no Perfil";
        return pullPx >= thresholdPx
                ? "Solte para sincronizar" : "Puxe para sincronizar";
    }

    /** Texto curto ao terminar: atualizado, já estava, ou falhou. */
    public static String syncDoneLabel(int newCount, int updatedCount,
                                       boolean ok, boolean configured) {
        if (!configured) return "Configure o Open Finance no Perfil";
        if (!ok && newCount == 0 && updatedCount == 0) {
            return "Não deu para sincronizar";
        }
        if (newCount == 0 && updatedCount == 0) return "Já estava atualizado";
        return "Atualizado agora";
    }

    static boolean isInvoicePayment(String desc, String cat) {
        String n = normalize(desc + " " + cat);
        return n.contains("pagamento de fatura") || n.contains("pagamento fatura")
                || n.contains("pagto fatura") || n.contains("fatura cartao")
                || n.contains("fatura atrasada") || n.contains("acordo fatura")
                || n.contains("renegociacao fatura")
                || n.contains("renegociacao de fatura")
                || n.contains("credit card payment")
                || n.contains("pagamento cartao de credito")
                || n.contains("pagamento de cartao") || n.contains("pagto cartao")
                || n.contains("pagamento parcial") || n.contains("pagto parcial")
                || n.contains("pagamento minimo") || n.contains("fatura parcial")
                || n.contains("pagamento recebido fatura");
    }

    /** Empréstimo/financiamento/dívida: sinal da instituição ou
        descrição clara. Nome de banco sozinho nunca entra aqui. */
    public static boolean isLoanMovement(String text, int opFlags) {
        if (OpFlag.has(opFlags, OpFlag.CREDITO)) return true;
        String n = " " + normalize(text) + " ";
        String[] phrases = {
                "emprestimo", "financiamento", "credito pessoal",
                "parcela emprestimo", "parcela financiamento",
                "amortizacao", "antecipacao de recebiveis",
                "renegociacao", "renegociado", "renegociada",
                "quitacao", "quitar divida", "acordo de divida",
                "pagamento de divida", "pagamento divida", "consignado"
        };
        for (String phrase : phrases) if (n.contains(phrase)) return true;
        return false;
    }

    /** Sinal de pagamento de dívida: renegociação, quitação, acordo,
        empréstimo/financiamento ou boleto para instituição financeira.
        Boleto sozinho e banco sozinho não provam dívida. */
    public static boolean isDebtPaymentSignal(String text, int opFlags) {
        if (isLoanMovement(text, opFlags)) return true;
        String n = " " + normalize(text) + " ";
        if (n.contains(" divida ") || n.contains("dividas")) return true;
        return n.contains("boleto") && !institutionKey(text).isEmpty();
    }

    // Instituições financeiras conhecidas: {chave, apelidos normalizados}.
    // Serve para casar contraparte com cartão vinculado e para perceber
    // ambiguidade, nunca para classificar sozinha.
    private static final String[][] INSTITUTIONS = {
            {"nubank", "nu pagamentos", "nubank", "nu financeira", "nu"},
            {"itau", "itau", "itaucard"},
            {"bradesco", "bradesco"},
            {"santander", "santander"},
            {"banco-do-brasil", "banco do brasil", "bb"},
            {"caixa", "caixa economica", "caixa"},
            {"inter", "banco inter", "inter"},
            {"c6", "c6 bank", "c6"},
            {"mercado-pago", "mercado pago", "mercadopago"},
            {"pagbank", "pagbank", "pagseguro"},
            {"picpay", "picpay"},
            {"safra", "banco safra", "safra"},
            {"original", "banco original", "original"},
            {"neon", "neon"},
            {"pan", "banco pan", "pan"},
            {"bmg", "banco bmg", "bmg"},
            {"bv", "banco bv", "bv financeira"},
            {"daycoval", "daycoval"},
            {"sicredi", "sicredi"},
            {"sicoob", "sicoob"},
            {"will", "will bank"},
            {"next", "next"},
            {"digio", "digio"},
            {"porto", "porto bank", "portoseguro", "porto seguro"},
    };

    /** Chave da instituição citada no texto, ou "" se nenhuma. */
    public static String institutionKey(String text) {
        String n = " " + normalize(text).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ") + " ";
        for (String[] inst : INSTITUTIONS) {
            for (int i = 1; i < inst.length; i++) {
                String alias = inst[i];
                // Apelido curto ("nu", "bb", "bv", "pan") só como token
                // inteiro, para não casar dentro de nome de pessoa.
                if (alias.length() <= 3) {
                    if (n.contains(" " + alias + " ")) return inst[0];
                } else if (n.contains(alias)) {
                    return inst[0];
                }
            }
        }
        return "";
    }

    /** A contraparte é essencialmente a instituição (sem nome de pessoa)? */
    static boolean counterpartyIsInstitution(String desc) {
        String key = Categorizer.extractKey(desc);
        if (key.isEmpty()) {
            // "Pix enviado Mercado Pago": o intermediário é a contraparte.
            return !institutionKey(desc).isEmpty();
        }
        String inst = institutionKey(key);
        if (inst.isEmpty()) return false;
        for (String tok : key.split(" ")) {
            boolean generic = tok.equals("banco") || tok.equals("conta")
                    || tok.equals("financeira") || tok.equals("pagamentos")
                    || tok.equals("bank") || tok.equals("economica");
            if (!generic && institutionKey(tok).isEmpty()
                    && !inst.replace("-", " ").contains(tok)) {
                return false; // sobrou nome de pessoa/empresa
            }
        }
        return true;
    }

    static Categorizer.Association learnedFor(
            List<Categorizer.Association> learned, String profileId,
            String desc, String descRaw, boolean income) {
        if (learned == null) return null;
        String key = Categorizer.extractKey(desc);
        Categorizer.Association a = Categorizer.find(
                learned, profileId, key, income);
        if (a == null && descRaw != null && !descRaw.equals(desc)) {
            a = Categorizer.find(learned, profileId,
                    Categorizer.extractKey(descRaw), income);
        }
        return a;
    }

    static void applyLearnedCategory(Tx t, Categorizer.Association assoc) {
        t.setCat(assoc.cat);
        t.catSource = CatSource.LEARNED;
        t.setSuggestedCat("");
        t.catKey = assoc.key;
        t.cardPayment = false;
        if (assoc.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
            t.countsFlow = false;
            t.setTags("open-finance,movimentacao-interna,conta-propria");
        } else if (assoc.catKind == CategoryKind.DIVIDAS) {
            t.countsFlow = true;
            t.setTags("open-finance,divida-externa");
        } else {
            t.countsFlow = true;
            t.setTags("open-finance");
        }
    }

    /** Dono como contraparte: nome completo no texto é prova; só o
        primeiro nome com sobrenome é indício (pode ser parente). */
    static int ownerMatch(String text, String ownerName) {
        String owner = normalize(ownerName);
        if (owner.isEmpty()) return 0;
        String n = " " + normalize(text).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ") + " ";
        if (owner.contains(" ") && n.contains(" " + owner + " ")) return 2;
        String first = firstToken(owner);
        String key = Categorizer.extractKey(text);
        if (keyHasOwner(key, first)) return 1;
        return 0;
    }

    /** Cartão com compras no app que corresponde a este pagamento. */
    static CardEvidence matchingCard(Tx t, String text, DebtContext ctx) {
        if (ctx == null) return null;
        String inst = institutionKey(text);
        String key = Categorizer.extractKey(t.desc);
        CardEvidence best = null;
        for (CardEvidence ev : ctx.cards) {
            if (ev.profileId != null && !ev.profileId.isEmpty()
                    && !ev.profileId.equals(t.profileId)) continue;
            boolean match = false;
            String evInst = institutionKey(ev.name);
            if (!inst.isEmpty() && inst.equals(evInst)) match = true;
            if (!match && ev.accountExternalId != null
                    && ev.accountExternalId.equals(t.accountExternalId)
                    && ev.hasPurchases) match = true;
            if (!match && !key.isEmpty()) {
                // Nome do cartão local citado na descrição ("fatura
                // Nubank", cartão chamado "Nubank Roxinho").
                String evName = normalize(ev.name);
                for (String tok : evName.split(" ")) {
                    if (tok.length() >= 4 && !tok.equals("cartao")
                            && !tok.equals("credito") && !tok.equals("banco")
                            && (" " + key + " ").contains(" " + tok + " ")) {
                        match = true;
                        break;
                    }
                }
            }
            if (!match) continue;
            if (best == null || (ev.hasPurchases && !best.hasPurchases)) {
                best = ev;
            }
        }
        return best;
    }

    /** Valor compatível com a fatura/compras conhecidas do cartão. */
    static boolean amountCompatible(Tx t, CardEvidence ev) {
        long known = Math.max(ev.invoiceCents, ev.purchaseCents);
        if (known <= 0) return true; // compras existem, total desconhecido
        // Pagamento parcial/mínimo é menor; pagamento maior que tudo que
        // foi comprado no app é dívida de fora (renegociação antiga).
        return t.cents <= known + Math.max(100, known / 50);
    }

    /**
     * Decisão de fatura/dívida com sinais combinados. Retorna true se
     * tratou o lançamento. Conceitos separados: saldo sempre mexe;
     * fluxo do mês só quando o dinheiro sai para dívida externa;
     * consumo nunca ganha categoria nova aqui.
     *
     * - fatura com compras já contabilizadas: fora do fluxo;
     * - fatura/dívida externa: saída em Dívidas e financiamentos;
     * - contraparte é o dono: transferência própria, fora do fluxo;
     * - só nome de instituição: conta em Outros e pede confirmação;
     * - entrada de empréstimo: fora da renda.
     */
    public static boolean applyDebtDecision(Tx t, String classifyText,
                                            String pluggyCat, String ownerName,
                                            DebtContext ctx,
                                            boolean wasInvoice,
                                            boolean wasLoan) {
        String text = (t.desc == null ? "" : t.desc) + " "
                + (classifyText == null ? "" : classifyText);
        boolean invoiceSignal = wasInvoice
                || isInvoicePayment(text, pluggyCat) || OpFlag.has(t.opFlags, OpFlag.FATURA);
        boolean debtSignal = wasLoan || isDebtPaymentSignal(text, t.opFlags);
        if (t.income) {
            if (debtSignal && !isRefund(text, pluggyCat)) {
                // Empréstimo liberado não é renda: fica no saldo e no
                // extrato, fora das entradas do mês.
                t.countsFlow = false;
                t.cardPayment = false;
                t.setCat(CAT_DEBT);
                t.catSource = CatSource.AUTO;
                t.setSuggestedCat("");
                t.setTags("open-finance,financiamento,emprestimo-entrada");
                if (t.catKey == null || t.catKey.isEmpty()) {
                    t.catKey = Categorizer.extractKey(t.desc);
                }
                return true;
            }
            return false;
        }
        int owner = ownerMatch(text, ownerName);
        if (!invoiceSignal && !debtSignal) {
            // Sem sinal de fatura/dívida: nome de instituição sozinho
            // não classifica. Pix para a instituição pode ser fatura
            // externa, conta própria ou pagamento a terceiro: conta
            // como saída em Outros e oferece confirmação discreta.
            if (owner == 2) return false; // interna decide depois
            if (counterpartyIsInstitution(t.desc)
                    && looksLikeTransfer(t.desc)) {
                t.countsFlow = true;
                t.cardPayment = false;
                t.setCat("Outros");
                t.catSource = CatSource.SUGGESTED;
                t.setSuggestedCat(owner == 1
                        ? "Movimentação interna" : CAT_DEBT);
                t.setTags("open-finance,instituicao-financeira,confirmar-divida");
                t.catKey = Categorizer.extractKey(t.desc);
                return true;
            }
            return false;
        }
        // Sinal explícito de fatura/dívida a partir daqui.
        if (owner == 2) {
            // Contraparte é o dono: dinheiro mudando de banco, mesmo
            // citando instituição ou fatura.
            t.setTags("open-finance");
            markInternal(t, TagKind.CONTA_PROPRIA);
            t.cardPayment = false;
            return true;
        }
        CardEvidence ev = invoiceSignal ? matchingCard(t, text, ctx) : null;
        if (ev != null && ev.hasPurchases && amountCompatible(t, ev)) {
            // As compras já contaram como gasto; pagar a fatura não
            // conta de novo. Saldo da conta cai normalmente.
            t.cardPayment = true;
            t.countsFlow = false;
            t.setCat("Cartão de crédito");
            t.catSource = CatSource.AUTO;
            t.setSuggestedCat("");
            t.setTags("open-finance,pagamento-fatura");
            if (t.catKey == null || t.catKey.isEmpty()) {
                t.catKey = Categorizer.extractKey(t.desc);
            }
            return true;
        }
        // Fatura de cartão externo, renegociação, quitação ou parcela:
        // saída financeira do mês, sem ser consumo novo.
        t.cardPayment = false;
        t.countsFlow = true;
        t.setCat(CAT_DEBT);
        t.catSource = CatSource.AUTO;
        t.setSuggestedCat("");
        t.setTags("open-finance,divida-externa"
                + (isLoanMovement(text, t.opFlags) ? ",financiamento" : ""));
        if (t.catKey == null || t.catKey.isEmpty()) {
            t.catKey = Categorizer.extractKey(t.desc);
        }
        return true;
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

    /** Rendimento reconhecido pelo texto/tipo. Rendimento do saldo
        conta uma vez como receita; rendimento de cofrinho, reserva
        ou caixinha fica fora das entradas do mês, igual à definição
        do banco (o assistente do Mercado Pago admitiu que somou os
        R$ 0,09 do Cofrinho "Casa" nas entradas, mas esse valor não
        aparece no total de entradas dele; Fernando escolheu bater
        exato com o banco). */
    public static boolean isYield(String text, int opFlags) {
        if (OpFlag.has(opFlags, OpFlag.RENDIMENTO) || OpFlag.has(opFlags, OpFlag.YIELD)) {
            return true;
        }
        String n = " " + normalize(text) + " ";
        return n.contains("rendimento") || n.contains("cashback")
                || n.contains("dividendo")
                || n.contains("juros recebidos")
                || n.contains("juros creditados")
                || n.contains("juros sobre saldo")
                || n.contains("juros do cofrinho")
                || n.contains("juros da reserva")
                || n.contains("credito de rendimento")
                || n.contains("rendimento diario")
                || n.contains("seu dinheiro rendeu")
                || n.contains("dinheiro rendeu")
                || n.contains("cofrinho rendeu")
                || n.contains("reserva rendeu")
                || n.contains("caixinha rendeu")
                || n.contains("reserva rende")
                || n.contains("remuneracao da conta")
                || n.contains("remuneracao do saldo")
                || n.contains("conta remunerada rendeu");
    }

    /**
     * Sinal de transferência de terceiro: Pix/TED recebido de alguém.
     * "Pix recebido de Reserva Restaurante" e "Pix recebido de Maria
     * - reserva de mesa" são receita de terceiro, não cofrinho do
     * banco, mesmo citando "reserva" (falso positivo corrigido na
     * 1.7.0 a partir de relatório externo conferido no código).
     */
    static boolean isThirdPartyTransfer(String paddedNorm) {
        return paddedNorm.contains(" pix ")
                || paddedNorm.contains("transferencia recebida")
                || paddedNorm.contains("ted recebida")
                || paddedNorm.contains("recebido de")
                || paddedNorm.contains("recebida de")
                || paddedNorm.contains("deposito de");
    }

    /**
     * Sinal forte de cofrinho/reserva do próprio banco: produto do
     * banco citado como origem ("do cofrinho", "da reserva",
     * "cofrinho rendeu", "reserva do mercado pago") ou descrição
     * genérica que começa pelo produto ("Cofrinho", "Cofrinho Casa",
     * "Caixinha Viagem", "Reserva" sozinha). A palavra "reserva"
     * solta no nome de um terceiro ou numa observação ("reserva de
     * mesa") não basta.
     */
    static boolean hasStrongSavingsSignal(String paddedNorm) {
        String[] phrases = {
                "do cofrinho", "da caixinha", "da reserva",
                "no cofrinho", "na caixinha", "na reserva",
                "cofrinho rendeu", "caixinha rendeu", "reserva rendeu",
                "reserva rende", "juros do cofrinho", "juros da reserva",
                "cofrinho mercado pago", "reserva mercado pago",
                "reserva do mercado pago", "reserva programada",
                "conta remunerada"
        };
        for (String phrase : phrases)
            if (paddedNorm.contains(phrase)) return true;
        String t = paddedNorm.trim();
        return t.equals("cofrinho") || t.startsWith("cofrinho ")
                || t.equals("caixinha") || t.startsWith("caixinha ")
                || t.equals("reserva");
    }

    /** Rendimento de cofrinho/reserva/caixinha: fora das entradas
        do mês, igual ao banco. Rendimento do saldo/conta, sem citar
        cofrinho/reserva/caixinha, continua contando em Rendimentos.
        Exige sinal forte do produto do banco: Pix de terceiro com
        "reserva" no nome não é rendimento de cofrinho. */
    public static boolean isSavingsYield(String text, int opFlags) {
        if (!isYield(text, opFlags)) return false;
        if (isSavingsRescue(text, opFlags)) return false;
        String n = " " + normalize(text) + " ";
        if (hasStrongSavingsSignal(n)) return true;
        if (isThirdPartyTransfer(n)) return false;
        return n.contains("cofrinho") || n.contains("caixinha");
    }

    /**
     * Crédito pequeno citando cofrinho/reserva/caixinha sem sinal de
     * resgate, aplicação ou rendimento ("Cofrinho", "Reserva"): pode
     * ser o rendimento de centavos com descrição genérica do banco,
     * mas também pode ser principal voltando. Fica fora das
     * entradas, igual ao banco, sem sugestão empurrando para
     * contar; recategorizar manualmente continua possível e vence.
     */
    public static boolean isAmbiguousYieldCredit(String text, long cents) {
        if (cents <= 0 || cents > 1000) return false;
        if (isYield(text, 0) || isSavingsRescue(text, 0)
                || isSavingsDeposit(text, 0)) return false;
        String n = " " + normalize(text) + " ";
        // Pix/TED de terceiro nunca é o crédito genérico do cofrinho,
        // mesmo com "reserva" no nome ou na observação.
        if (isThirdPartyTransfer(n)) return false;
        return hasStrongSavingsSignal(n);
    }

    /** Resgate de cofrinho/reserva/aplicação voltando para a conta:
        dinheiro guardado mudando de lugar, nunca receita. Inclui as
        descrições genéricas do Mercado Pago sem a palavra resgate
        ("dinheiro retirado", "retirada do cofrinho"). */
    public static boolean isSavingsRescue(String text, int opFlags) {
        if (OpFlag.has(opFlags, OpFlag.RESGATE)) return true;
        String n = " " + normalize(text) + " ";
        String[] phrases = {
                "resgate", "resgatado", "dinheiro retirado",
                "retirada do cofrinho", "retirada da reserva",
                "retirada da caixinha", "retirado do cofrinho",
                "retirado da reserva", "retirado da caixinha",
                "volta da reserva", "voltou da reserva",
                "volta do cofrinho", "saida do cofrinho",
                "saida da reserva", "dinheiro que voltou"
        };
        for (String phrase : phrases) if (n.contains(phrase)) return true;
        return false;
    }

    /** Dinheiro guardando em cofrinho/reserva/aplicação: fora dos
        gastos, igual ao resgate fora das receitas. */
    public static boolean isSavingsDeposit(String text, int opFlags) {
        if (OpFlag.has(opFlags, OpFlag.APLICACAO)) return true;
        String n = " " + normalize(text) + " ";
        String[] phrases = {
                "aplicacao", "aplicado", "dinheiro guardado",
                "guardado no cofrinho", "guardado na reserva",
                "guardado na caixinha", "guardar no cofrinho",
                "guardar na reserva", "deposito no cofrinho",
                "deposito na reserva", "dinheiro reservado",
                "reserva programada", "guardar na caixinha"
        };
        for (String phrase : phrases) if (n.contains(phrase)) return true;
        return false;
    }

    /** Saque em dinheiro vivo, por sinal real: operationType de saque
        ou descrição de ATM/terminal. Nome solto de banco não basta. */
    public static boolean isWithdrawal(String text, int opFlags) {
        if (OpFlag.has(opFlags, OpFlag.SAQUE)) return true;
        String n = " " + normalize(text).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ") + " ";
        return n.contains(" saque ") || n.contains("saque em")
                || n.contains("saque no") || n.contains("saque na")
                || n.contains(" atm ") || n.contains("terminal 24h")
                || n.contains("banco24horas")
                || n.contains("banco 24 horas")
                || n.contains("caixa eletronico")
                || n.contains("retirada em dinheiro")
                || n.contains("retirada no caixa");
    }

    /** Transferência para conta da própria pessoa, com prova no texto:
        mesma titularidade, conta própria ou o nome do dono como
        contraparte com banco/conta de destino. */
    public static boolean isOwnTransfer(String text, int opFlags,
                                        String ownerName) {
        String n = " " + normalize(text) + " ";
        if (n.contains("mesma titularidade") || n.contains("conta propria")
                || n.contains("propria conta") || n.contains("pix para si")
                || n.contains("transferencia para si")
                || n.contains("transferencia entre contas")
                || n.contains("entre suas contas")) return true;
        String owner = normalize(ownerName);
        if (owner.contains(" ") && (n.contains("pix")
                || n.contains("transferencia") || n.contains("ted"))
                && n.contains(" " + owner + " ")) return true;
        String first = firstToken(owner);
        if (first.length() >= 3 && (n.contains("pix")
                || n.contains("transferencia") || n.contains("ted"))) {
            String key = Categorizer.extractKey(text);
            if (keyHasOwner(key, first)
                    && (n.contains("conta") || sameBankMention(text, text))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Movimentação forte com sinal explícito no texto/tipo: rendimento,
     * resgate, aplicação, saque e conta própria decidem antes de
     * aprendizado genérico de contraparte, porque "resgate do
     * cofrinho" não vira receita só porque o intermediário já foi
     * categorizado antes. Retorna true se tratou o lançamento.
     * Resgate com rendimento embutido no mesmo lançamento sai inteiro
     * das receitas: sem separar principal de rendimento, contar o
     * valor todo duplicaria o principal; rendimento em lançamento
     * separado conta uma vez.
     */
    public static boolean applyStrongMovement(Tx t, String text,
                                              String ownerName) {
        if (t.income && isSavingsRescue(text, t.opFlags)) {
            t.countsFlow = false;
            t.cardPayment = false;
            t.setCat("Movimentação interna");
            t.catSource = CatSource.AUTO;
            t.setSuggestedCat("");
            t.setTags("open-finance,movimentacao-interna,resgate-cofrinho");
            return true;
        }
        if (t.income && isSavingsYield(text, t.opFlags)) {
            // Rendimento de cofrinho/reserva/caixinha: fora das
            // entradas do mês, igual à definição do banco.
            t.countsFlow = false;
            t.cardPayment = false;
            t.setCat("Movimentação interna");
            t.catSource = CatSource.AUTO;
            t.setSuggestedCat("");
            t.setTags("open-finance,movimentacao-interna,"
                    + "rendimento-cofrinho");
            return true;
        }
        if (t.income && isYield(text, t.opFlags)) {
            t.countsFlow = true;
            t.cardPayment = false;
            t.setCat("Rendimentos");
            t.catSource = CatSource.AUTO;
            t.setSuggestedCat("");
            t.setTags("open-finance,rendimento");
            return true;
        }
        if (t.income && isAmbiguousYieldCredit(text, t.cents)) {
            // Crédito genérico de cofrinho: fora das entradas, igual
            // ao banco, sem sugestão para contar. Manual vence.
            t.countsFlow = false;
            t.cardPayment = false;
            t.setCat("Movimentação interna");
            t.catSource = CatSource.AUTO;
            t.setSuggestedCat("");
            t.setTags("open-finance,movimentacao-interna,"
                    + "cofrinho-fora-entradas");
            return true;
        }
        if (!t.income && isWithdrawal(text, t.opFlags)) {
            // Fora dos gastos por padrão; a configuração do usuário
            // pode incluir pela regra única countsInFlow.
            t.countsFlow = false;
            t.cardPayment = false;
            t.setCat("Saque");
            t.catSource = CatSource.AUTO;
            t.setSuggestedCat("");
            t.setTags("open-finance,saque");
            return true;
        }
        if (!t.income && isSavingsDeposit(text, t.opFlags)) {
            t.countsFlow = false;
            t.cardPayment = false;
            t.setCat("Movimentação interna");
            t.catSource = CatSource.AUTO;
            t.setSuggestedCat("");
            t.setTags("open-finance,movimentacao-interna,aplicacao-cofrinho");
            return true;
        }
        if (isOwnTransfer(text, t.opFlags, ownerName)) {
            t.setTags("open-finance");
            markInternal(t, TagKind.CONTA_PROPRIA);
            t.cardPayment = false;
            return true;
        }
        return false;
    }

    /**
     * Movimentação interna: o dinheiro só mudou de lugar. Não é renda nem
     * gasto, igual à análise do banco. Sinais fortes: operationType de
     * resgate/aplicação e descrições de caixinha/reserva/cofrinho,
     * aplicação/resgate e transferência de mesma titularidade.
     * TRANSFERENCIA_MESMA_INSTITUICAO sozinha NÃO basta: pode ser Pix para
     * outra pessoa no mesmo banco, e isso é gasto/entrada de verdade.
     */
    public static boolean isInternalMovement(String text, int opFlags,
                                             String ownerName) {
        // Rendimento de cofrinho/reserva/caixinha fica fora das
        // entradas, igual ao banco; rendimento do saldo é receita.
        if (isSavingsYield(text, opFlags)) return true;
        if (isYield(text, opFlags)
                && !isSavingsRescue(text, opFlags)) return false;
        if (OpFlag.has(opFlags, OpFlag.APLICACAO)) return true;
        String n = " " + normalize(text) + " ";
        String[] phrases = {
                "aplicacao", "resgate", "caixinha", "cofrinho",
                "dinheiro reservado", "dinheiro guardado", "reserva programada",
                "guardar na reserva", "retirada da reserva", "reserva rende",
                "mesma titularidade", "conta propria", "propria conta",
                "transferencia entre contas", "entre suas contas",
                "movimentacao interna", "transferencia interna",
                "pix para si", "transferencia para si",
                "investimento aplicado", "aplicado em cdb", "aplicacao cdb",
                "tesouro direto", "fundo de investimento",
                "dinheiro aplicado", "valor aplicado", "aplicacao automatica",
                "resgate automatico", "dinheiro investido", "valor investido",
                "investido em", "aplicado no", "resgatado do", "resgatado da",
                "guardado na conta", "dinheiro guardado na",
                "reserva do mercado pago", "cofrinho mercado pago",
                "cdb mercado pago", "conta remunerada"
        };
        boolean thirdParty = isThirdPartyTransfer(n)
                && !hasStrongSavingsSignal(n);
        for (String phrase : phrases) {
            // "Pix recebido de Cofrinho Restaurante" é receita de
            // terceiro: produto solto sem sinal forte não captura.
            if (thirdParty && (phrase.equals("caixinha")
                    || phrase.equals("cofrinho")
                    || phrase.equals("conta remunerada"))) continue;
            if (n.contains(phrase)) return true;
        }
        // Pix/transferência para o próprio nome completo (2+ partes do nome
        // na descrição) é dinheiro mudando de banco, não gasto.
        String owner = normalize(ownerName);
        if (owner.contains(" ") && (n.contains("pix") || n.contains("transferencia")
                || n.contains("ted")) && n.contains(" " + owner + " ")) return true;
        // Conta própria num sentido só, valor diferente e sem par exato:
        // transferência/Pix citando o primeiro nome do dono com sobrenome
        // E um banco/conta de destino. Sem o banco citado não chuta:
        // pode ser parente com o mesmo primeiro nome.
        String first = firstToken(owner);
        if (first.length() >= 3 && (n.contains("pix") || n.contains("transferencia")
                || n.contains("ted"))) {
            String key = Categorizer.extractKey(text);
            if (keyHasOwner(key, first)
                    && (n.contains("conta") || sameBankMention(text, text))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Movimentação interna sem depender de palavra-chave perfeita.
     * A 1.2.1 só pegava descrição com reserva/aplicação e par entre
     * contas diferentes em 2 dias; no aparelho real isso não bastou.
     * Agora, em janela de 7 dias:
     * - par saída+entrada de mesmo valor entre contas vinculadas;
     * - mesma chave de contraparte nos dois sentidos contendo o primeiro
     *   nome do dono mais outro sobrenome (o perfil se chama só
     *   "Fernando" e o Pix traz o nome completo): conta própria;
     * - mesma contraparte nos dois sentidos entre contas diferentes;
     * - os dois lados só citando o próprio banco/intermediário, sem
     *   contraparte (dinheiro indo e voltando da reserva da instituição).
     * Categoria aprendida/manual nunca é sobrescrita por par.
     */
    public static void markInternalPairs(List<Tx> txs) {
        markInternalPairs(txs, "");
    }

    public static void markInternalPairs(List<Tx> txs, String ownerName) {
        String firstName = firstToken(normalize(ownerName));
        // Contraparte com o primeiro nome do dono aparecendo nos dois
        // sentidos: todas as pernas dela são conta própria, mesmo com
        // valores diferentes (mandou 1.000, voltou 900).
        if (firstName.length() >= 3) {
            Set<String> outKeys = new HashSet<String>();
            Set<String> inKeys = new HashSet<String>();
            for (Tx t : txs) {
                if (!t.countsFlow || t.cardPayment || isDebtDecided(t)
                        || isYieldDecided(t)) continue;
                String key = keyOf(t);
                if (!keyHasOwner(key, firstName)) continue;
                (t.income ? inKeys : outKeys).add(t.profileId + "|" + key);
            }
            for (Tx t : txs) {
                if (!t.countsFlow || t.cardPayment || isDebtDecided(t)
                        || isYieldDecided(t)) continue;
                if (t.catSource == CatSource.LEARNED) continue;
                String key = keyOf(t);
                if (outKeys.contains(t.profileId + "|" + key)
                        && inKeys.contains(t.profileId + "|" + key)) {
                    markInternal(t, TagKind.CONTA_PROPRIA);
                }
            }
        }
        for (int i = 0; i < txs.size(); i++) {
            Tx a = txs.get(i);
            if (!a.countsFlow || a.cardPayment || isDebtDecided(a)
                    || isYieldDecided(a)) continue;
            if (a.catSource == CatSource.LEARNED) continue;
            for (int j = i + 1; j < txs.size(); j++) {
                Tx b = txs.get(j);
                if (!b.countsFlow || b.cardPayment || isDebtDecided(b)
                        || isYieldDecided(b)) continue;
                if (b.catSource == CatSource.LEARNED) continue;
                if (a.income == b.income || a.cents != b.cents) continue;
                if (!a.profileId.equals(b.profileId)) continue;
                if (Math.abs(a.ts - b.ts) > 7L * 24 * 3600 * 1000) continue;
                if (!looksLikeTransfer(a.desc) || !looksLikeTransfer(b.desc)) continue;
                String keyA = keyOf(a);
                String keyB = keyOf(b);
                boolean diffAccount = !a.accountExternalId.equals(b.accountExternalId);
                boolean sameKey = !keyA.isEmpty() && keyA.equals(keyB);
                boolean ownerKey = sameKey && keyHasOwner(keyA, firstName);
                boolean bankOnly = keyA.isEmpty() && keyB.isEmpty()
                        && (sameBankMention(a.desc, b.desc) || diffAccount);
                // Conta diferente sozinha NÃO basta: devolução entrando
                // numa conta casaria com Pix para outra pessoa saindo de
                // outra, mesmo valor e contraparte diferente (o Pix do
                // Vitor de R$ 172,60 sumiu assim na 1.3.2). Contraparte
                // manda: mesma chave entre contas, chave do dono ou os
                // dois lados só citando o próprio banco.
                if (ownerKey || bankOnly || (sameKey && diffAccount)) {
                    TagKind extra = bankOnly && !ownerKey
                            ? null : TagKind.CONTA_PROPRIA;
                    markInternal(a, extra);
                    markInternal(b, extra);
                    break;
                }
            }
        }
    }

    /**
     * Estorno com o gasto original no extrato: os dois saem do fluxo,
     * porque o dinheiro voltou. Sem par, o estorno já nasce fora das
     * entradas e o gasto continua contando, sem inventar compensação.
     */
    public static void markRefundPairs(List<Tx> txs) {
        // Um para um: cada devolução cancela exatamente um gasto, o de
        // mesma contraparte, mesmo valor e data mais próxima. Gasto já
        // casado não casa de novo, e valor sozinho nunca casa com
        // terceiro de outra contraparte.
        Set<Tx> used = new HashSet<Tx>();
        for (Tx refund : txs) {
            if (!refund.income || refund.tags == null
                    || !TagKind.has(refund.tagMask, TagKind.ESTORNO)) continue;
            String refundKey = keyOf(refund);
            Tx best = null;
            long bestGap = Long.MAX_VALUE;
            for (Tx expense : txs) {
                if (expense.income || !expense.countsFlow || expense.cardPayment) continue;
                if (used.contains(expense)) continue;
                if (!refund.profileId.equals(expense.profileId)) continue;
                if (expense.cents < refund.cents) continue;
                long gap = Math.abs(expense.ts - refund.ts);
                if (gap > 30L * 24 * 3600 * 1000) continue;
                String expenseKey = keyOf(expense);
                boolean sameKey = !refundKey.isEmpty()
                        && refundKey.equals(expenseKey);
                boolean sameDesc = normalizedDesc(refund.desc)
                        .equals(normalizedDesc(expense.desc));
                if ((sameKey || sameDesc) && gap < bestGap) {
                    best = expense;
                    bestGap = gap;
                }
            }
            if (best != null && best.cents == refund.cents) {
                used.add(best);
                if (best.catSource != CatSource.MANUAL
                        && best.catSource != CatSource.LEARNED) {
                    best.countsFlow = false;
                    if (!TagKind.has(best.tagMask, TagKind.ESTORNO_PAR)) {
                        best.setTags(best.tags + ",estorno-par");
                    }
                } else {
                    // gasto categorizado pela pessoa continua contando;
                    // a devolução entra para o líquido bater
                    refund.countsFlow = true;
                    refund.setCat(best.cat);
                }
            } else if (best != null) {
                // estorno parcial: gasto conta inteiro e a devolução
                // entra na mesma categoria; o mês fica líquido certo
                used.add(best);
                refund.countsFlow = true;
                refund.setCat(best.cat);
            }
        }
    }

    /**
     * Recalcula os pares de devolução do zero: limpa a marca automática
     * antiga e casa de novo um para um. Gasto marcado errado por versão
     * anterior volta a contar sem precisar sincronizar. Manual e
     * aprendido nunca são tocados.
     */
    public static void recomputeRefundPairs(List<Tx> txs) {
        for (Tx t : txs) {
            if (t.income || t.tags == null || !TagKind.has(t.tagMask, TagKind.ESTORNO_PAR)) continue;
            if (t.catSource == CatSource.MANUAL
                    || t.catSource == CatSource.LEARNED) continue;
            t.setTags(t.tags.replace(",estorno-par", "").replace("estorno-par,", "")
                    .replace("estorno-par", ""));
            if (!TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA)
                    && !TagKind.has(t.tagMask, TagKind.PAGAMENTO_FATURA)
                    && !TagKind.has(t.tagMask, TagKind.DUPLICADO_PENDENTE)) {
                t.countsFlow = true;
            }
        }
        markRefundPairs(txs);
    }

    /**
     * Desfaz movimentação interna automática marcada errada: contraparte
     * que é outra pessoa ou empresa, sem perna oposta da mesma chave e
     * sem sinal de reserva/aplicação/conta própria, volta ao fluxo.
     * É o conserto do Pix para terceiro cancelado por par de mesmo
     * valor em conta diferente. Manual e aprendido ficam intocados.
     */
    public static void repairWrongInternal(List<Tx> txs, String ownerName) {
        String firstName = firstToken(normalize(ownerName));
        for (Tx t : txs) {
            if (t.tags == null || !TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA)) continue;
            if (t.catSource == CatSource.MANUAL
                    || t.catSource == CatSource.LEARNED) continue;
            String key = keyOf(t);
            if (key.isEmpty() || keyHasOwner(key, firstName)) continue;
            if (isInternalMovement(t.desc, t.opFlags, ownerName)) continue;
            boolean oppositeLeg = false;
            for (Tx other : txs) {
                if (other == t || other.income == t.income) continue;
                if (key.equals(keyOf(other))) { oppositeLeg = true; break; }
            }
            if (oppositeLeg) continue;
            t.setTags(t.tags.replace(",movimentacao-interna", "")
                    .replace("movimentacao-interna,", "")
                    .replace("movimentacao-interna", ""));
            if (t.catKind == CategoryKind.MOVIMENTACAO_INTERNA) t.setCat("Outros");
            if (!TagKind.has(t.tagMask, TagKind.PAGAMENTO_FATURA)
                    && !TagKind.has(t.tagMask, TagKind.DUPLICADO_PENDENTE)
                    && !TagKind.has(t.tagMask, TagKind.ESTORNO)) {
                t.countsFlow = true;
            }
        }
    }


    /** Versão da migração de reparo do fluxo gravado no aparelho. */
    public static final int FLOW_REPAIR_VERSION = 6;

    public static int migrateStoredFlow(List<Tx> txs,
                                        Map<String, String> ownerNames,
                                        Set<String> learnedInternalKeys) {
        return migrateStoredFlow(txs, ownerNames, learnedInternalKeys,
                null, null);
    }

    /**
     * Migração de reparo: recalcula do zero TODAS as marcas automáticas
     * de movimentação interna, par de estorno e fatura/dívida dos
     * lançamentos importados já gravados, e só então reaplica as regras
     * atuais. Marca automática antiga não é prova de nada: sai tudo, e
     * só volta o que as regras de hoje provam (reserva/aplicação, conta
     * própria, par ida/volta da mesma contraparte, devolução um para
     * um, fatura vinculada com compras no app). Pagamento de fatura
     * que versão anterior excluiu sem compras contabilizadas volta
     * como saída em Dívidas e financiamentos: era o Pix de
     * R$ 207,90 para Nu Pagamentos, fatura atrasada renegociada de
     * cartão externo, fora dos gastos de dezembro. O que a pessoa
     * marcou na mão ou ensinou explicitamente (origem manual/aprendida
     * ou associação aprendida) nunca é tocado. Idempotente: rodar de
     * novo não muda nada. Retorna quantos lançamentos mudaram.
     */
    public static int migrateStoredFlow(List<Tx> txs,
                                        Map<String, String> ownerNames,
                                        Set<String> learnedInternalKeys,
                                        DebtContext debtContext,
                                        List<Categorizer.Association> learned) {
        if (txs == null) return 0;
        Map<Tx, String> before = new LinkedHashMap<Tx, String>();
        Map<Tx, boolean[]> was = new LinkedHashMap<Tx, boolean[]>();
        for (Tx t : txs) {
            before.put(t, flowSignature(t));
            String tags = t.tags == null ? "" : t.tags;
            // A marca antiga guarda o sinal que a descrição gravada
            // pode não trazer mais (descriptionRaw/operationType não
            // ficam no aparelho): pagamento-fatura era sinal de
            // fatura, financiamento era sinal de empréstimo/dívida.
            boolean wasInvoice = TagKind.has(t.tagMask, TagKind.PAGAMENTO_FATURA)
                    || t.catKind == CategoryKind.CARTAO_CREDITO;
            boolean wasLoan = TagKind.has(t.tagMask, TagKind.FINANCIAMENTO)
                    || TagKind.has(t.tagMask, TagKind.DIVIDA_EXTERNA)
                    || t.catKind == CategoryKind.FINANCIAMENTO
                    || t.catKind == CategoryKind.DIVIDAS;
            was.put(t, new boolean[]{wasInvoice, wasLoan});
        }

        // 1) Limpa marca automática antiga. Manual/aprendido fica.
        for (Tx t : txs) {
            if (t.tags == null) t.setTags("open-finance");
            if (isProtectedForMigration(t, learnedInternalKeys)) continue;
            boolean cardLeg = t.income && was.get(t)[0];
            t.setTags(stripTag(t.tags, "movimentacao-interna"));
            t.setTags(stripTag(t.tags, "estorno-par"));
            t.setTags(stripTag(t.tags, "divida-externa"));
            t.setTags(stripTag(t.tags, "confirmar-divida"));
            t.setTags(stripTag(t.tags, "instituicao-financeira"));
            t.setTags(stripTag(t.tags, "emprestimo-entrada"));
            t.setTags(stripTag(t.tags, "resgate-cofrinho"));
            t.setTags(stripTag(t.tags, "aplicacao-cofrinho"));
            t.setTags(stripTag(t.tags, "conta-propria"));
            t.setTags(stripTag(t.tags, "saque"));
            t.setTags(stripTag(t.tags, "rendimento"));
            t.setTags(stripTag(t.tags, "rendimento-cofrinho"));
            t.setTags(stripTag(t.tags, "cofrinho-fora-entradas"));
            t.setTags(stripTag(t.tags, "confirmar-rendimento"));
            if (!cardLeg) t.setTags(stripTag(t.tags, "pagamento-fatura"));
            if (!isRefund(t.desc, "")) t.setTags(stripTag(t.tags, "estorno"));
            if (t.catKind == CategoryKind.MOVIMENTACAO_INTERNA
                    || t.catKind == CategoryKind.ESTORNO
                    || t.catKind == CategoryKind.FINANCIAMENTO
                    || t.catKind == CategoryKind.SAQUE
                    || t.catKind == CategoryKind.RENDIMENTOS
                    || t.catKind == CategoryKind.DIVIDAS
                    || (!cardLeg && t.catKind == CategoryKind.CARTAO_CREDITO)) {
                t.setCat("Outros");
                t.catSource = CatSource.NONE;
                t.setSuggestedCat("");
            }
            t.cardPayment = cardLeg;
            t.countsFlow = !cardLeg
                    && !TagKind.has(t.tagMask, TagKind.DUPLICADO_PENDENTE)
                    && !TagKind.has(t.tagMask, TagKind.PENDENTE_FUTURO);
            if (t.catKey == null || t.catKey.isEmpty()) {
                t.catKey = Categorizer.extractKey(t.desc);
            }
        }

        // 2) Reaplica as regras atuais, por perfil.
        Map<String, List<Tx>> byProfile = new LinkedHashMap<String, List<Tx>>();
        for (Tx t : txs) {
            List<Tx> list = byProfile.get(t.profileId);
            if (list == null) {
                list = new ArrayList<Tx>();
                byProfile.put(t.profileId, list);
            }
            list.add(t);
        }
        for (Map.Entry<String, List<Tx>> e : byProfile.entrySet()) {
            String owner = ownerNames == null ? ""
                    : ownerNames.get(e.getKey());
            if (owner == null) owner = "";
            // Devolução primeiro: se o par ida/volta marcar o gasto
            // como interno antes, o casamento um para um não o vê.
            for (Tx t : e.getValue()) {
                if (!t.income || isProtectedForMigration(t, learnedInternalKeys)) continue;
                if (!isRefund(t.desc, "")) continue;
                t.setCat("Estorno");
                t.catSource = CatSource.AUTO;
                t.setSuggestedCat("");
                t.countsFlow = false;
                if (!TagKind.has(t.tagMask, TagKind.ESTORNO)) t.setTags(t.tags + ",estorno");
            }
            markRefundPairs(e.getValue());
            // Sinal forte explícito antes de dívida/aprendizado
            // genérico: resgate antigo gravado como receita sai das
            // receitas, rendimento do cofrinho que a 1.3.7 contou
            // como receita volta para fora das entradas (igual ao
            // banco), rendimento do saldo conta uma vez, saque sai
            // dos gastos. Manual protegido.
            for (Tx t : e.getValue()) {
                if (isProtectedForMigration(t, learnedInternalKeys)) continue;
                if (t.income && TagKind.has(t.tagMask, TagKind.ESTORNO)) continue;
                if (!t.countsFlow && !t.income
                        && TagKind.has(t.tagMask, TagKind.ESTORNO_PAR)) continue;
                applyStrongMovement(t, t.desc, owner);
            }
            // Fatura/dívida com sinais combinados, antes da
            // movimentação interna genérica: nome de banco sozinho
            // vira sugestão, sinal explícito decide, aprendizado manda.
            for (Tx t : e.getValue()) {
                if (isProtectedForMigration(t, learnedInternalKeys)) continue;
                if (!t.countsFlow && !t.income) continue;
                if (TagKind.has(t.tagMask, TagKind.RESGATE_COFRINHO)
                        || TagKind.has(t.tagMask, TagKind.APLICACAO_COFRINHO)
                        || TagKind.has(t.tagMask, TagKind.SAQUE)
                        || TagKind.has(t.tagMask, TagKind.RENDIMENTO)
                        || TagKind.has(t.tagMask, TagKind.RENDIMENTO_COFRINHO)
                        || TagKind.has(t.tagMask, TagKind.COFRINHO_FORA_ENTRADAS)
                        || TagKind.has(t.tagMask, TagKind.CONFIRMAR_RENDIMENTO)
                        || TagKind.has(t.tagMask, TagKind.CONTA_PROPRIA)) continue;
                if (t.income && TagKind.has(t.tagMask, TagKind.ESTORNO)) continue;
                Categorizer.Association assoc = learnedFor(
                        learned, t.profileId, t.desc, "", t.income);
                // Na migração, aprendizado só decide fatura/dívida e
                // conta própria; categoria comum continua com a
                // categorização adaptativa de sempre.
                if (assoc != null && assoc.catKind != CategoryKind.DIVIDAS
                        && assoc.catKind != CategoryKind.MOVIMENTACAO_INTERNA) {
                    assoc = null;
                }
                if (assoc != null && assoc.auto) {
                    applyLearnedCategory(t, assoc);
                    continue;
                }
                if (assoc != null) {
                    t.setCat("Outros");
                    t.catSource = CatSource.SUGGESTED;
                    t.setSuggestedCat(assoc.cat);
                    t.catKey = assoc.key;
                    t.countsFlow = true;
                    t.setTags("open-finance");
                    if (assoc.catKind == CategoryKind.DIVIDAS
                            || assoc.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
                        t.setTags(t.tags + ",confirmar-divida");
                    }
                    continue;
                }
                boolean[] w = was.get(t);
                applyDebtDecision(t, t.desc, "", owner, debtContext,
                        w[0], w[1]);
            }
            for (Tx t : e.getValue()) {
                if (isProtectedForMigration(t, learnedInternalKeys)) continue;
                if (!t.countsFlow || isDebtDecided(t)) continue;
                if (TagKind.has(t.tagMask, TagKind.RENDIMENTO)
                        || TagKind.has(t.tagMask, TagKind.SAQUE)) continue;
                if (isInternalMovement(t.desc, t.opFlags, owner)) {
                    markInternal(t, isOwnTransfer(t.desc, t.opFlags,
                            owner) ? TagKind.CONTA_PROPRIA : null);
                }
            }
            markInternalPairs(e.getValue(), owner);
        }

        int changed = 0;
        for (Tx t : txs) {
            if (!flowSignature(t).equals(before.get(t))) changed++;
        }
        return changed;
    }

    /**
     * Proteção na migração: manual nunca é tocado, e categoria
     * aprendida de Rendimentos também vence (escolha da pessoa).
     * Rendimento com sinal explícito vence aprendizado genérico de
     * contraparte e categoria aprendida de movimentação interna,
     * para a migração reaplicar a regra atual dos dois lados:
     * rendimento do saldo conta uma vez e rendimento do cofrinho
     * que a 1.3.7 contou como receita volta para fora das
     * entradas, igual ao banco.
     */
    static boolean isProtectedForMigration(Tx t,
                                           Set<String> learnedInternalKeys) {
        if (t.catSource == CatSource.MANUAL) return true;
        if (t.catSource == CatSource.LEARNED
                && t.catKind == CategoryKind.RENDIMENTOS) return true;
        if (t.income && isYield(t.desc, 0)
                && !isSavingsRescue(t.desc, 0)) return false;
        return isProtected(t, learnedInternalKeys);
    }

    static boolean isProtected(Tx t, Set<String> learnedInternalKeys) {
        if (t.catSource == CatSource.MANUAL
                || t.catSource == CatSource.LEARNED) return true;
        if (learnedInternalKeys == null) return false;
        String key = keyOf(t);
        return !key.isEmpty() && learnedInternalKeys.contains(
                t.profileId + "|" + (t.income ? "in" : "out") + "|" + key);
    }

    static String stripTag(String tags, String tag) {
        if (tags == null || tags.isEmpty()) return "open-finance";
        String out = tags.replace("," + tag, "").replace(tag + ",", "")
                .replace(tag, "");
        return out.isEmpty() ? "open-finance" : out;
    }

    static String flowSignature(Tx t) {
        return t.cat + "|" + t.catSource.code + "|" + t.tags + "|"
                + t.countsFlow + "|" + t.suggestedCat + "|"
                + t.suggestionDismissed + "|" + t.cardPayment;
    }

    /** Dívida externa já decidida por sinal explícito ou aprendizado:
        par ida/volta não pode transformar pagamento de fatura em
        transferência própria só porque voltou o mesmo valor. */
    static boolean isDebtDecided(Tx t) {
        return t.tags != null && TagKind.has(t.tagMask, TagKind.DIVIDA_EXTERNA);
    }

    /** Rendimento já decidido por sinal explícito, inclusive o do
        cofrinho fora das entradas: par ida/volta não pode
        transformar rendimento em transferência própria. */
    static boolean isYieldDecided(Tx t) {
        return t.tags != null && (TagKind.has(t.tagMask, TagKind.RENDIMENTO)
                || TagKind.has(t.tagMask, TagKind.RENDIMENTO_COFRINHO)
                || TagKind.has(t.tagMask, TagKind.COFRINHO_FORA_ENTRADAS)
                || TagKind.has(t.tagMask, TagKind.CONFIRMAR_RENDIMENTO));
    }

    static void markInternal(Tx t) { markInternal(t, null); }

    static void markInternal(Tx t, TagKind extraTag) {
        t.countsFlow = false;
        t.setCat("Movimentação interna");
        t.catSource = CatSource.AUTO;
        t.setSuggestedCat("");
        t.setTags(stripTag(stripTag(t.tags, "divida-externa"),
                "confirmar-divida"));
        if (!TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA)) {
            t.setTags(t.tags + ",movimentacao-interna");
        }
        if (extraTag != null && !TagKind.has(t.tagMask, extraTag)) {
            t.setTags(t.tags + "," + extraTag.key);
        }
    }

    static String keyOf(Tx t) {
        return t.catKey == null || t.catKey.isEmpty()
                ? Categorizer.extractKey(t.desc) : t.catKey;
    }

    static String firstToken(String normalized) {
        if (normalized == null || normalized.isEmpty()) return "";
        int sp = normalized.indexOf(' ');
        return sp > 0 ? normalized.substring(0, sp) : normalized;
    }

    /** Chave com o primeiro nome do dono e pelo menos mais um sobrenome. */
    static boolean keyHasOwner(String key, String firstName) {
        if (key == null || firstName == null || firstName.length() < 3) return false;
        String[] tokens = key.split(" ");
        if (tokens.length < 2) return false;
        for (String tok : tokens) if (tok.equals(firstName)) return true;
        return false;
    }

    static boolean sameBankMention(String descA, String descB) {
        String[] banks = {"mercado pago", "pagseguro", "picpay", "nubank",
                "banco inter", "bradesco", "itau", "santander", "caixa",
                "banco do brasil", "c6 bank", "neon", "original", "safra"};
        String a = normalize(descA);
        String b = normalize(descB);
        for (String bank : banks) {
            if (a.contains(bank) && b.contains(bank)) return true;
        }
        return false;
    }

    static boolean looksLikeTransfer(String desc) {
        String n = normalize(desc);
        return n.contains("transferencia") || n.contains("pix")
                || n.contains("ted") || n.contains("deposito");
    }

    /** Descrição normalizada para comparar PENDING x POSTED do mesmo fato. */
    public static String normalizedDesc(String desc) {
        return normalize(desc).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    /** Mesmo fato em duas versões: mesma conta, sinal, valor, descrição e data próxima. */
    public static boolean sameMovement(String accountA, boolean incomeA, long centsA,
                                       String descA, long tsA, String accountB,
                                       boolean incomeB, long centsB, String descB,
                                       long tsB) {
        return accountA != null && accountA.equals(accountB)
                && incomeA == incomeB && centsA == centsB
                && Math.abs(tsA - tsB) <= 3L * 24 * 3600 * 1000
                && normalizedDesc(descA).equals(normalizedDesc(descB))
                && normalizedDesc(descA).length() >= 4;
    }

    /**
     * Aplica o resultado do categorizador: confiança alta categoriza,
     * média guarda a sugestão e mantém Outros, baixa fica Outros.
     */
    static void applyClassification(Tx t, Categorizer.Result r) {
        t.catKey = r.key;
        if (r.confidence == CatConfidence.HIGH) {
            t.setCat(r.cat);
            t.catSource = r.source;
            t.setSuggestedCat("");
            if (r.catKind == CategoryKind.MOVIMENTACAO_INTERNA) {
                // Contraparte marcada pela pessoa como conta própria:
                // sai do fluxo do mês em toda sincronização.
                t.countsFlow = false;
                if (!TagKind.has(t.tagMask, TagKind.MOVIMENTACAO_INTERNA)) {
                    t.setTags(t.tags + ",movimentacao-interna");
                }
            }
        } else if (r.confidence == CatConfidence.MEDIUM) {
            t.setCat("Outros");
            t.catSource = CatSource.SUGGESTED;
            t.setSuggestedCat(r.cat);
        } else {
            t.setCat("Outros");
            t.catSource = CatSource.NONE;
            t.setSuggestedCat("");
        }
    }

    /**
     * Compatibilidade: categoria automática de alta confiança a partir da
     * categoria da Pluggy e da descrição. Confiança média vira sugestão no
     * import, então aqui ela não conta como categoria aplicada.
     */
    public static String mapCategory(String pluggyCat, String desc, boolean income) {
        return mapCategory(pluggyCat, desc, income, "");
    }

    public static String mapCategory(String pluggyCat, String desc, boolean income,
                                     String operationType) {
        Categorizer.Result r = Categorizer.classify(desc, "", pluggyCat,
                opFlags(operationType), income, "", null);
        return r.confidence == CatConfidence.HIGH ? r.cat : "Outros";
    }

    /** Categoria final de um lançamento re-sincronizado. */
    public static class MergedCategory {
        public String cat = "Outros";
        public CategoryKind catKind = CategoryKind.OUTROS;
        public void setCat(String c) { cat = c; catKind = CategoryKind.fromKey(c); }
        public CatSource source = CatSource.NONE;
        public String suggestedCat = "";
        public CategoryKind suggestedCatKind = CategoryKind.CUSTOM;
        public void setSuggestedCat(String c) { suggestedCat = c == null ? "" : c; suggestedCatKind = CategoryKind.fromKey(suggestedCat); }
        public boolean suggestionDismissed = false;
        public String tags = "open-finance";
        public int tagMask = TagKind.OPEN_FINANCE.bit;
        public void setTags(String t) { tags = t == null ? "" : t; tagMask = TagKind.maskOf(tags); }
    }

    /**
     * Re-sync reclassifica lançamento antigo (categoria, tags e sugestão
     * novas entram), mas correção manual nunca volta para a categoria do
     * import. Sugestão dispensada para a mesma categoria é respeitada.
     */
    public static MergedCategory mergeCategory(String existingCat,
                                               CatSource existingSource,
                                               String existingSuggested,
                                               boolean existingDismissed,
                                               Tx incoming) {
        MergedCategory out = new MergedCategory();
        out.setTags(incoming.tags == null ? "open-finance" : incoming.tags);
        boolean keepExisting = existingSource == CatSource.MANUAL
                || (existingSource == CatSource.LEARNED
                        && (CategoryKind.fromKey(existingCat) == CategoryKind.DIVIDAS
                                || CategoryKind.fromKey(existingCat) == CategoryKind.MOVIMENTACAO_INTERNA));
        if (keepExisting) {
            out.setCat(existingCat);
            out.source = existingSource;
            // As tags acompanham a categoria da pessoa: manual contando
            // não pode ficar fora do fluxo por tag automática antiga.
            out.setTags(stripTag(out.tags, "confirmar-divida"));
            if (CategoryKind.fromKey(existingCat) == CategoryKind.MOVIMENTACAO_INTERNA) {
                out.setTags(stripTag(out.tags, "divida-externa"));
                if (!TagKind.has(out.tagMask, TagKind.MOVIMENTACAO_INTERNA)) {
                    out.setTags(out.tags + ",movimentacao-interna");
                }
                if (!TagKind.has(out.tagMask, TagKind.CONTA_PROPRIA)) {
                    out.setTags(out.tags + ",conta-propria");
                }
            } else if (CategoryKind.fromKey(existingCat) == CategoryKind.DIVIDAS) {
                out.setTags(stripTag(out.tags, "movimentacao-interna"));
                out.setTags(stripTag(out.tags, "pagamento-fatura"));
                if (!TagKind.has(out.tagMask, TagKind.DIVIDA_EXTERNA)) {
                    out.setTags(out.tags + ",divida-externa");
                }
            } else {
                out.setTags(stripTag(out.tags, "movimentacao-interna"));
                out.setTags(stripTag(out.tags, "pagamento-fatura"));
                out.setTags(stripTag(out.tags, "divida-externa"));
                out.setTags(stripTag(out.tags, "estorno"));
                out.setTags(stripTag(out.tags, "resgate-cofrinho"));
                out.setTags(stripTag(out.tags, "aplicacao-cofrinho"));
                out.setTags(stripTag(out.tags, "conta-propria"));
                if (CategoryKind.fromKey(existingCat) != CategoryKind.SAQUE) {
                    out.setTags(stripTag(out.tags, "saque"));
                }
            }
            return out;
        }
        out.setCat(incoming.cat);
        out.source = incoming.catSource;
        out.setSuggestedCat(incoming.suggestedCat);
        out.suggestionDismissed = existingDismissed
                && incoming.suggestedCat != null
                && incoming.suggestedCat.equals(existingSuggested);
        return out;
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
        return plan(incoming, existingRefIds, tombstones, "");
    }

    public static Plan plan(List<Tx> incoming, Set<String> existingRefIds,
                            Set<String> tombstones, String ownerName) {
        Plan plan = new Plan();
        markInternalPairs(incoming, ownerName);
        markRefundPairs(incoming);
        // PENDING e POSTED do mesmo fato com ids diferentes: fica o POSTED.
        // O PENDING que já estava no aparelho entra em toUpdate marcado como
        // duplicado (sai do fluxo, continua no extrato); o que nunca entrou
        // simplesmente não é criado.
        Set<Tx> droppedPending = new HashSet<Tx>();
        for (Tx pending : incoming) {
            if (pending.status != PluggyStatus.PENDING) continue;
            for (Tx posted : incoming) {
                if (posted == pending || posted.status != PluggyStatus.POSTED) continue;
                if (sameMovement(pending.accountExternalId, pending.income,
                        pending.cents, pending.desc, pending.ts,
                        posted.accountExternalId, posted.income, posted.cents,
                        posted.desc, posted.ts)) {
                    droppedPending.add(pending);
                    break;
                }
            }
        }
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
            boolean exists = existingRefIds != null
                    && existingRefIds.contains(t.externalId);
            if (droppedPending.contains(t)) {
                plan.duplicatesInPayload++;
                if (exists) {
                    t.countsFlow = false;
                    if (!TagKind.has(t.tagMask, TagKind.DUPLICADO_PENDENTE)) {
                        t.setTags(t.tags + ",duplicado-pendente");
                    }
                    plan.toUpdate.add(t);
                }
                continue;
            }
            if (exists) {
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
        if (Double.isNaN(amount) || Double.isInfinite(amount)) return 0;
        double cents = amount * 100.0;
        if (cents > 10000000000000.0) return 10000000000000L;
        if (cents < -10000000000000.0) return -10000000000000L;
        return Math.round(cents);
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
            // data inexistente não rola para o mês seguinte
            int[] monthDays = {31, (year % 4 == 0 && (year % 100 != 0
                    || year % 400 == 0)) ? 29 : 28, 31, 30, 31, 30, 31,
                    31, 30, 31, 30, 31};
            if (month < 1 || month > 12 || day < 1
                    || day > monthDays[month - 1]) return 0;
            if (s.length() == 10) {
                Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("America/Sao_Paulo"));
                cal.clear();
                cal.set(year, month - 1, day, 12, 0, 0);
                return cal.getTimeInMillis();
            }
            int hour = Integer.parseInt(s.substring(11, 13));
            int minute = Integer.parseInt(s.substring(14, 16));
            if (hour > 23 || minute > 59) return 0;
            boolean hasSeconds = s.length() >= 19 && s.charAt(16) == ':';
            int second = hasSeconds ? Integer.parseInt(s.substring(17, 19)) : 0;
            if (second > 60) return 0;
            int millis = 0;
            int idx = hasSeconds ? 19 : 16;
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
        return readValue(s, pos, 0);
    }

    private static Object readValue(String s, int[] pos, int depth) {
        if (depth > 64) throw new IllegalArgumentException("profundidade");
        skipWs(s, pos);
        if (pos[0] >= s.length()) throw new IllegalArgumentException("fim");
        char c = s.charAt(pos[0]);
        if (c == '{') return readObject(s, pos, depth);
        if (c == '[') return readArray(s, pos, depth);
        if (c == '"') return readString(s, pos);
        if (s.startsWith("true", pos[0])) { pos[0] += 4; return Boolean.TRUE; }
        if (s.startsWith("false", pos[0])) { pos[0] += 5; return Boolean.FALSE; }
        if (s.startsWith("null", pos[0])) { pos[0] += 4; return null; }
        return readNumber(s, pos);
    }

    private static Map<String, Object> readObject(String s, int[] pos, int depth) {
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
            map.put(key, readValue(s, pos, depth + 1));
            skipWs(s, pos);
            if (pos[0] >= s.length()) throw new IllegalArgumentException("fim");
            char c = s.charAt(pos[0]++);
            if (c == '}') return map;
            if (c != ',') throw new IllegalArgumentException("esperava ,");
        }
    }

    private static List<Object> readArray(String s, int[] pos, int depth) {
        List<Object> list = new ArrayList<Object>();
        pos[0]++; // [
        skipWs(s, pos);
        if (pos[0] < s.length() && s.charAt(pos[0]) == ']') { pos[0]++; return list; }
        while (true) {
            list.add(readValue(s, pos, depth + 1));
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
