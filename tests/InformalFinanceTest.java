package br.com.fernandothedev.exemplo;

/**
 * Regressão 1.8.0: linguagem informal brasileira do Bibo.
 * Frases naturais e inéditas, não só os exemplos do pedido.
 * Valor ignorado em silêncio é bug: ou vira ação, ou vira pergunta
 * de esclarecimento com todos os valores citados.
 */
public class InformalFinanceTest {
    static int passed = 0, failed = 0;

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FALHOU: " + name); }
    }

    static InformalFinance.Result p(String s) {
        return InformalFinance.parse(s);
    }

    static boolean action(InformalFinance.Result r, int i, String type,
            long cents, String category) {
        if (r.actions.size() <= i) return false;
        InformalFinance.Action a = r.actions.get(i);
        return a.type.equals(type) && a.cents == cents
                && (category == null || a.category.equals(category));
    }

    public static void main(String[] args) {
        // frases do Fernando, fiéis
        InformalFinance.Result r = p("recebi 500 paguei 200 quanto sobrou");
        check("fernando1 unidades", r.actions.size() == 2 && r.questions.size() == 1);
        check("fernando1 entrada", action(r, 0, "entrada", 50000, null));
        check("fernando1 gasto", action(r, 1, "gasto", 20000, null));
        check("fernando1 pergunta", r.questions.get(0).text.contains("sobrou"));

        r = p("gastei 25 no mercado e mais 30 na farmácia");
        check("fernando2 mercado", action(r, 0, "gasto", 2500, "Mercado"));
        check("fernando2 farmacia", action(r, 1, "gasto", 3000, "Saúde"));

        // múltiplas ações sem conector
        r = p("agr recebi 700 do trampo gastei 90 no mercado qto sobrou");
        check("sem conector acoes", r.actions.size() == 2 && r.questions.size() == 1);
        check("sem conector entrada", action(r, 0, "entrada", 70000, "Salário/Freela"));
        check("sem conector gasto", action(r, 1, "gasto", 9000, "Mercado"));

        r = p("recebi pix 420 paguei boleto 180 guardei 100");
        check("tres acoes", r.actions.size() == 3);
        check("tres acoes entrada", action(r, 0, "entrada", 42000, null));
        check("tres acoes boleto", action(r, 1, "gasto", 18000, "Contas"));
        check("tres acoes caixinha", action(r, 2, "caixinha_guardar", 10000, null));

        r = p("ganhei 150 vendi o tenis gastei 60 no mercado");
        check("verbo duplo nao duplica", r.actions.size() == 2
                && action(r, 0, "entrada", 15000, null)
                && action(r, 1, "gasto", 6000, "Mercado"));

        // verbo implícito
        r = p("50 no mercado");
        check("implicito depois", r.actions.size() == 1
                && action(r, 0, "gasto", 5000, "Mercado")
                && r.actions.get(0).implicitVerb);
        r = p("mercado 50 farmácia 30");
        check("implicito pares", r.actions.size() == 2
                && action(r, 0, "gasto", 5000, "Mercado")
                && action(r, 1, "gasto", 3000, "Saúde"));
        r = p("mercado 25 padaria 18 farmácia 42");
        check("implicito tres pares", r.actions.size() == 3
                && action(r, 1, "gasto", 1800, "Mercado")
                && action(r, 2, "gasto", 4200, "Saúde"));
        r = p("recebi 900 aluguel 650 mercado 120 qnt sobrou");
        check("par novo vira gasto", r.actions.size() == 4 - 1
                && action(r, 1, "gasto", 65000, "Moradia")
                && action(r, 2, "gasto", 12000, "Mercado")
                && r.questions.size() == 1);
        r = p("hj foi 40 de uber 22 no lanche");
        check("foi gasto", r.actions.size() == 2
                && action(r, 0, "gasto", 4000, "Transporte")
                && action(r, 1, "gasto", 2200, "Alimentação/Delivery"));
        r = p("tá pago o aluguel 800 e a luz 110");
        check("ta pago", r.actions.size() == 2
                && action(r, 0, "gasto", 80000, "Moradia")
                && action(r, 1, "gasto", 11000, "Contas"));
        r = p("paguei a luz 96 a internet 119");
        check("paguei dois pares", r.actions.size() == 2
                && action(r, 0, "gasto", 9600, "Contas")
                && action(r, 1, "gasto", 11900, "Contas"));
        r = p("cinquenta no mercado");
        check("numero por extenso", action(r, 0, "gasto", 5000, "Mercado"));

        // abreviações: expansão sem destruir valor/nome/categoria
        check("expand qnt", InformalFinance.expandAbbreviations("qnt sobrou")
                .contains("quanto"));
        check("expand qto hj", InformalFinance.expandAbbreviations("qto gastei hj")
                .equals("quanto gastei hoje"));
        check("expand tbm pq vc", InformalFinance.expandAbbreviations("vc sabe pq tbm")
                .equals("voce sabe porque tambem"));
        check("expand dps agr", InformalFinance.expandAbbreviations("dps agr")
                .equals("depois agora"));
        check("expand msm pra pro", InformalFinance.expandAbbreviations("msm pra ele pro joao")
                .equals("mesmo para ele para joao"));
        check("expand ta to", InformalFinance.expandAbbreviations("tá pago tô com 300")
                .contains("esta pago estou com 300"));
        check("expand preserva valor", InformalFinance
                .expandAbbreviations("gastei 1.234,56 hj").contains("1.234,56"));
        check("expand preserva nome", InformalFinance
                .expandAbbreviations("recebi 500 da maria hj").contains("maria"));

        r = p("qnt gastei hj");
        check("pergunta abreviada", !r.handled && r.questions.size() == 1
                && r.questions.get(0).text.equals("quanto gastei hoje"));
        r = p("vc sabe qnt entrou hj tbm");
        check("pergunta vc tbm", r.questions.size() == 1
                && r.questions.get(0).text.contains("quanto entrou hoje"));
        r = p("pq gastei tanto hj");
        check("pergunta pq", r.questions.size() == 1
                && r.questions.get(0).text.startsWith("porque"));
        r = p("qto sobrou dps q paguei 80 de luz");
        check("pergunta antes da acao", r.actions.size() == 1
                && action(r, 0, "gasto", 8000, "Contas")
                && r.questions.size() == 1);

        // cortesia não rouba a ação nem a pergunta
        r = p("por favor gastei 35 na padaria obrigado");
        check("cortesia acao", action(r, 0, "gasto", 3500, "Mercado") && r.thanks);
        r = p("valeu bibo recebi 250 do freela");
        check("valeu bibo", action(r, 0, "entrada", 25000, "Salário/Freela") && r.thanks);
        r = p("obrigado bibo qnt sobrou esse mes");
        check("cortesia pergunta", r.actions.isEmpty() && r.questions.size() == 1
                && r.questions.get(0).text.contains("quanto sobrou"));
        r = p("pfv bibo gastei 22 no uber obg");
        check("pfv obg", action(r, 0, "gasto", 2200, "Transporte"));

        // lista de categorias é intenção única, não multi-ação
        r = p("quanto gastei com mercado, padaria e farmácia esse mês?");
        check("lista categorias unica", !r.handled && r.actions.isEmpty()
                && r.questions.size() == 1);
        r = p("me fala qto gastei com mercado padaria e farmácia hj");
        check("lista sem virgula unica", r.actions.isEmpty() && r.questions.size() == 1);

        // milhar/decimal preservados
        r = p("gastei 1.234,56 no mercado e 78,90 na farmácia");
        check("milhar decimal", r.actions.size() == 2
                && action(r, 0, "gasto", 123456, "Mercado")
                && action(r, 1, "gasto", 7890, "Saúde"));
        r = p("recebi 2.000 gastei 350,75 no mercado");
        check("milhar redondo", action(r, 0, "entrada", 200000, null)
                && action(r, 1, "gasto", 35075, "Mercado"));

        // saldo citado não é lançamento
        r = p("tô com 300 paguei 45 na farmácia sobrou qto");
        check("saldo citado", r.statedBalanceCents == 30000
                && r.actions.size() == 1
                && action(r, 0, "gasto", 4500, "Saúde")
                && r.questions.size() == 1);

        // pessoas preservadas na descrição
        r = p("recebi 500 da maria paguei 200 pro joao");
        check("pessoas", r.actions.size() == 2
                && r.actions.get(0).description.equals("Maria")
                && r.actions.get(1).description.equals("Joao"));

        // ambiguidade nunca silenciosa
        r = p("gastei 25 e 30 no mercado");
        check("ambig dois valores", r.hasAmbiguity()
                && "valores_mesma_categoria".equals(r.ambiguityKind)
                && r.ambiguityValues.size() == 2 && r.actions.isEmpty());
        r = p("mercado 25 30");
        check("ambig categoria antes", r.hasAmbiguity()
                && "valores_mesma_categoria".equals(r.ambiguityKind));
        r = InformalFinance.parse("mercado 25 30", "soma");
        check("resolve soma", r.actions.size() == 1
                && action(r, 0, "gasto", 5500, "Mercado"));
        r = InformalFinance.parse("mercado 25 30", "separado");
        check("resolve separado", r.actions.size() == 2
                && action(r, 0, "gasto", 2500, "Mercado")
                && action(r, 1, "gasto", 3000, "Mercado"));
        r = p("50");
        check("ambig valor solto", r.hasAmbiguity() && r.actions.isEmpty()
                && r.ambiguityValues.get(0) == 5000);
        r = p("pix 50 da maria");
        check("ambig direcao pix", r.hasAmbiguity()
                && "direcao".equals(r.ambiguityKind) && r.actions.isEmpty());
        r = p("pix 50 da maria recebi");
        check("resolve direcao", action(r, 0, "entrada", 5000, null));

        // nenhum valor some: ações + ambiguidade cobrem os valores
        String[] battery = {
            "recebi 500 paguei 200 quanto sobrou",
            "gastei 25 no mercado e mais 30 na farmácia",
            "mercado 50 farmácia 30",
            "agr recebi 700 do trampo gastei 90 no mercado qto sobrou",
            "mercado 25 padaria 18 farmácia 42",
            "recebi 900 aluguel 650 mercado 120 qnt sobrou",
            "recebi pix 420 paguei boleto 180 guardei 100",
            "gastei 1.234,56 no mercado e 78,90 na farmácia",
            "hj foi 40 de uber 22 no lanche",
            "paguei a luz 96 a internet 119",
            "50 mercado 30 farmacia qto deu",
            "gastei 25 e 30 no mercado",
            "pix 50 da maria",
        };
        for (String s : battery) {
            InformalFinance.Result br = p(s);
            long covered = br.actions.size() + (br.hasAmbiguity() ? 1 : 0);
            check("valor nao some: " + s,
                    br.allValues.size() == br.actions.size()
                            || br.hasAmbiguity());
            check("tratado: " + s, br.handled && covered > 0);
        }

        // calculadora/hipotético/futuro não viram lançamento
        r = p("quanto é 15% de 800");
        check("calculadora fora", !r.handled && r.actions.isEmpty());
        r = p("posso gastar 200 reais");
        check("hipotetico fora", !r.handled && r.actions.isEmpty());
        r = p("vou pagar 800 de aluguel amanha");
        check("futuro fora", r.actions.isEmpty());
        r = p("não gastei 50 no mercado");
        check("negacao fora", r.actions.isEmpty());

        System.out.println("InformalFinanceTest: " + passed + " ok, " + failed + " falhas");
        if (failed > 0) System.exit(1);
    }
}
