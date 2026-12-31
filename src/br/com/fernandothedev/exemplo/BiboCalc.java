package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calculadoras do Bibo (1.5.0): contas com os números da própria pergunta.
 * Lógica pura, testável na JVM. Quando falta número, ele pede o número
 * em vez de inventar.
 */
public class BiboCalc {

    static List<Double> numbers(String q) {
        List<Double> out = new ArrayList<Double>();
        if (q == null) return out;
        String s = q.replace("R$", " ").replace("r$", " ");
        Matcher m = Pattern.compile("\\d+(?:[.,]\\d+)?").matcher(s);
        while (m.find()) {
            try {
                out.add(Double.parseDouble(m.group().replace(',', '.')));
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** Primeiro valor em reais da pergunta, em centavos; -1 se não houver. */
    public static long firstMoneyCents(String q) {
        List<Double> n = numbers(q);
        if (n.isEmpty()) return -1;
        double v = n.get(0);
        String norm = AssistantBrain.normalize(q);
        if (norm.contains("mil") && v < 1000) v *= 1000;
        return Math.round(v * 100);
    }

    static String money(double reais) {
        return Money.format(Math.round(reais * 100));
    }

    static String num(double v) {
        if (v == Math.floor(v)) return String.valueOf((long) v);
        return String.format(java.util.Locale.US, "%.2f", v).replace('.', ',');
    }

    public static String answer(CalcKey key, String question) {
        if (key == null) return null;
        List<Double> n = numbers(question);
        String norm = AssistantBrain.normalize(question);
        double a = n.size() > 0 ? n.get(0) : -1;
        double b = n.size() > 1 ? n.get(1) : -1;
        double c = n.size() > 2 ? n.get(2) : -1;

        if (key == CalcKey.PORCENTAGEM) {
            if (a < 0 || b < 0)
                return "Me passa os dois números, tipo: quanto é 15% de 800?";
            // "15% de 800": primeiro é o percentual
            return num(a) + "% de " + money(b) + " é " + money(b * a / 100.0) + ".";
        }
        if (key == CalcKey.DESCONTO || key == CalcKey.ACRESCIMO) {
            if (a < 0 || b < 0)
                return "Me passa preço e percentual, tipo: 200 com 20% de desconto.";
            double price = Math.max(a, b);
            double pct = Math.min(a, b);
            double result = key == CalcKey.DESCONTO ? price * (1 - pct / 100.0)
                    : price * (1 + pct / 100.0);
            return money(price) + (key == CalcKey.DESCONTO ? " com " : " com mais ")
                    + num(pct) + "% " + (key == CalcKey.DESCONTO ? "de desconto" : "de acréscimo")
                    + " fica " + money(result) + ".";
        }
        if (key == CalcKey.JUROS_SIMPLES || key == CalcKey.JUROS_COMPOSTOS) {
            if (a < 0 || b < 0)
                return "Me passa valor e taxa, tipo: 1000 a 1% ao mês por 12 meses.";
            double principal = a;
            double rate = b / 100.0;
            double months = c > 0 ? c : 12;
            double total = key == CalcKey.JUROS_SIMPLES
                    ? principal * (1 + rate * months)
                    : principal * Math.pow(1 + rate, months);
            return money(principal) + " a " + num(b) + "% ao mês por "
                    + num(months) + " meses vira " + money(total)
                    + " em juros " + (key == CalcKey.JUROS_SIMPLES ? "simples" : "compostos")
                    + ", ganho de " + money(total - principal) + ".";
        }
        if (key == CalcKey.PARCELA) {
            if (a < 0 || b < 0)
                return "Me passa valor e número de parcelas, tipo: 1200 em 10 vezes.";
            double total = Math.max(a, b);
            double parts = Math.min(a, b);
            if (parts <= 0) return "Número de parcelas precisa ser maior que zero.";
            return money(total) + " em " + num(parts) + " vezes fica "
                    + money(total / parts) + " por parcela, sem juros.";
        }
        if (key == CalcKey.DIVIDIR) {
            if (a < 0 || b < 0)
                return "Me passa o total e quantas pessoas, tipo: divide 240 entre 4.";
            double total = Math.max(a, b);
            double people = Math.min(a, b);
            if (people <= 0) return "Preciso de pelo menos uma pessoa para dividir.";
            return money(total) + " dividido entre " + num(people)
                    + " pessoas fica " + money(total / people) + " para cada um.";
        }
        if (key == CalcKey.SALARIO_DIA || key == CalcKey.SALARIO_HORA) {
            if (a < 0)
                return "Me passa teu ganho mensal, tipo: ganho 3000 por mês.";
            double daily = a / 22.0;
            if (key == CalcKey.SALARIO_DIA)
                return "Ganhando " + money(a) + " por mês em 22 dias úteis, teu dia vale cerca de "
                        + money(daily) + ".";
            double hours = b > 0 && b <= 16 ? b : 8;
            return "Ganhando " + money(a) + " por mês, em 22 dias de "
                    + num(hours) + " horas, tua hora vale cerca de "
                    + money(daily / hours) + ".";
        }
        if (key == CalcKey.META_MENSAL) {
            if (a < 0 || b < 0)
                return "Me passa objetivo e prazo, tipo: juntar 6000 em 12 meses.";
            double target = Math.max(a, b);
            double months = Math.min(a, b);
            if (months <= 0) return "O prazo precisa ser maior que zero.";
            return "Para juntar " + money(target) + " em " + num(months)
                    + " meses, guarda " + money(target / months) + " por mês.";
        }
        if (key == CalcKey.TEMPO_META) {
            if (a < 0 || b < 0)
                return "Me passa objetivo e quanto guarda por mês, tipo: juntar 6000 guardando 500.";
            double target = Math.max(a, b);
            double monthly = Math.min(a, b);
            if (monthly <= 0) return "Guardando zero a meta não anda, ursinho sincero.";
            long months = (long) Math.ceil(target / monthly);
            return "Guardando " + money(monthly) + " por mês, tu junta "
                    + money(target) + " em cerca de " + months + " meses.";
        }
        if (key == CalcKey.RESERVA_CALC) {
            if (a < 0)
                return "Me passa teu gasto essencial mensal, tipo: gasto 2000 por mês.";
            return "Com gasto essencial de " + money(a) + " por mês, uma reserva de "
                    + "3 a 6 meses fica entre " + money(a * 3) + " e " + money(a * 6) + ".";
        }
        if (key == CalcKey.ECONOMIA_CORTE || key == CalcKey.RENDA_EXTRA_CALC) {
            if (a < 0) return "Me passa o valor mensal do cenário.";
            return money(a) + " por mês " + (key == CalcKey.ECONOMIA_CORTE
                    ? "cortado vira " : "a mais vira ")
                    + money(a * 6) + " em 6 meses e " + money(a * 12) + " em um ano.";
        }
        if (key == CalcKey.PRECO_FREELA) {
            if (a < 0)
                return "Me passa quanto tu quer ganhar no mês e as horas do serviço, tipo: quero 4000 no mês, serviço de 20 horas.";
            double monthly = a;
            double hours = b > 0 ? b : 20;
            double hourValue = monthly / 100.0;
            return "Mirando " + money(monthly) + " no mês com cerca de 100 horas vendáveis, "
                    + "tua hora sai perto de " + money(hourValue)
                    + ". Um serviço de " + num(hours) + " horas fica em torno de "
                    + money(hourValue * hours) + ", antes de imposto e custo.";
        }
        if (key == CalcKey.MARGEM) {
            if (a < 0 || b < 0)
                return "Me passa custo e preço de venda, tipo: custo 60, vendo por 100.";
            double cost = Math.min(a, b);
            double price = Math.max(a, b);
            if (price <= 0) return "Preço de venda precisa ser maior que zero.";
            double margin = (price - cost) / price * 100.0;
            return "Comprando por " + money(cost) + " e vendendo por " + money(price)
                    + ", sobram " + money(price - cost) + " por venda, margem de "
                    + num(margin) + "%.";
        }
        if (key == CalcKey.EQUILIBRIO) {
            if (a < 0 || b < 0)
                return "Me passa custo fixo mensal e quanto sobra por venda, tipo: fixo 3000, sobra 50 por venda.";
            double fixed = Math.max(a, b);
            double perSale = Math.min(a, b);
            if (perSale <= 0) return "Se não sobra nada por venda, não há equilíbrio, só prejuízo.";
            long sales = (long) Math.ceil(fixed / perSale);
            return "Com custo fixo de " + money(fixed) + " e sobra de "
                    + money(perSale) + " por venda, tu empata com " + sales
                    + " vendas no mês.";
        }
        if (key == CalcKey.REGRA72) {
            if (a < 0) return "Me passa a taxa, tipo: regra dos 72 a 1% ao mês.";
            if (a <= 0) return "Taxa zero não dobra nunca, ursinho matemático.";
            return "Pela regra dos 72, a " + num(a) + "% ao mês o dinheiro dobra em cerca de "
                    + num(72.0 / a) + " meses.";
        }
        if (key == CalcKey.DIAS_ENTRE) {
            return "Me fala a data, tipo: quantos dias faltam para 25 de dezembro, "
                    + "que eu conto no calendário contigo.";
        }
        if (key == CalcKey.CONVERSAO) {
            if (a < 0 || b < 0)
                return "Eu não busco cotação ao vivo, fico offline. Me passa valor e cotação, tipo: 100 dólares a 5 reais.";
            return num(a) + " na cotação de " + money(b) + " dá " + money(a * b) + ".";
        }
        return null;
    }
}
