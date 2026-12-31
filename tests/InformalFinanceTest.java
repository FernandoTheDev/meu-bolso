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
        return a.type == ActionType.fromKey(type) && a.cents == cents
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
                && r.ambiguityKind == AmbiguityKind.VALORES_MESMA_CATEGORIA
                && r.ambiguityValues.size() == 2 && r.actions.isEmpty());
        r = p("mercado 25 30");
        check("ambig categoria antes", r.hasAmbiguity()
                && r.ambiguityKind == AmbiguityKind.VALORES_MESMA_CATEGORIA);
        r = InformalFinance.parse("mercado 25 30", ResolveMode.SUM);
        check("resolve soma", r.actions.size() == 1
                && action(r, 0, "gasto", 5500, "Mercado"));
        r = InformalFinance.parse("mercado 25 30", ResolveMode.SEPARATE);
        check("resolve separado", r.actions.size() == 2
                && action(r, 0, "gasto", 2500, "Mercado")
                && action(r, 1, "gasto", 3000, "Mercado"));
        r = p("50");
        check("ambig valor solto", r.hasAmbiguity() && r.actions.isEmpty()
                && r.ambiguityValues.get(0) == 5000);
        r = p("pix 50 da maria");
        check("ambig direcao pix", r.hasAmbiguity()
                && r.ambiguityKind == AmbiguityKind.DIRECAO && r.actions.isEmpty());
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

        // ---- 1) tempo individual por ação ----
        r = p("Ontem paguei 20 no mercado e hoje gastei 40 na farmácia");
        check("tempo ontem/hoje acoes", r.actions.size() == 2);
        check("tempo ontem mercado", r.actions.get(0).hasDayOffset
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(0).period == PeriodKind.ONTEM
                && !r.actions.get(0).timeInherited);
        check("tempo hoje farmacia", r.actions.get(1).hasDayOffset
                && r.actions.get(1).dayOffset == 0
                && r.actions.get(1).period == PeriodKind.HOJE);
        r = p("paguei 20 no mercado ontem e gastei 40 na farmácia hoje");
        check("tempo no fim da clausula", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);
        r = p("anteontem gastei 30 no mercado, ontem 20 na farmácia e hoje 10 de uber");
        check("tempo anteontem/ontem/hoje", r.actions.size() == 3
                && r.actions.get(0).dayOffset == -2
                && r.actions.get(1).dayOffset == -1
                && r.actions.get(2).dayOffset == 0);
        r = p("ontem paguei 20 no mercado e gastei 40 na farmácia");
        check("tempo herdado vizinha", r.actions.size() == 2
                && r.actions.get(1).dayOffset == -1
                && r.actions.get(1).timeInherited
                && !r.actions.get(0).timeInherited);
        r = p("amanha pago 800 de aluguel e hoje gastei 50 no mercado");
        check("tempo amanha", r.actions.size() == 2
                && r.actions.get(0).dayOffset == 1
                && r.actions.get(1).dayOffset == 0);
        r = p("depois de amanha pago 800 de aluguel");
        check("tempo depois de amanha", r.actions.size() == 1
                && r.actions.get(0).dayOffset == 2);
        r = p("ha 3 dias gastei 50 no mercado e hoje 20 de uber");
        check("tempo ha N dias", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -3
                && r.actions.get(1).dayOffset == 0);
        r = p("segunda-feira gastei 30 no mercado e sexta passada 20 na farmácia");
        check("tempo dia da semana", r.actions.size() == 2
                && r.actions.get(0).weekday == 2
                && r.actions.get(0).weekdayDirection == -1
                && r.actions.get(0).dayOffset <= -1
                && r.actions.get(0).dayOffset >= -7
                && r.actions.get(1).weekday == 6
                && r.actions.get(1).dayOffset <= -1
                && r.actions.get(1).dayOffset >= -7);
        r = p("sexta que vem pago 800 de aluguel");
        check("tempo dia da semana futuro", r.actions.size() == 1
                && r.actions.get(0).weekday == 6
                && r.actions.get(0).weekdayDirection == 1
                && r.actions.get(0).dayOffset >= 1
                && r.actions.get(0).dayOffset <= 7);
        r = p("comprei a segunda via do boleto 30");
        check("segunda via nao e dia", r.actions.size() == 1
                && r.actions.get(0).weekday == 0
                && !r.actions.get(0).hasDayOffset);
        r = p("dia 5 paguei 800 de aluguel e dia 10 paguei 110 de luz");
        check("tempo dia explicito", r.actions.size() == 2
                && r.actions.get(0).explicitDay == 5
                && r.actions.get(0).explicitMonth == 0
                && r.actions.get(1).explicitDay == 10
                && r.allValues.size() == 2);
        r = p("05/12 paguei 800 de aluguel");
        check("tempo data dd/mm dezembro", r.actions.size() == 1
                && action(r, 0, "gasto", 80000, "Moradia")
                && r.actions.get(0).explicitDay == 5
                && r.actions.get(0).explicitMonth == 12);
        r = p("dia 5 de dezembro paguei 800 de aluguel e dia 10 de janeiro paguei 110 de luz");
        check("tempo data com mes nomeado", r.actions.size() == 2
                && r.actions.get(0).explicitMonth == 12
                && r.actions.get(1).explicitMonth == 1
                && r.actions.get(1).explicitDay == 10);
        r = p("em dezembro gastei 500 no mercado");
        check("tempo mes nomeado sem dia", r.actions.size() == 1
                && r.actions.get(0).explicitMonth == 12
                && r.actions.get(0).explicitDay == 0
                && r.actions.get(0).period == PeriodKind.MES_NOMEADO);
        r = p("semana passada gastei 200 no mercado e hoje 50 na farmácia");
        check("tempo semana passada x hoje", r.actions.size() == 2
                && r.actions.get(0).period == PeriodKind.SEMANA_PASSADA
                && r.actions.get(1).dayOffset == 0);
        r = p("ontem mercado 50 farmacia 30");
        check("tempo pares implicitos herdado", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == -1
                && r.actions.get(1).timeInherited);
        r = p("mercado 50 ontem farmacia 30 hoje");
        check("tempo pares implicitos cada um", r.actions.size() == 2
                && r.actions.get(0).dayOffset == -1
                && r.actions.get(1).dayOffset == 0);
        r = p("paguei a luz ontem");
        check("tempo fixo sem valor", r.actions.size() == 1
                && r.actions.get(0).type == ActionType.FIXED
                && r.actions.get(0).dayOffset == -1);

        // ---- 2) negação / cancelamento / já registrado ----
        r = p("Não registra os 40 da farmácia");
        check("nao registra sem acao", r.actions.isEmpty() && r.handled
                && r.cancelled && r.suppressedCount == 1
                && r.suppressedValues.get(0) == 4000
                && r.suppressedLabels.get(0).equals("Farmácia"));
        r = p("gastei 50 mas não lança");
        check("cancelamento posterior", r.actions.isEmpty() && r.handled
                && r.cancelled && r.suppressedCount == 1
                && r.suppressedValues.get(0) == 5000);
        r = p("já registrei os 40 da farmácia");
        check("ja registrei valor", r.actions.isEmpty() && r.handled
                && r.alreadyRegistered && r.suppressedCount == 1
                && r.suppressedValues.get(0) == 4000);
        r = p("não registra os 40 da farmácia, mas gastei 20 no mercado");
        check("supressao nao bloqueia vizinha", r.actions.size() == 1
                && action(r, 0, "gasto", 2000, "Mercado")
                && r.suppressedCount == 1);
        r = p("não gastei 50 no mercado, gastei 30 na farmácia");
        check("negacao fato com vizinha", r.actions.size() == 1
                && action(r, 0, "gasto", 3000, "Saúde")
                && r.negated && r.suppressedValues.get(0) == 5000);
        r = p("gastei 40 na farmácia, não registra os 40");
        check("referencia suprime anterior sem duplicar",
                r.actions.isEmpty() && r.suppressedCount == 1
                && r.allValues.size() == 1);
        r = p("gastei 40 no mercado e 40 na farmácia, não registra os 40 da farmácia");
        check("referencia casa categoria certa", r.actions.size() == 1
                && action(r, 0, "gasto", 4000, "Mercado")
                && r.suppressedCount == 1);
        r = p("gastei 50 no mercado e 30 na farmácia, cancela tudo");
        check("cancela tudo", r.actions.isEmpty()
                && r.suppressedCount == 2
                && r.suppressedLabels.get(1).equals("Farmácia"));
        r = p("recebi 500 do freela, já registrei");
        check("ja registrei posterior", r.actions.isEmpty()
                && r.alreadyRegistered && r.suppressedCount == 1);
        r = p("já registrei a farmácia, gastei 20 no mercado");
        check("ja registrei sem valor nao bloqueia",
                r.actions.size() == 1 && r.alreadyRegistered
                && r.suppressedCount == 0);
        r = p("não precisa lançar os 40 da farmácia");
        check("nao precisa lancar", r.actions.isEmpty()
                && r.suppressedCount == 1 && r.cancelled);
        r = p("não foi 50 no mercado, foi 30");
        check("correcao nao foi", r.actions.size() == 1
                && r.actions.get(0).cents == 3000 && r.negated
                && r.suppressedValues.get(0) == 5000);
        r = p("gastei 25 e 30 no mercado, não lança os 30");
        check("supressao desfaz ambiguidade", !r.hasAmbiguity()
                && r.actions.size() == 1
                && action(r, 0, "gasto", 2500, "Mercado")
                && r.suppressedCount == 1);
        r = p("gastei 40 na farmácia, não registra, gastei 20");
        check("categoria suprimida nao pinta vizinha",
                r.actions.size() == 1
                && r.actions.get(0).category.equals("Outros"));
        r = p("já paguei 800 de aluguel");
        check("ja paguei e gasto real", r.actions.size() == 1
                && action(r, 0, "gasto", 80000, "Moradia")
                && !r.alreadyRegistered);
        r = p("não gastei nada hoje");
        check("negacao sem valor sinaliza", r.actions.isEmpty()
                && r.handled && r.negated && r.suppressedCount == 0);
        r = p("não tenho 300, gastei 50 no mercado");
        check("saldo negado nao vira gasto", r.actions.size() == 1
                && action(r, 0, "gasto", 5000, "Mercado") && r.negated
                && r.statedBalanceCents == -1);

        // ---- 3) vocabulário cotidiano ----
        r = p("Gastei 25,90 no almoço e 12,50 de Uber");
        check("almoco x uber", r.actions.size() == 2
                && action(r, 0, "gasto", 2590, "Alimentação/Delivery")
                && r.actions.get(0).description.equals("Almoço")
                && action(r, 1, "gasto", 1250, "Transporte"));
        r = p("gastei 20 no café e 35 na janta");
        check("cafe e janta", r.actions.size() == 2
                && r.actions.get(0).description.equals("Café")
                && r.actions.get(1).description.equals("Janta")
                && r.actions.get(1).category.equals("Alimentação/Delivery"));
        r = p("almociei 25, jantei 40 e lanchei 15");
        check("verbos de refeicao", r.actions.size() == 3
                && r.actions.get(0).description.equals("Almoço")
                && r.actions.get(1).description.equals("Janta")
                && r.actions.get(2).description.equals("Lanche"));
        r = p("gastei 18 na marmita e 30 de gasolina");
        check("marmita x gasolina", r.actions.size() == 2
                && r.actions.get(0).description.equals("Marmita")
                && action(r, 1, "gasto", 3000, "Transporte"));
        r = p("pedi um ifood 45 e um uber eats 38");
        check("delivery nao vira transporte", r.actions.size() == 2
                && r.actions.get(0).category.equals("Alimentação/Delivery")
                && r.actions.get(1).category.equals("Alimentação/Delivery"));
        r = p("gastei 60 na feira, 25 na padaria e 90 no acougue");
        check("feira padaria acougue mercado", r.actions.size() == 3
                && r.actions.get(0).category.equals("Mercado")
                && r.actions.get(1).description.equals("Padaria")
                && r.actions.get(2).category.equals("Mercado"));
        r = p("paguei 35 de taxi, 20 de metro e 80 de racao");
        check("taxi metro racao", r.actions.size() == 3
                && r.actions.get(0).category.equals("Transporte")
                && r.actions.get(1).category.equals("Transporte")
                && r.actions.get(2).description.equals("Ração"));

        // ---- 4) vocativos e cortesias ----
        r = p("Bibo, me diz, por favor, quanto tenho disponível");
        check("vocativo saldo", r.actions.isEmpty()
                && r.questions.size() == 1 && r.courtesy
                && r.questions.get(0).text.contains("quanto tenho")
                && r.questions.get(0).text.contains("disponivel"));
        r = p("quanto tenho disponível, bibo, por favor");
        check("vocativo no fim", r.actions.isEmpty()
                && r.questions.size() == 1
                && r.questions.get(0).text.equals("quanto tenho disponivel"));
        r = p("quanto, bibo, tenho disponível");
        check("vocativo no meio", r.questions.size() == 1
                && r.questions.get(0).text.contains("quanto tenho"));
        r = p("Bibo, me fala meu saldo");
        check("me fala meu saldo", r.actions.isEmpty()
                && r.questions.size() == 1 && r.courtesy
                && r.questions.get(0).text.contains("quanto tenho"));
        r = p("me mostra, por favor, qual o valor disponível");
        check("qual valor disponivel vira saldo",
                r.questions.size() == 1
                && r.questions.get(0).text.contains("quanto tenho disponivel"));
        r = p("por favor, bibo, me diz quanto gastei hoje");
        check("cortesia nao rouba pergunta gasto",
                r.actions.isEmpty() && r.questions.size() == 1
                && r.questions.get(0).text.equals("quanto gastei hoje"));
        r = p("bibo gastei 50 no mercado, por favor");
        check("vocativo nao rouba acao", r.actions.size() == 1
                && action(r, 0, "gasto", 5000, "Mercado") && r.courtesy);
        r = p("me diz, bibo, gastei 25,90 no almoço e quanto sobrou");
        check("vocativo acao mais pergunta", r.actions.size() == 1
                && action(r, 0, "gasto", 2590, "Alimentação/Delivery")
                && r.questions.size() == 1
                && r.questions.get(0).text.contains("sobrou"));
        r = p("oi bibo, quanto tenho disponível esse mês");
        check("saudacao saldo mes", r.questions.size() == 1
                && r.questions.get(0).text.contains("quanto tenho disponivel"));

        System.out.println("InformalFinanceTest: " + passed + " ok, " + failed + " falhas");
        if (failed > 0) System.exit(1);
    }
}
