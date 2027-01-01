package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.List;

/**
 * Projeção financeira pura e centralizada (1.8.2).
 *
 * Estatísticas, assistente e ações pendentes somam pela MESMA regra:
 * um lançamento confirmado e uma ação pendente só diferem pela flag
 * {@code pending}, nunca pelo critério de filtro. Período é sempre
 * [início, fimExclusivo); categoria, perfil, conta e natureza filtram
 * os dois lados igual. Saldo acumulado, resultado do período e
 * disponibilidade são conceitos separados e nomeados.
 */
public final class FinanceProjection {

    private FinanceProjection() { }

    /** Natureza financeira do movimento, sem string na lógica. */
    public enum Nature {
        FLOW_IN, FLOW_OUT, BOX_SAVE, BOX_WITHDRAW, INTERNAL
    }

    public static final class Entry {
        public boolean income;
        public long cents;
        public long ts;
        public String category;
        public String profileId;
        public String accountId;
        /** Entra no fluxo entrada/saída (regra única countable). */
        public boolean countableFlow = true;
        public Nature nature = Nature.FLOW_OUT;
        public boolean pending = false;

        public Entry(boolean income, long cents, long ts, String category,
                String profileId, String accountId, boolean countableFlow,
                Nature nature, boolean pending) {
            this.income = income;
            this.cents = cents;
            this.ts = ts;
            this.category = category;
            this.profileId = profileId;
            this.accountId = accountId;
            this.countableFlow = countableFlow;
            this.nature = nature;
            this.pending = pending;
        }

        /** Efeito no saldo acumulado, com sinal. */
        public long balanceDelta() {
            switch (nature) {
                case BOX_SAVE: return -cents;
                case BOX_WITHDRAW: return cents;
                default: return income ? cents : -cents;
            }
        }

        boolean isFlow() {
            return countableFlow
                    && (nature == Nature.FLOW_IN || nature == Nature.FLOW_OUT);
        }
    }

    public static final class Criteria {
        public long from = Long.MIN_VALUE;
        public long toExclusive = Long.MAX_VALUE;
        public String category = null;
        public String profileId = null;
        public String accountId = null;
        /** null = as duas direções; TRUE só entradas; FALSE só saídas. */
        public Boolean income = null;
        public boolean includePending = true;

        public Criteria period(long[] range) {
            if (range != null && range.length == 2) {
                from = range[0];
                toExclusive = range[1];
            }
            return this;
        }
    }

    /** Critério primitivo, sem alocar Entry: caminho quente das telas. */
    public static boolean matches(boolean income, long ts, String category,
            String profileId, String accountId, boolean countableFlow,
            Nature nature, boolean pending, Criteria c) {
        if (pending && !c.includePending) return false;
        // data imprecisa/inválida não entra em projeção nenhuma,
        // nem no saldo: quem chama pergunta a data antes
        if (ts == FinanceTime.INVALID) return false;
        if (ts < c.from || ts >= c.toExclusive) return false;
        if (c.income != null && income != c.income.booleanValue()) return false;
        if (c.category != null && !c.category.equals(category)) return false;
        if (c.profileId != null && !c.profileId.equals(profileId)) return false;
        if (c.accountId != null && !c.accountId.equals(accountId)) return false;
        return countableFlow
                && (nature == Nature.FLOW_IN || nature == Nature.FLOW_OUT);
    }

    public static boolean matches(Entry e, Criteria c) {
        return matches(e.income, e.ts, e.category, e.profileId, e.accountId,
                e.countableFlow, e.nature, e.pending, c);
    }

    /** Soma de fluxo (só natureza FLOW contável) pelos critérios. */
    public static long sumFlow(List<Entry> entries, Criteria c) {
        long s = 0;
        for (Entry e : entries) if (matches(e, c)) s += e.cents;
        return s;
    }

    public static long sumIn(List<Entry> entries, Criteria base) {
        Criteria c = copy(base);
        c.income = Boolean.TRUE;
        return sumFlow(entries, c);
    }

    public static long sumOut(List<Entry> entries, Criteria base) {
        Criteria c = copy(base);
        c.income = Boolean.FALSE;
        return sumFlow(entries, c);
    }

    /** Resultado do período: entradas menos saídas de fluxo. */
    public static long periodResult(List<Entry> entries, Criteria base) {
        return sumIn(entries, base) - sumOut(entries, base);
    }

    /**
     * Delta de saldo acumulado dos pendentes que casam com o filtro de
     * perfil/conta (período e categoria não limitam saldo): guardar na
     * caixinha reduz o disponível, retirar aumenta, fluxo entra/sai.
     */
    public static long pendingBalanceDelta(List<Entry> entries,
            String profileId, String accountId) {
        long s = 0;
        for (Entry e : entries) {
            if (!e.pending || e.ts == FinanceTime.INVALID) continue;
            if (profileId != null && !profileId.equals(e.profileId)) continue;
            if (accountId != null && !accountId.equals(e.accountId)) continue;
            s += e.balanceDelta();
        }
        return s;
    }

    static Criteria copy(Criteria c) {
        Criteria n = new Criteria();
        n.from = c.from;
        n.toExclusive = c.toExclusive;
        n.category = c.category;
        n.profileId = c.profileId;
        n.accountId = c.accountId;
        n.income = c.income;
        n.includePending = c.includePending;
        return n;
    }

    /**
     * Plano da fila de confirmações: ações na ordem da frase, cada uma
     * com seu timestamp resolvido pelo relógio injetado. Ação com data
     * inválida/imprecisa não entra no plano (quem chama pergunta antes).
     */
    public static final class PlannedAction {
        public InformalFinance.Action action;
        public long ts;
        public int order;
    }

    public static List<PlannedAction> planQueue(
            List<InformalFinance.Action> actions, long nowMs) {
        List<PlannedAction> out = new ArrayList<PlannedAction>();
        int order = 0;
        for (InformalFinance.Action a : actions) {
            long ts = FinanceTime.actionTimestamp(a, nowMs);
            if (ts == FinanceTime.INVALID) continue;
            PlannedAction p = new PlannedAction();
            p.action = a;
            p.ts = ts;
            p.order = order++;
            out.add(p);
        }
        return out;
    }

    /** Ação pendente como Entry, para somar junto dos confirmados. */
    public static Entry pendingEntry(InformalFinance.Action a, long nowMs,
            String profileId, String accountId) {
        Nature nature;
        if (a.type == ActionType.BOX_SAVE) nature = Nature.BOX_SAVE;
        else if (a.type == ActionType.BOX_WITHDRAW) nature = Nature.BOX_WITHDRAW;
        else nature = a.income ? Nature.FLOW_IN : Nature.FLOW_OUT;
        return new Entry(a.income, Math.max(0, a.cents),
                FinanceTime.actionTimestamp(a, nowMs), a.category,
                profileId, accountId, true, nature, true);
    }
}
