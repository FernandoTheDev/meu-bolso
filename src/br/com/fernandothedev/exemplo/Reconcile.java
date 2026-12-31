package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Conciliação Meu Caixa x Open Finance (1.8.3), lógica pura.
 *
 * Decisão de produto: o banco é a fonte da movimentação bancária
 * efetiva, o Meu Caixa é a fonte dos dados comerciais e o Meu
 * Bolso é o conciliador. Os dois lançamentos permanecem no
 * extrato; quando vinculados, a linha do Caixa vira sombra
 * comercial (fora de fluxo e saldo) e o crédito do banco carrega
 * os metadados da loja. Nada é fundido nem apagado.
 *
 * Nunca deduplica só por valor e data: vínculo automático exige
 * soma exata das alocações, conta mapeada (a conta de destino do
 * Caixa sendo uma conta do banco), sinal de forma de pagamento
 * na descrição bancária e unicidade da combinação. Sem isso, o
 * par vira candidato e pede confirmação, com os dois lados
 * continuando a contar até a pessoa decidir. Par rejeitado nunca
 * é re-sugerido; par confirmado vincula mesmo sem os sinais.
 *
 * Só receita Pix/cartão detalhada do Caixa é conciliável:
 * dinheiro não é movimento bancário, fiado é recebimento futuro,
 * custo/despesa/imposto estimado não são o pagamento e o modo
 * resumido mistura tudo no resultado. Cartão concilia pela
 * liquidação: soma do banco = vendas no cartão - taxas.
 */
public final class Reconcile {

    private Reconcile() { }

    public enum State { AUTO, CANDIDATE }

    /** Linha detalhada do Meu Caixa, snapshot mínimo. */
    public static class CaixaEntry {
        public String refId = "";
        public CaixaLineKind payment = CaixaLineKind.UNKNOWN;
        public long cents;
        public long feesCents;      // taxas do mesmo fechamento
        public long periodStart;    // 0 = desconhecido (legado)
        public long periodEnd;
        public String storeName = "";
        public String profileId = "";
        public boolean linked;
    }

    /** Crédito do banco (Open Finance), snapshot mínimo. */
    public static class BankEntry {
        public String refId = "";
        public long cents;
        public long ts;
        public String desc = "";
        public String accountId = "";
        public String profileId = "";
        public int tagMask;
        public boolean income = true;
        public boolean linked;
    }

    public static class Config {
        /** Conta do banco mapeada para a loja ("" = sem mapeamento). */
        public String mappedAccountId = "";
        public final Set<String> rejectedPairs = new HashSet<String>();
        public final Set<String> confirmedPairs = new HashSet<String>();
    }

    public static class Link {
        public String id = "";
        public String caixaRefId = "";
        public final List<String> bankRefIds = new ArrayList<String>();
        public long allocatedCents;
        public State state = State.CANDIDATE;
        public int score;
        public String reason = "";
        public String pairKey() {
            return Reconcile.pairKey(caixaRefId, bankRefIds);
        }
    }

    public static String pairKey(String caixaRefId, List<String> bankRefIds) {
        List<String> sorted = new ArrayList<String>(bankRefIds);
        Collections.sort(sorted);
        StringBuilder sb = new StringBuilder(caixaRefId);
        for (String ref : sorted) sb.append('|').append(ref);
        return sb.toString();
    }

    static String linkId(String pairKey) {
        long h = 1125899906842597L;
        for (int i = 0; i < pairKey.length(); i++) {
            h = h * 31 + pairKey.charAt(i);
        }
        return "recon:" + Long.toHexString(h);
    }

    private static final long DAY = 86400000L;
    private static final String[] CARD_SIGNALS = {
        "cartao", "credito", "debito", "maquininha", "adquirente",
        "cielo", "redecard", "getnet", "pagseguro", "stone", "sumup",
        "infinitepay", "mercado pago", "venda", "liquidacao"
    };

    static boolean bankEligible(BankEntry b) {
        if (!b.income || b.cents <= 0 || b.linked) return false;
        int bad = TagKind.MOVIMENTACAO_INTERNA.bit
                | TagKind.ESTORNO.bit | TagKind.ESTORNO_PAR.bit
                | TagKind.PAGAMENTO_FATURA.bit
                | TagKind.DUPLICADO_PENDENTE.bit
                | TagKind.AJUSTE_SALDO.bit
                | TagKind.CONCILIADO_BANCO.bit;
        return (b.tagMask & bad) == 0;
    }

    static boolean paymentSignal(CaixaEntry c, BankEntry b) {
        String d = b.desc == null ? ""
                : b.desc.toLowerCase(new Locale("pt", "BR"));
        if (c.payment == CaixaLineKind.PIX) {
            return d.contains("pix");
        }
        if (c.payment == CaixaLineKind.CARTAO) {
            for (String signal : CARD_SIGNALS) {
                if (d.contains(signal)) return true;
            }
        }
        return false;
    }

    static boolean storeSignal(CaixaEntry c, BankEntry b) {
        if (c.storeName == null || c.storeName.trim().length() < 3) {
            return false;
        }
        String d = b.desc == null ? ""
                : b.desc.toLowerCase(new Locale("pt", "BR"));
        return d.contains(c.storeName.trim()
                .toLowerCase(new Locale("pt", "BR")));
    }

    /**
     * Plano de vínculos, idempotente: rodar de novo com os
     * vinculados marcados não gera link duplicado. Um crédito do
     * banco entra em no máximo um link por rodada.
     */
    public static List<Link> plan(List<CaixaEntry> caixa,
            List<BankEntry> bank, Config cfg) {
        List<Link> out = new ArrayList<Link>();
        Set<String> usedBank = new HashSet<String>();
        for (CaixaEntry c : caixa) {
            if (c.linked || c.cents <= 0) continue;
            if (c.payment != CaixaLineKind.PIX
                    && c.payment != CaixaLineKind.CARTAO) continue;
            long target = c.payment == CaixaLineKind.CARTAO
                    ? c.cents - Math.max(0, c.feesCents) : c.cents;
            if (target <= 0) continue;
            long from = c.periodStart > 0 ? c.periodStart - DAY
                    : c.periodEnd - DAY;
            long to = c.periodEnd + (c.payment == CaixaLineKind.CARTAO
                    ? 30 * DAY : DAY);
            List<BankEntry> window = new ArrayList<BankEntry>();
            for (BankEntry b : bank) {
                if (!bankEligible(b) || usedBank.contains(b.refId)) continue;
                if (c.profileId != null && !c.profileId.isEmpty()
                        && !c.profileId.equals(b.profileId)) continue;
                if (b.ts < from || b.ts > to) continue;
                window.add(b);
            }
            if (window.isEmpty()) continue;
            // subconjuntos que fecham a soma exata (cartão tolera
            // 1 centavo de arredondamento da liquidação)
            List<List<BankEntry>> solutions =
                    new ArrayList<List<BankEntry>>();
            long tolerance = c.payment == CaixaLineKind.CARTAO ? 1 : 0;
            findSubsets(window, 0, target, tolerance, 0,
                    new ArrayList<BankEntry>(), solutions, cfg, c.refId);
            Link link = null;
            if (!solutions.isEmpty()) {
                List<BankEntry> chosen = solutions.get(0);
                boolean unique = solutions.size() == 1;
                boolean mapped = cfg.mappedAccountId != null
                        && !cfg.mappedAccountId.isEmpty();
                boolean allMapped = mapped;
                boolean signal = true;
                boolean store = false;
                long sum = 0;
                for (BankEntry b : chosen) {
                    sum += b.cents;
                    if (mapped && !cfg.mappedAccountId.equals(b.accountId)) {
                        allMapped = false;
                    }
                    if (!paymentSignal(c, b)) signal = false;
                    if (storeSignal(c, b)) store = true;
                }
                int score = 0;
                if (allMapped) score += 40;
                if (signal) score += 30;
                if (store) score += 20;
                if (unique) score += 10;
                link = new Link();
                link.caixaRefId = c.refId;
                for (BankEntry b : chosen) link.bankRefIds.add(b.refId);
                link.allocatedCents = sum;
                link.score = score;
                boolean confirmed = cfg.confirmedPairs.contains(
                        pairKey(c.refId, link.bankRefIds));
                if (confirmed || (unique && allMapped && signal
                        && score >= 70)) {
                    link.state = State.AUTO;
                    link.reason = confirmed
                            ? "confirmado por você"
                            : "soma exata, conta mapeada e forma de "
                                    + "pagamento no banco";
                } else {
                    link.state = State.CANDIDATE;
                    link.reason = !unique
                            ? "mais de uma combinação fecha a soma"
                            : !allMapped
                                    ? "conta do banco não mapeada para a loja"
                                    : "descrição do banco sem sinal da forma "
                                            + "de pagamento";
                }
            } else {
                // parcial: créditos compatíveis somam menos que a
                // linha; vira pendência informativa, sem suprimir
                long sum = 0;
                List<BankEntry> partial = new ArrayList<BankEntry>();
                for (BankEntry b : window) {
                    boolean mappedOk = cfg.mappedAccountId == null
                            || cfg.mappedAccountId.isEmpty()
                            || cfg.mappedAccountId.equals(b.accountId);
                    if (mappedOk && paymentSignal(c, b)
                            && sum + b.cents < target) {
                        partial.add(b);
                        sum += b.cents;
                    }
                }
                if (!partial.isEmpty() && sum > 0) {
                    link = new Link();
                    link.caixaRefId = c.refId;
                    for (BankEntry b : partial) link.bankRefIds.add(b.refId);
                    link.allocatedCents = sum;
                    link.state = State.CANDIDATE;
                    link.score = 30;
                    link.reason = "cobertura parcial: banco soma menos "
                            + "que o fechamento";
                    if (cfg.rejectedPairs.contains(
                            pairKey(c.refId, link.bankRefIds))) {
                        link = null;
                    }
                }
            }
            if (link != null) {
                link.id = linkId(link.pairKey());
                out.add(link);
                usedBank.addAll(link.bankRefIds);
            }
        }
        return out;
    }

    /**
     * Busca subconjuntos com soma exata, poda por soma parcial e
     * teto de candidatos: no máximo 2 soluções (a segunda já prova
     * ambiguidade) e pares rejeitados não contam como solução.
     */
    private static void findSubsets(List<BankEntry> window, int idx,
            long target, long tolerance, long sum,
            List<BankEntry> current, List<List<BankEntry>> solutions,
            Config cfg, String caixaRefId) {
        if (solutions.size() >= 2) return;
        if (Math.abs(sum - target) <= tolerance && !current.isEmpty()) {
            List<String> refs = new ArrayList<String>();
            for (BankEntry b : current) refs.add(b.refId);
            if (!cfg.rejectedPairs.contains(pairKey(caixaRefId, refs))) {
                solutions.add(new ArrayList<BankEntry>(current));
            }
            return;
        }
        if (idx >= window.size() || idx >= 24) return;
        if (sum - target > tolerance) return;
        BankEntry b = window.get(idx);
        if (sum + b.cents - target <= tolerance) {
            current.add(b);
            findSubsets(window, idx + 1, target, tolerance,
                    sum + b.cents, current, solutions, cfg, caixaRefId);
            current.remove(current.size() - 1);
        }
        findSubsets(window, idx + 1, target, tolerance, sum,
                current, solutions, cfg, caixaRefId);
    }
}
