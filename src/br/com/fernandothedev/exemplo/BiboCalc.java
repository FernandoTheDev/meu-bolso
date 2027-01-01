package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calculadoras do Bibo (1.5.0): contas com os números da própria pergunta.
 * Lógica pura, testável na JVM. Quando falta número, ele pede o número
 * em vez de inventar.
 *
 * Auditoria 1.8.2: número em formato brasileiro de verdade
 * ("1.691,64", "1.200", "2 mil", "1,5k"), papel de cada número pelo
 * contexto ("50 com 60% de desconto" não troca preço e percentual),
 * sinal respeitado, taxa ao ano convertida e teto de sanidade em vez
 * de overflow formatado como valor exato.
 */
public class BiboCalc {

    static class Num {
        double value;
        int start;
        int end;
        boolean percent;   // número colado em %
        String after = ""; // texto logo depois, para papel contextual
        String before = "";
    }

    static List<Num> nums(String q) {
        List<Num> out = new ArrayList<Num>();
        if (q == null) return out;
        // normalização própria: AssistantBrain.normalize apaga a
        // pontuação e "1.691,64" viraria três números
        String s = java.text.Normalizer.normalize(
                q.toLowerCase(new java.util.Locale("pt", "BR")),
                java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace("r$", " ");
        Matcher m = Pattern.compile(
                "(-)?(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?"
                + "|\\d+\\.\\d{2}(?!\\d)|\\d+(?:,\\d+)?)"
                + "\\s*(milhoes|milhao|mil|k)?\\b(\\s*%)?").matcher(s);
        while (m.find()) {
            long cents = Money.parseTokenCents(m.group(2));
            if (cents < 0) continue;
            double v = cents / 100.0;
            String mult = m.group(3);
            if (mult != null && (mult.equals("mil") || mult.equals("k"))) {
                v *= 1000;
            } else if (mult != null) {
                v *= 1000000;
            }
            if (m.group(1) != null) v = -v;
            Num n = new Num();
            n.value = v;
            n.start = m.start();
            n.end = m.end();
            n.percent = m.group(4) != null;
            n.after = s.substring(m.end(),
                    Math.min(s.length(), m.end() + 18)).trim();
            n.before = s.substring(Math.max(0, m.start() - 18),
                    m.start()).trim();
            out.add(n);
        }
        return out;
    }

    static List<Double> numbers(String q) {
        List<Double> out = new ArrayList<Double>();
        for (Num n : nums(q)) out.add(n.value);
        return out;
    }

    /** Primeiro valor em reais da pergunta, em centavos; -1 se não houver. */
    public static long firstMoneyCents(String q) {
        List<Num> n = nums(q);
        for (Num num : n) {
            if (!num.percent) return Math.round(num.value * 100);
        }
        return -1;
    }

    static String money(double reais) {
        if (Double.isNaN(reais) || Double.isInfinite(reais)
                || Math.abs(reais) > 9.0e13) {
            return "um valor grande demais para fazer sentido";
        }
        return Money.format(Math.round(reais * 100));
    }

    static String num(double v) {
        if (v == Math.floor(v) && Math.abs(v) < 1e15) {
            return String.valueOf((long) v);
        }
        return String.format(java.util.Locale.US, "%.2f", v).replace('.', ',');
    }

    /** Número com papel contextual; null se nenhum casa. */
    static Num role(List<Num> n, String afterStarts, String beforeContains) {
        for (Num num : n) {
            if (afterStarts != null && num.after.startsWith(afterStarts)) {
                return num;
            }
            if (beforeContains != null
                    && num.before.contains(beforeContains)) {
                return num;
            }
        }
        return null;
    }

    static Num other(List<Num> n, Num used) {
        for (Num num : n) if (num != used) return num;
        return null;
    }

    static Num percentNum(List<Num> n) {
        for (Num num : n) if (num.percent) return num;
        return null;
    }

    public static String answer(CalcKey key, String question) {
        if (key == null) return null;
        List<Num> nums = nums(question);
        List<Double> n = numbers(question);
        String norm = AssistantBrain.normalize(question);
        double a = n.size() > 0 ? n.get(0) : -1;
        double b = n.size() > 1 ? n.get(1) : -1;
        double c = n.size() > 2 ? n.get(2) : -1;

        if (key == CalcKey.PORCENTAGEM) {
            if (a < 0 || b < 0)
                return "Me passa os dois números, tipo: quanto é 15% de 800?";
            Num pct = percentNum(nums);
            Num base = pct != null ? other(nums, pct) : null;
            double p = pct != null ? pct.value : a;
            double baseV = base != null ? base.value : b;
            return num(p) + "% de " + money(baseV) + " é "
                    + money(baseV * p / 100.0) + ".";
        }
        if (key == CalcKey.DESCONTO || key == CalcKey.ACRESCIMO) {
            if (a < 0 || b < 0)
                return "Me passa preço e percentual, tipo: 200 com 20% de desconto.";
            Num pctN = percentNum(nums);
            Num priceN = pctN != null ? other(nums, pctN) : null;
            double price = priceN != null ? priceN.value : a;
            double pct = pctN != null ? pctN.value : b;
            double result = key == CalcKey.DESCONTO ? price * (1 - pct / 100.0)
                    : price * (1 + pct / 100.0);
            return money(price) + (key == CalcKey.DESCONTO ? " com " : " com mais ")
                    + num(pct) + "% " + (key == CalcKey.DESCONTO ? "de desconto" : "de acréscimo")
                    + " fica " + money(result) + ".";
        }
        if (key == CalcKey.JUROS_SIMPLES || key == CalcKey.JUROS_COMPOSTOS) {
            if (a < 0 || b < 0)
                return "Me passa valor e taxa, tipo: 1000 a 1% ao mês por 12 meses.";
            Num rateN = percentNum(nums);
            Num monthsN = role(nums, "meses", null);
            if (monthsN == null) monthsN = role(nums, "mes", null);
            Num principalN = null;
            for (Num num : nums) {
                if (num != rateN && num != monthsN) { principalN = num; break; }
            }
            double principal = principalN != null ? principalN.value : a;
            double ratePct = rateN != null ? rateN.value : b;
            double months = monthsN != null ? monthsN.value
                    : (c > 0 && c != principal && c != ratePct ? c : 12);
            boolean yearly = norm.contains("ao ano");
            double rate = ratePct / 100.0;
            if (yearly) {
                rate = key == CalcKey.JUROS_SIMPLES ? rate / 12.0
                        : Math.pow(1 + rate, 1.0 / 12.0) - 1;
            }
            b = ratePct;
            double total = key == CalcKey.JUROS_SIMPLES
                    ? principal * (1 + rate * months)
                    : principal * Math.pow(1 + rate, months);
            if (Double.isInfinite(total) || total > 1.0e12) {
                return "Essa conta explode para um valor sem sentido "
                        + "prático, então não vou te passar um número "
                        + "inventado. Confere taxa e prazo?";
            }
            return money(principal) + " a " + num(b) + "% "
                    + (yearly ? "ao ano" : "ao mês") + " por "
                    + num(months) + " meses vira " + money(total)
                    + " em juros " + (key == CalcKey.JUROS_SIMPLES ? "simples" : "compostos")
                    + ", ganho de " + money(total - principal) + ".";
        }
        if (key == CalcKey.PARCELA) {
            if (a < 0 || b < 0)
                return "Me passa valor e número de parcelas, tipo: 1200 em 10 vezes.";
            Num partsN = role(nums, "vezes", null);
            if (partsN == null) partsN = role(nums, "parcelas", null);
            if (partsN == null) partsN = role(nums, "x", null);
            Num totalN = partsN != null ? other(nums, partsN) : null;
            double total = totalN != null ? totalN.value : a;
            double parts = partsN != null ? partsN.value : b;
            if (parts <= 0) return "Número de parcelas precisa ser maior que zero.";
            return money(total) + " em " + num(parts) + " vezes fica "
                    + money(total / parts) + " por parcela, sem juros.";
        }
        if (key == CalcKey.DIVIDIR) {
            if (a < 0 || b < 0)
                return "Me passa o total e quantas pessoas, tipo: divide 240 entre 4.";
            Num peopleN = role(nums, "pessoas", null);
            if (peopleN == null) peopleN = role(nums, null, "entre");
            if (peopleN == null) peopleN = role(nums, null, "com");
            Num totalN = peopleN != null ? other(nums, peopleN) : null;
            double total = totalN != null ? totalN.value : a;
            double people = peopleN != null ? peopleN.value : b;
            if (people <= 0) return "Preciso de pelo menos uma pessoa para dividir.";
            return money(total) + " dividido entre " + num(people)
                    + " pessoas fica " + money(total / people) + " para cada um.";
        }
        if (key == CalcKey.SALARIO_DIA || key == CalcKey.SALARIO_HORA) {
            if (a < 0)
                return "Me passa teu ganho mensal, tipo: ganho 3000 por mês.";
            Num hoursN = role(nums, "horas", null);
            Num salaryN = hoursN != null ? other(nums, hoursN) : null;
            if (salaryN != null) a = salaryN.value;
            double daily = a / 22.0;
            if (key == CalcKey.SALARIO_DIA)
                return "Ganhando " + money(a) + " por mês em 22 dias úteis, teu dia vale cerca de "
                        + money(daily) + ".";
            double hours = hoursN != null && hoursN.value > 0
                    && hoursN.value <= 16 ? hoursN.value
                    : (b > 0 && b <= 16 ? b : 8);
            return "Ganhando " + money(a) + " por mês, em 22 dias de "
                    + num(hours) + " horas, tua hora vale cerca de "
                    + money(daily / hours) + ".";
        }
        if (key == CalcKey.META_MENSAL) {
            if (a < 0 || b < 0)
                return "Me passa objetivo e prazo, tipo: juntar 6000 em 12 meses.";
            Num monthsN = role(nums, "meses", null);
            if (monthsN == null) monthsN = role(nums, "mes", null);
            Num targetN = monthsN != null ? other(nums, monthsN) : null;
            double target = targetN != null ? targetN.value : a;
            double months = monthsN != null ? monthsN.value : b;
            if (months <= 0) return "O prazo precisa ser maior que zero.";
            return "Para juntar " + money(target) + " em " + num(months)
                    + " meses, guarda " + money(target / months) + " por mês.";
        }
        if (key == CalcKey.TEMPO_META) {
            if (a < 0 || b < 0)
                return "Me passa objetivo e quanto guarda por mês, tipo: juntar 6000 guardando 500.";
            Num monthlyN = role(nums, null, "guardando");
            if (monthlyN == null) monthlyN = role(nums, "por mes", null);
            Num targetN = monthlyN != null ? other(nums, monthlyN) : null;
            double target = targetN != null ? targetN.value : a;
            double monthly = monthlyN != null ? monthlyN.value : b;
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
            Num costN = role(nums, null, "custo");
            if (costN == null) costN = role(nums, null, "comprando");
            Num priceN = role(nums, null, "vendo");
            if (priceN == null && costN != null) priceN = other(nums, costN);
            double cost = costN != null ? costN.value : a;
            double price = priceN != null ? priceN.value : b;
            if (price <= 0) return "Preço de venda precisa ser maior que zero.";
            double margin = (price - cost) / price * 100.0;
            return "Comprando por " + money(cost) + " e vendendo por " + money(price)
                    + ", sobram " + money(price - cost) + " por venda, margem de "
                    + num(margin) + "%.";
        }
        if (key == CalcKey.EQUILIBRIO) {
            if (a < 0 || b < 0)
                return "Me passa custo fixo mensal e quanto sobra por venda, tipo: fixo 3000, sobra 50 por venda.";
            Num fixedN = role(nums, null, "fixo");
            Num perSaleN = role(nums, null, "sobra");
            if (perSaleN == null && fixedN != null) {
                perSaleN = other(nums, fixedN);
            }
            double fixed = fixedN != null ? fixedN.value : a;
            double perSale = perSaleN != null ? perSaleN.value : b;
            if (perSale <= 0) return "Se não sobra nada por venda, não há equilíbrio, só prejuízo.";
            long sales = (long) Math.ceil(fixed / perSale);
            return "Com custo fixo de " + money(fixed) + " e sobra de "
                    + money(perSale) + " por venda, tu empata com " + sales
                    + " vendas no mês.";
        }
        if (key == CalcKey.REGRA72) {
            if (a < 0) return "Me passa a taxa, tipo: regra dos 72 a 1% ao mês.";
            Num rateN = percentNum(nums);
            double rate = rateN != null ? rateN.value
                    : (nums.size() > 1 ? nums.get(nums.size() - 1).value : a);
            if (rate <= 0) return "Taxa zero não dobra nunca, ursinho matemático.";
            return "Pela regra dos 72, a " + num(rate) + "% ao mês o dinheiro dobra em cerca de "
                    + num(72.0 / rate) + " meses.";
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
