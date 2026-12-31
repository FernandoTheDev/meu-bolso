package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * Respostas naturais e bonitas do Bibo (1.7.0) + regressão do print
 * do Fernando na 1.6.0: "quanto entrou, quanto saiu, quanto sobrou e
 * qual minha média por dia?" respondia Pix entrando/saindo nas duas
 * primeiras partes. Fluxo genérico é o mês inteiro; Pix só com a
 * palavra Pix. Dezembro de referência: entraram R$ 2.981,75, saíram
 * R$ 2.346,15, sobraram R$ 635,60, saldo R$ 1,23.
 */
public class BiboRichTextTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FALHOU " + name + " :: " + detail); }
    }

    static BiboRichText.Segment find(List<BiboRichText.Segment> segs,
                                     String text) {
        for (BiboRichText.Segment s : segs)
            if (s.text.equals(text)) return s;
        return null;
    }

    static long ts(int day) {
        Calendar c = Calendar.getInstance(
                TimeZone.getTimeZone("America/Sao_Paulo"));
        c.set(2026, Calendar.DECEMBER, day, 12, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static void main(String[] args) {
        // ---- renderizador: negrito, itálico, monospace ----
        List<BiboRichText.Segment> segs = BiboRichText.parse(
                "Sobraram **R$ 635,60** e *tá tudo bem*, código `bolso`.");
        BiboRichText.Segment bold = find(segs, "R$ 635,60");
        check("negrito com valor", bold != null && bold.bold && bold.money,
                segs.size() + " segmentos");
        BiboRichText.Segment italic = find(segs, "tá tudo bem");
        check("italico", italic != null && italic.italic, "sem segmento");
        BiboRichText.Segment mono = find(segs, "bolso");
        check("monospace", mono != null && mono.mono, "sem segmento");
        check("plain sem marcador",
                BiboRichText.plainText("Sobraram **R$ 635,60** e *bem*.")
                        .equals("Sobraram R$ 635,60 e bem."),
                BiboRichText.plainText("Sobraram **R$ 635,60** e *bem*."));

        // valor em reais destaca sozinho, sem markdown na resposta
        List<BiboRichText.Segment> money = BiboRichText.parse(
                "Entraram R$ 2.981,75 neste mês.");
        BiboRichText.Segment mv = find(money, "R$ 2.981,75");
        check("valor destaca automatico",
                mv != null && mv.money && mv.bold, "sem destaque");

        // lista, separador e respiro entre paragrafos
        List<BiboRichText.Segment> list = BiboRichText.parse(
                "Olhei pra ti:\n\n- **Outros** — R$ 1.691,64 (72%)\n"
                + "- **Mercado** — R$ 257,65\n\n---\n\nQuer detalhe?");
        boolean bullet = false, sep = false, breath = false;
        for (BiboRichText.Segment s : list) {
            if (s.bullet && s.text.startsWith("•")) bullet = true;
            if (s.separator) sep = true;
            if (s.text.equals("\n\n")) breath = true;
        }
        check("lista com marcador", bullet, "sem marcador");
        check("separador", sep, "sem separador");
        check("respiro entre paragrafos", breath, "sem respiro");
        check("ranking legivel",
                BiboRichText.plainText("- **Outros** — R$ 1.691,64")
                        .contains("Outros — R$ 1.691,64"),
                BiboRichText.plainText("- **Outros** — R$ 1.691,64"));

        // markdown quebrado nunca aparece cru
        check("negrito quebrado some",
                BiboRichText.plainText("Sobraram **R$ 635,60")
                        .equals("Sobraram R$ 635,60"),
                BiboRichText.plainText("Sobraram **R$ 635,60"));
        check("mono quebrado some",
                BiboRichText.plainText("codigo `bolso")
                        .equals("codigo bolso"),
                BiboRichText.plainText("codigo `bolso"));
        check("italico quebrado some",
                BiboRichText.plainText("tudo *bem")
                        .equals("tudo bem"),
                BiboRichText.plainText("tudo *bem"));
        // escape mostra literal; multiplicacao nao vira italico
        check("escape literal",
                BiboRichText.plainText("uso \\*asterisco\\* aqui")
                        .equals("uso *asterisco* aqui"),
                BiboRichText.plainText("uso \\*asterisco\\* aqui"));
        check("multiplicacao intacta",
                BiboRichText.plainText("2 * 3 = 6").equals("2 * 3 = 6"),
                BiboRichText.plainText("2 * 3 = 6"));

        // ---- regressao do print: fluxo generico x Pix ----
        check("quanto entrou e fluxo",
                "in".equals(BiboPowers.genericFlow("quanto entrou")),
                String.valueOf(BiboPowers.genericFlow("quanto entrou")));
        check("quanto saiu e fluxo",
                "out".equals(BiboPowers.genericFlow("quanto saiu")),
                String.valueOf(BiboPowers.genericFlow("quanto saiu")));
        check("quanto sobrou e fluxo",
                "left".equals(BiboPowers.genericFlow("quanto sobrou")),
                String.valueOf(BiboPowers.genericFlow("quanto sobrou")));
        check("pix explicito nao e fluxo generico",
                BiboPowers.genericFlow("quanto entrou no Pix") == null
                        && BiboPowers.genericFlow("quanto saiu no Pix") == null,
                "pix virou fluxo");
        check("recorte nao e fluxo generico",
                BiboPowers.genericFlow("quanto entrou de freela esse mês") == null
                        && BiboPowers.genericFlow("quanto gastei com mercado") == null
                        && BiboPowers.genericFlow("quanto sobrou do orçamento") == null
                        && BiboPowers.genericFlow("quanto entrou hoje") == null,
                "recorte virou fluxo");

        // fixture de dezembro exata, com Pix dentro dos lancamentos
        BiboPowers.Context ctx = new BiboPowers.Context();
        ctx.now = ts(31);
        ctx.accountsBalance = 123;
        ctx.entries.add(new BiboPowers.Entry(true, 298175, ts(5),
                "Pix recebido de terceiros", "Renda", "Fernando",
                "income", true));
        ctx.entries.add(new BiboPowers.Entry(false, 169164, ts(6),
                "Pix enviado outros", "Outros", "Fernando",
                "expense", true));
        ctx.entries.add(new BiboPowers.Entry(false, 25765, ts(7),
                "Mercado", "Mercado", "Fernando", "expense", true));
        ctx.entries.add(new BiboPowers.Entry(false, 20790, ts(8),
                "Fatura externa", "Dívidas e financiamentos", "Fernando",
                "expense", true));
        ctx.entries.add(new BiboPowers.Entry(false, 18896, ts(9),
                "Resto do mes", "Contas", "Fernando", "expense", true));

        String phrase = "quanto entrou, quanto saiu, quanto sobrou "
                + "e qual minha média por dia?";
        List<String> parts = MultiIntent.segment(phrase).parts;
        check("frase do print segmenta em 4", parts.size() == 4,
                parts.toString());
        List<String> answers = new ArrayList<String>();
        String[] keys = {"fluxo_entrada", "fluxo_saida", "fluxo_sobra",
                "media_diaria"};
        for (int i = 0; i < parts.size() && i < keys.length; i++) {
            String flow = BiboPowers.genericFlow(parts.get(i));
            String key = flow == null ? keys[i]
                    : flow.equals("in") ? "fluxo_entrada"
                    : flow.equals("out") ? "fluxo_saida" : "fluxo_sobra";
            answers.add(BiboPowers.answer(key, ctx, parts.get(i)));
        }
        String composed = MultiIntent.compose(answers, false);
        System.out.println("---- resposta da frase do print ----");
        System.out.println(composed);
        System.out.println("-----------------------------------");
        check("print: entrou o fluxo do mes",
                composed.contains("R$ 2.981,75")
                        && !composed.contains("3.458,90"),
                composed);
        check("print: saiu o fluxo do mes",
                composed.contains("R$ 2.346,15")
                        && !composed.contains("3.929,01"),
                composed);
        check("print: sobra e saldo exatos",
                composed.contains("R$ 635,60")
                        && composed.contains("R$ 1,23"), composed);
        check("print: media diaria",
                composed.contains("R$ 75,68"), composed);
        check("print: sem Pix na resposta generica",
                !composed.contains("Pix"), composed);
        check("print: sem lista numerada seca",
                !composed.contains("1. ") && !composed.contains("Peguei tudo"),
                composed);
        check("print: conversa com respiro e lista bonita",
                composed.contains("\n\n- ")
                        && BiboRichText.parse(composed).size() > 8,
                composed);

        // Pix explicito continua respondendo o recorte do Pix
        String pixIn = BiboPowers.answer("pix_entrada", ctx,
                "quanto entrou no Pix");
        check("pix explicito responde pix",
                pixIn != null && pixIn.contains("entrando no Pix"),
                String.valueOf(pixIn));

        System.out.println("BiboRichTextTest: " + pass + "/"
                + (pass + fail) + " ok");
        if (fail > 0) System.exit(1);
    }
}
