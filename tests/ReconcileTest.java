package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.List;

/**
 * Conciliação Meu Caixa x Open Finance com dados sintéticos:
 * banco é a fonte do dinheiro, Caixa é a fonte comercial.
 * Nunca deduplica só por valor e data.
 */
public class ReconcileTest {
    static int passed = 0, failed = 0;
    static final long DAY = 86400000L;
    static final long DEC12 = 1765497600000L; // 2026-12-12 00:00 UTC aprox

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FALHOU: " + name); }
    }

    static Reconcile.CaixaEntry caixa(String ref, CaixaLineKind payment,
            long cents, long fees) {
        Reconcile.CaixaEntry e = new Reconcile.CaixaEntry();
        e.refId = ref;
        e.payment = payment;
        e.cents = cents;
        e.feesCents = fees;
        e.periodStart = DEC12;
        e.periodEnd = DEC12 + 20 * 3600000L;
        e.storeName = "Loja Centro";
        e.profileId = "p1";
        return e;
    }

    static Reconcile.BankEntry bank(String ref, long cents, String desc,
            String account) {
        Reconcile.BankEntry e = new Reconcile.BankEntry();
        e.refId = ref;
        e.cents = cents;
        e.ts = DEC12 + 10 * 3600000L;
        e.desc = desc;
        e.accountId = account;
        e.profileId = "p1";
        e.income = true;
        return e;
    }

    static Reconcile.Config mapped() {
        Reconcile.Config cfg = new Reconcile.Config();
        cfg.mappedAccountId = "pluggy:p1:acc1";
        return cfg;
    }

    public static void main(String[] args) {
        // 1) dia Pix: linha do Caixa = soma de 3 créditos mapeados
        List<Reconcile.CaixaEntry> caixa = new ArrayList<Reconcile.CaixaEntry>();
        caixa.add(caixa("s1:pix", CaixaLineKind.PIX, 30000, 0));
        List<Reconcile.BankEntry> bank = new ArrayList<Reconcile.BankEntry>();
        bank.add(bank("pluggy:p1:a", 10000, "Pix recebido de Maria", "pluggy:p1:acc1"));
        bank.add(bank("pluggy:p1:b", 12000, "Pix recebido de Joao", "pluggy:p1:acc1"));
        bank.add(bank("pluggy:p1:c", 8000, "Pix recebido de Ana", "pluggy:p1:acc1"));
        List<Reconcile.Link> links = Reconcile.plan(caixa, bank, mapped());
        check("pix soma exata auto", links.size() == 1
                && links.get(0).state == Reconcile.State.AUTO
                && links.get(0).bankRefIds.size() == 3
                && links.get(0).allocatedCents == 30000);

        // 2) valor+data iguais sem mapeamento: candidato, não suprime
        links = Reconcile.plan(caixa, bank, new Reconcile.Config());
        check("sem mapeamento candidato", links.size() == 1
                && links.get(0).state == Reconcile.State.CANDIDATE);

        // 3) descrição genérica sem sinal Pix: candidato
        List<Reconcile.BankEntry> generic = new ArrayList<Reconcile.BankEntry>();
        generic.add(bank("pluggy:p1:a", 30000, "Credito recebido", "pluggy:p1:acc1"));
        links = Reconcile.plan(caixa, generic, mapped());
        check("sem sinal candidato", links.size() == 1
                && links.get(0).state == Reconcile.State.CANDIDATE);

        // 4) dois subconjuntos fecham a soma: ambíguo
        List<Reconcile.BankEntry> ambiguous = new ArrayList<Reconcile.BankEntry>();
        ambiguous.add(bank("pluggy:p1:a", 30000, "Pix recebido", "pluggy:p1:acc1"));
        ambiguous.add(bank("pluggy:p1:b", 15000, "Pix recebido", "pluggy:p1:acc1"));
        ambiguous.add(bank("pluggy:p1:c", 15000, "Pix recebido", "pluggy:p1:acc1"));
        links = Reconcile.plan(caixa, ambiguous, mapped());
        check("subconjuntos ambiguo candidato", links.size() == 1
                && links.get(0).state == Reconcile.State.CANDIDATE);

        // 5) rejeitado nunca re-sugere o mesmo par
        Reconcile.Config cfg = mapped();
        cfg.rejectedPairs.add(Reconcile.pairKey("s1:pix",
                java.util.Arrays.asList("pluggy:p1:a")));
        links = Reconcile.plan(caixa, ambiguous, cfg);
        check("rejeitado nao volta", links.size() == 1
                && links.get(0).bankRefIds.size() == 2);

        // 6) confirmado vincula mesmo sem mapeamento
        cfg = new Reconcile.Config();
        cfg.confirmedPairs.add(Reconcile.pairKey("s1:pix",
                java.util.Arrays.asList("pluggy:p1:a", "pluggy:p1:b",
                        "pluggy:p1:c")));
        links = Reconcile.plan(caixa, bank, cfg);
        check("confirmado auto", links.size() == 1
                && links.get(0).state == Reconcile.State.AUTO);

        // 7) cartão: liquidação = vendas - taxas
        List<Reconcile.CaixaEntry> card = new ArrayList<Reconcile.CaixaEntry>();
        card.add(caixa("s2:cartao", CaixaLineKind.CARTAO, 100000, 3500));
        List<Reconcile.BankEntry> settlement = new ArrayList<Reconcile.BankEntry>();
        Reconcile.BankEntry settle = bank("pluggy:p1:d", 96500,
                "Liquidacao cartao Cielo", "pluggy:p1:acc1");
        settle.ts = DEC12 + 2 * DAY;
        settlement.add(settle);
        links = Reconcile.plan(card, settlement, mapped());
        check("cartao liquido de taxas auto", links.size() == 1
                && links.get(0).state == Reconcile.State.AUTO
                && links.get(0).allocatedCents == 96500);

        // 8) dinheiro/fiado/custo/resultado nunca vinculam
        for (CaixaLineKind kind : new CaixaLineKind[]{
                CaixaLineKind.DINHEIRO, CaixaLineKind.FIADO,
                CaixaLineKind.COGS, CaixaLineKind.TAX,
                CaixaLineKind.RESULTADO}) {
            List<Reconcile.CaixaEntry> ineligible =
                    new ArrayList<Reconcile.CaixaEntry>();
            ineligible.add(caixa("s3:" + kind.key, kind, 30000, 0));
            check("inelegivel " + kind.key,
                    Reconcile.plan(ineligible, bank, mapped()).isEmpty());
        }

        // 9) parcial vira candidato sem suprimir
        List<Reconcile.BankEntry> partial = new ArrayList<Reconcile.BankEntry>();
        partial.add(bank("pluggy:p1:a", 10000, "Pix recebido", "pluggy:p1:acc1"));
        links = Reconcile.plan(caixa, partial, mapped());
        check("parcial candidato", links.size() == 1
                && links.get(0).state == Reconcile.State.CANDIDATE
                && links.get(0).allocatedCents == 10000);

        // 10) perfil diferente e crédito interno não casam
        List<Reconcile.BankEntry> other = new ArrayList<Reconcile.BankEntry>();
        Reconcile.BankEntry o = bank("pluggy:p2:a", 30000,
                "Pix recebido", "pluggy:p1:acc1");
        o.profileId = "p2";
        other.add(o);
        check("outro perfil nao casa",
                Reconcile.plan(caixa, other, mapped()).isEmpty());
        List<Reconcile.BankEntry> internal = new ArrayList<Reconcile.BankEntry>();
        Reconcile.BankEntry in = bank("pluggy:p1:a", 30000,
                "Pix recebido", "pluggy:p1:acc1");
        in.tagMask = TagKind.MOVIMENTACAO_INTERNA.bit;
        internal.add(in);
        check("interno nao casa",
                Reconcile.plan(caixa, internal, mapped()).isEmpty());

        // 11) idempotência: vinculado não gera link de novo e
        // crédito usado não entra em dois links
        caixa.get(0).linked = true;
        check("idempotente vinculado",
                Reconcile.plan(caixa, bank, mapped()).isEmpty());
        caixa.get(0).linked = false;
        List<Reconcile.CaixaEntry> two = new ArrayList<Reconcile.CaixaEntry>();
        two.add(caixa("s1:pix", CaixaLineKind.PIX, 30000, 0));
        two.add(caixa("s4:pix", CaixaLineKind.PIX, 30000, 0));
        links = Reconcile.plan(two, bank, mapped());
        check("credito nao reutiliza", links.size() == 1);

        // 12) sombra fora do fluxo pela regra única
        check("sombra fora do fluxo", !PluggyImport.countsInFlow(true,
                CategoryKind.CUSTOM, TxKind.CAIXA,
                TagKind.CONCILIADO_BANCO.bit, DEC12, DEC12 + DAY, null));
        check("candidato continua contando", PluggyImport.countsInFlow(true,
                CategoryKind.CUSTOM, TxKind.CAIXA,
                TagKind.CONFIRMAR_CONCILIACAO.bit, DEC12, DEC12 + DAY, null));

        System.out.println("ReconcileTest: " + passed + " ok, "
                + failed + " falhas");
        if (failed > 0) System.exit(1);
    }
}
