package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Poderes determinísticos do Bibo (1.5.0): análise sobre os dados reais.
 *
 * Lógica pura e testável na JVM. Recebe lançamentos já marcados com a
 * regra única de fluxo do app (countable), então home, Estatísticas,
 * auditoria e Bibo nunca divergem. Nenhum número aqui vem de modelo:
 * tudo é soma, média, mediana, frequência, tendência e projeção
 * calculadas dos lançamentos, em centavos inteiros.
 */
public class BiboPowers {

    public static class Entry {
        public boolean income;
        public long cents;
        public long ts;
        public String desc = "";
        public String cat = "";
        public CategoryKind catKind = CategoryKind.CUSTOM;
        public String person = "";
        public TxKind kind = TxKind.NORMAL;
        public String account = "";
        public boolean countable = true;
        public Entry(boolean income, long cents, long ts, String desc,
                     String cat, String person, TxKind kind, boolean countable) {
            this.income = income; this.cents = cents; this.ts = ts;
            this.desc = desc == null ? "" : desc;
            this.cat = cat == null ? "" : cat; this.catKind = CategoryKind.fromKey(this.cat);
            this.person = person == null ? "" : person;
            this.kind = kind == null ? TxKind.NORMAL : kind;
            this.countable = countable;
        }
    }

    public static class Fixed {
        public String name; public long cents; public int day; public boolean paid;
        public Fixed(String name, long cents, int day, boolean paid) {
            this.name = name; this.cents = cents; this.day = day; this.paid = paid;
        }
    }

    public static class Goal {
        public String name; public long saved; public long target; public long deadlineTs;
        public Goal(String name, long saved, long target, long deadlineTs) {
            this.name = name; this.saved = saved; this.target = target;
            this.deadlineTs = deadlineTs;
        }
    }

    public static class Context {
        public List<Entry> entries = new ArrayList<Entry>();
        public List<Fixed> fixed = new ArrayList<Fixed>();
        public List<Goal> goals = new ArrayList<Goal>();
        public Map<String, Long> budgets = new LinkedHashMap<String, Long>();
        public long accountsBalance = 0;
        public long invoicesTotal = 0;
        public long limitAvailable = 0;
        public long limitTotal = 0;
        public long futureInstallments = 0;
        public int memories = 0;
        public List<String> plans = new ArrayList<String>();
        public long now = System.currentTimeMillis();
    }

    static final TimeZone TZ = TimeZone.getTimeZone("America/Sao_Paulo");
    static final String[] MONTHS = {"janeiro","fevereiro","março","abril","maio",
            "junho","julho","agosto","setembro","outubro","novembro","dezembro"};

    static String money(long cents) { return Money.format(cents); }
    static String pct(long part, long total) {
        if (total <= 0) return "0%";
        long p = Math.round(part * 1000.0 / total);
        return (p / 10) + "," + (p % 10) + "%";
    }
    static Calendar cal(long ts) {
        Calendar c = Calendar.getInstance(TZ);
        c.setTimeInMillis(ts);
        return c;
    }
    static int monthIndex(long ts) {
        Calendar c = cal(ts);
        return c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH);
    }
    static boolean sameMonth(Entry e, long now) {
        return monthIndex(e.ts) == monthIndex(now);
    }
    static List<Entry> flow(Context ctx, Boolean income, boolean monthOnly) {
        List<Entry> out = new ArrayList<Entry>();
        for (Entry e : ctx.entries) {
            if (!e.countable) continue;
            if (income != null && e.income != income) continue;
            if (monthOnly && !sameMonth(e, ctx.now)) continue;
            out.add(e);
        }
        return out;
    }
    static long sum(List<Entry> list) {
        long s = 0; for (Entry e : list) s += e.cents; return s;
    }
    static Map<String, Long> groupSum(List<Entry> list, int mode) {
        Map<String, Long> m = new HashMap<String, Long>();
        for (Entry e : list) {
            String k = mode == 0 ? e.cat : mode == 1 ? e.person : e.desc;
            if (k == null || k.isEmpty()) k = "Sem nome";
            Long v = m.get(k);
            m.put(k, (v == null ? 0 : v) + e.cents);
        }
        return m;
    }
    static Map<String, Integer> groupCount(List<Entry> list, int mode) {
        Map<String, Integer> m = new HashMap<String, Integer>();
        for (Entry e : list) {
            String k = mode == 0 ? e.cat : mode == 1 ? e.person : e.desc;
            if (k == null || k.isEmpty()) k = "Sem nome";
            Integer v = m.get(k);
            m.put(k, (v == null ? 0 : v) + 1);
        }
        return m;
    }
    static List<Map.Entry<String, Long>> sortedDesc(Map<String, Long> m) {
        List<Map.Entry<String, Long>> list =
                new ArrayList<Map.Entry<String, Long>>(m.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Long>>() {
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return b.getValue().compareTo(a.getValue());
            }
        });
        return list;
    }
    static String topList(Map<String, Long> m, int n, long total) {
        StringBuilder sb = new StringBuilder();
        List<Map.Entry<String, Long>> list = sortedDesc(m);
        for (int i = 0; i < Math.min(n, list.size()); i++) {
            if (i > 0) sb.append(", ");
            sb.append(list.get(i).getKey()).append(" ")
              .append(money(list.get(i).getValue()));
            if (total > 0) sb.append(" (").append(pct(list.get(i).getValue(), total)).append(")");
        }
        return sb.toString();
    }
    /** Ranking em lista bonita: categoria em negrito, valor destacado. */
    static String rankingList(Map<String, Long> m, int n, long total) {
        StringBuilder sb = new StringBuilder();
        List<Map.Entry<String, Long>> list = sortedDesc(m);
        for (int i = 0; i < Math.min(n, list.size()); i++) {
            sb.append("\n- **").append(list.get(i).getKey()).append("** — ")
              .append(money(list.get(i).getValue()));
            if (total > 0) sb.append(" (").append(pct(list.get(i).getValue(), total)).append(")");
        }
        return sb.toString();
    }

    /**
     * Fluxo genérico do mês (1.7.0): "quanto entrou?" e "quanto saiu?"
     * sem dizer Pix, categoria ou pessoa são o fluxo do mês inteiro,
     * nunca o recorte do Pix. O print do Fernando mostrou o erro:
     * "quanto entrou" virava Pix entrando e "quanto saiu" Pix saindo.
     * Pix só quando a pessoa fala Pix. Devolve "in", "out", "left" ou
     * null quando a pergunta tem recorte próprio (categoria, pessoa,
     * período que não é o mês, orçamento, caixinha...).
     */
    public static PowerKey genericFlow(String question) {
        String n = AssistantBrain.normalize(question);
        if (n.isEmpty() || n.contains("pix")) return null;
        // período que não é o mês tem caminho próprio no cérebro antigo
        if (n.contains("hoje") || n.contains("ontem") || n.contains("semana")
                || n.contains("mes passado") || n.contains("ano")
                || n.contains("30 dias")) return null;
        // recorte próprio: não é fluxo genérico
        String[] cuts = {"orcamento", "caixinha", "meta", "categoria",
                "cartao", "fatura", "conta", "saldo", "mercado", "freela",
                "salario", "aluguel", "assinatura", "taxa", "divida"};
        for (String c : cuts) if (n.contains(c)) return null;

        // remove enchimento por palavra inteira ("ai" nao pode comer
        // o meio de "saiu")
        String core = " " + n + " ";
        String[] fillers = {"me fala", "me diz", "me mostra", "bibo",
                "por favor", "esse mes", "neste mes", "no mes", "do mes",
                "no total", "total", "ai", "entao"};
        for (String f : fillers) core = core.replace(" " + f + " ", " ");
        core = core.replaceAll("\\s+", " ").trim();

        // a normalizacao reduz radical: entrou->entr, gastei->gast,
        // sobrou->sobr, recebi->receb, ganhei->ganh
        if (core.equals("quanto entr") || core.equals("quanto receb")
                || core.equals("quanto ganh") || core.equals("entr")
                || core.equals("quanto foi de entr")
                || core.equals("quanto de entr")
                || core.equals("o que entr")) return PowerKey.FLUXO_ENTRADA;
        if (core.equals("quanto saiu") || core.equals("quanto gast")
                || core.equals("gast") || core.equals("quanto foi de saida")
                || core.equals("quanto de saida")
                || core.equals("o que saiu")) return PowerKey.FLUXO_SAIDA;
        if (core.equals("quanto sobr") || core.equals("quanto restou")
                || core.equals("sobr") || core.equals("o que sobr")) return PowerKey.FLUXO_SOBRA;
        return null;
    }

    static int dayOfMonth(long now) { return cal(now).get(Calendar.DAY_OF_MONTH); }
    static int daysInMonth(long now) { return cal(now).getActualMaximum(Calendar.DAY_OF_MONTH); }
    static String dateLabel(long ts) {
        Calendar c = cal(ts);
        return c.get(Calendar.DAY_OF_MONTH) + " de " + MONTHS[c.get(Calendar.MONTH)];
    }
    static long monthTotal(Context ctx, int monthIdx, boolean income) {
        long s = 0;
        for (Entry e : ctx.entries) {
            if (e.countable && e.income == income && monthIndex(e.ts) == monthIdx)
                s += e.cents;
        }
        return s;
    }
    static List<Integer> monthsPresent(Context ctx) {
        List<Integer> months = new ArrayList<Integer>();
        for (Entry e : ctx.entries) {
            if (!e.countable) continue;
            int mi = monthIndex(e.ts);
            if (!months.contains(mi)) months.add(mi);
        }
        Collections.sort(months);
        return months;
    }

    /** Responde uma intenção power:*; null se a chave não é daqui. */
    public static String answer(PowerKey key, Context ctx, String question) {
        if (key == null || ctx == null) return null;
        List<Entry> outMonth = flow(ctx, false, true);
        List<Entry> inMonth = flow(ctx, true, true);
        long out = sum(outMonth), in = sum(inMonth);
        int day = Math.max(1, dayOfMonth(ctx.now));
        int dim = daysInMonth(ctx.now);

        if (key == PowerKey.FLUXO_ENTRADA) {
            return "Neste mês entraram " + money(in) + ".";
        }
        if (key == PowerKey.FLUXO_SAIDA) {
            return "Neste mês saíram " + money(out) + ".";
        }
        if (key == PowerKey.FLUXO_SOBRA) {
            long left = in - out;
            String head = left >= 0
                    ? "Sobraram " + money(left) + " neste mês"
                    : "Neste mês faltaram " + money(-left);
            return head + " — entraram " + money(in) + " e saíram "
                    + money(out) + ". Teu saldo em contas está em "
                    + money(ctx.accountsBalance) + ".";
        }
        if (key == PowerKey.MEDIA_DIARIA) {
            return "Tua média está em " + money(out / day)
                    + " de gasto por dia neste mês — " + money(out) + " em "
                    + day + (day == 1 ? " dia" : " dias") + ".";
        }
        if (key == PowerKey.MEDIA_SEMANAL) {
            long weeks = Math.max(1, Math.round(day / 7.0));
            return "Tua média semanal de gasto neste mês está em "
                    + money(out / weeks) + " por semana, de um total de "
                    + money(out) + " até aqui.";
        }
        if (key == PowerKey.MEDIA_MENSAL || key == PowerKey.RENDA_MEDIA
                || key == PowerKey.SOBRA_MEDIA) {
            List<Integer> months = monthsPresent(ctx);
            if (months.isEmpty()) return "Ainda não tenho meses com lançamento para tirar média.";
            long total = 0;
            for (int mi : months) {
                long o = monthTotal(ctx, mi, false);
                long i = monthTotal(ctx, mi, true);
                total += key == PowerKey.MEDIA_MENSAL ? o
                        : key == PowerKey.RENDA_MEDIA ? i : (i - o);
            }
            String what = key == PowerKey.MEDIA_MENSAL ? "de gasto"
                    : key == PowerKey.RENDA_MEDIA ? "de entrada" : "de sobra";
            return "Nos " + months.size() + " meses que eu tenho aqui, tua média "
                    + what + " é " + money(total / months.size()) + " por mês.";
        }
        if (key == PowerKey.MEDIANA || key == PowerKey.TICKET_MEDIO) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês para eu medir.";
            List<Long> vals = new ArrayList<Long>();
            for (Entry e : outMonth) vals.add(e.cents);
            Collections.sort(vals);
            long median = vals.size() % 2 == 1 ? vals.get(vals.size() / 2)
                    : (vals.get(vals.size() / 2 - 1) + vals.get(vals.size() / 2)) / 2;
            if (key == PowerKey.MEDIANA)
                return "A mediana dos teus gastos do mês é " + money(median)
                        + ": metade das compras fica abaixo disso e metade acima. "
                        + "A média é " + money(out / Math.max(1, outMonth.size())) + ".";
            return "Teu ticket médio neste mês é "
                    + money(out / Math.max(1, outMonth.size())) + " por gasto, em "
                    + outMonth.size() + " lançamentos que somam " + money(out) + ".";
        }
        if (key == PowerKey.QTD_LANCAMENTOS || key == PowerKey.QTD_GASTOS
                || key == PowerKey.QTD_ENTRADAS) {
            int n = key == PowerKey.QTD_LANCAMENTOS ? outMonth.size() + inMonth.size()
                    : key == PowerKey.QTD_GASTOS ? outMonth.size() : inMonth.size();
            String what = key == PowerKey.QTD_LANCAMENTOS ? "lançamentos no fluxo"
                    : key == PowerKey.QTD_GASTOS ? "gastos" : "entradas";
            return "Contei aqui: " + n + " " + what + " neste mês.";
        }
        if (key == PowerKey.MAIOR_ENTRADA || key == PowerKey.MENOR_GASTO
                || key == PowerKey.MENOR_ENTRADA) {
            List<Entry> list = key == PowerKey.MENOR_GASTO ? outMonth : inMonth;
            if (list.isEmpty()) return "Ainda não há lançamento desse tipo neste mês.";
            Entry best = list.get(0);
            for (Entry e : list) {
                if (key == PowerKey.MAIOR_ENTRADA ? e.cents > best.cents
                        : e.cents < best.cents) best = e;
            }
            String what = key == PowerKey.MAIOR_ENTRADA ? "Tua maior entrada"
                    : key == PowerKey.MENOR_GASTO ? "Teu menor gasto" : "Tua menor entrada";
            return what + " do mês foi " + best.desc + ", " + money(best.cents)
                    + ", em " + dateLabel(best.ts) + ".";
        }
        if (key == PowerKey.DESC_FREQUENTE || key == PowerKey.CAT_FREQUENTE) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês.";
            Map<String, Integer> counts = groupCount(outMonth, key == PowerKey.CAT_FREQUENTE ? 0 : 2);
            String best = null; int bestN = -1;
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getValue() > bestN) { bestN = e.getValue(); best = e.getKey(); }
            }
            return (key == PowerKey.CAT_FREQUENTE ? "A categoria que tu mais usa é "
                    : "Onde tu mais compra é ") + best + ", " + bestN
                    + (bestN == 1 ? " vez" : " vezes") + " neste mês.";
        }
        if (key == PowerKey.DESC_MAIOR_TOTAL || key == PowerKey.FONTE_RENDA) {
            List<Entry> list = key == PowerKey.FONTE_RENDA ? inMonth : outMonth;
            if (list.isEmpty()) return "Ainda não há lançamento desse tipo neste mês.";
            Map<String, Long> m = groupSum(list, 2);
            List<Map.Entry<String, Long>> sorted = sortedDesc(m);
            long total = sum(list);
            return (key == PowerKey.FONTE_RENDA ? "Tua principal fonte de entrada é **"
                    : "Para quem tu mais pagou foi **") + sorted.get(0).getKey()
                    + "**, com " + money(sorted.get(0).getValue()) + " ("
                    + pct(sorted.get(0).getValue(), total) + " do total)."
                    + rankingList(m, 3, total);
        }
        if (key == PowerKey.DIA_MAIOR || key == PowerKey.DIA_MENOR) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês.";
            Map<Integer, Long> byDay = new HashMap<Integer, Long>();
            for (Entry e : outMonth) {
                int d = cal(e.ts).get(Calendar.DAY_OF_MONTH);
                Long v = byDay.get(d);
                byDay.put(d, (v == null ? 0 : v) + e.cents);
            }
            int bestDay = -1; long bestVal = key == PowerKey.DIA_MAIOR ? -1 : Long.MAX_VALUE;
            for (Map.Entry<Integer, Long> e : byDay.entrySet()) {
                if (key == PowerKey.DIA_MAIOR ? e.getValue() > bestVal
                        : e.getValue() < bestVal) {
                    bestVal = e.getValue(); bestDay = e.getKey();
                }
            }
            return (key == PowerKey.DIA_MAIOR ? "Teu dia mais caro do mês foi dia "
                    : "Teu dia mais barato com gasto foi dia ") + bestDay
                    + ", com " + money(bestVal) + ".";
        }
        if (key == PowerKey.FIM_SEMANA || key == PowerKey.DIA_UTIL) {
            long total = 0; int days = 0;
            boolean[] seen = new boolean[32];
            for (Entry e : outMonth) {
                int dow = cal(e.ts).get(Calendar.DAY_OF_WEEK);
                boolean weekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;
                if (weekend == (key == PowerKey.FIM_SEMANA)) {
                    total += e.cents;
                    int d = cal(e.ts).get(Calendar.DAY_OF_MONTH);
                    if (!seen[d]) { seen[d] = true; days++; }
                }
            }
            String what = key == PowerKey.FIM_SEMANA ? "fim de semana" : "dia útil";
            if (days == 0) return "Ainda não tenho gasto de " + what + " neste mês.";
            return "Em " + what + " tu gastou " + money(total) + " neste mês, média de "
                    + money(total / days) + " por dia com gasto.";
        }
        if (key == PowerKey.SEMANAS_MES) {
            long[] weeks = new long[5];
            for (Entry e : outMonth) {
                int w = Math.min(4, (cal(e.ts).get(Calendar.DAY_OF_MONTH) - 1) / 7);
                weeks[w] += e.cents;
            }
            StringBuilder sb = new StringBuilder("Semana a semana, teu gasto foi assim:");
            for (int i = 0; i < 5; i++) {
                sb.append("\n- **Semana ").append(i + 1).append("** — ")
                  .append(money(weeks[i]));
            }
            return sb.toString();
        }
        if (key == PowerKey.TENDENCIA || key == PowerKey.ACELERACAO
                || key == PowerKey.COMPARAR_SEMANAS) {
            long thisWeek = 0, lastWeek = 0;
            long weekMs = 7L * 24 * 3600 * 1000;
            for (Entry e : flow(ctx, false, false)) {
                if (e.ts > ctx.now - weekMs && e.ts <= ctx.now) thisWeek += e.cents;
                else if (e.ts > ctx.now - 2 * weekMs && e.ts <= ctx.now - weekMs)
                    lastWeek += e.cents;
            }
            if (lastWeek == 0 && thisWeek == 0)
                return "Ainda não tenho duas semanas de gasto para comparar tendência.";
            long diff = thisWeek - lastWeek;
            String dir = diff > 0 ? "subindo" : diff < 0 ? "caindo" : "estável";
            return "Teu gasto está " + dir + ": " + money(thisWeek)
                    + " nos últimos 7 dias contra " + money(lastWeek)
                    + " nos 7 anteriores, diferença de " + money(Math.abs(diff)) + ".";
        }
        if (key == PowerKey.CONCENTRACAO) {
            if (out == 0) return "Ainda não há gasto neste mês.";
            Map<String, Long> m = groupSum(outMonth, 0);
            List<Map.Entry<String, Long>> sorted = sortedDesc(m);
            long top = sorted.get(0).getValue();
            return "**" + sorted.get(0).getKey() + "** concentra " + pct(top, out)
                    + " dos teus gastos do mês — " + money(top) + " de "
                    + money(out) + "." + rankingList(m, 3, out);
        }
        if (key == PowerKey.RECORRENTES || key == PowerKey.ASSINATURAS
                || key == PowerKey.ASSINATURAS_TOTAL) {
            Map<String, Integer> counts = groupCount(flow(ctx, false, false), 2);
            Map<String, Long> totals = groupSum(flow(ctx, false, false), 2);
            List<String> names = new ArrayList<String>();
            long total = 0;
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getValue() >= 2) {
                    names.add(e.getKey() + " (" + e.getValue() + "x, "
                            + money(totals.get(e.getKey())) + ")");
                    total += totals.get(e.getKey());
                }
            }
            if (names.isEmpty())
                return "Não detectei gasto repetido com a mesma descrição ainda. "
                        + "Quando algo se repetir, eu te mostro aqui.";
            Collections.sort(names);
            StringBuilder sb = new StringBuilder("Achei estes gastos se repetindo:");
            for (int i = 0; i < Math.min(6, names.size()); i++) {
                sb.append("\n- ").append(names.get(i));
            }
            return sb + "\n\nSomados no histórico, são " + money(total)
                    + ". *Assinatura de verdade eu confirmo contigo antes de chamar de assinatura.*";
        }
        if (key == PowerKey.GASTO_FORMIGA) {
            long total = 0; int n = 0;
            for (Entry e : outMonth) if (e.cents <= 2000) { total += e.cents; n++; }
            return "Teus gastos formiga, até R$ 20,00, foram " + n
                    + " neste mês e somaram " + money(total) + " ("
                    + pct(total, out) + " dos gastos).";
        }
        if (key == PowerKey.ANOMALIA || key == PowerKey.ALERTA_ALTO) {
            if (outMonth.size() < 4)
                return "Ainda tenho poucos gastos no mês para dizer o que foge do padrão.";
            List<Long> vals = new ArrayList<Long>();
            for (Entry e : outMonth) vals.add(e.cents);
            Collections.sort(vals);
            long median = vals.get(vals.size() / 2);
            long limit = Math.max(median * 3, 10000);
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (Entry e : outMonth) {
                if (e.cents >= limit && n < 4) {
                    if (n > 0) sb.append(", ");
                    sb.append(e.desc).append(" ").append(money(e.cents));
                    n++;
                }
            }
            if (n == 0)
                return "Nenhum gasto fora do padrão neste mês: nada passou de "
                        + money(limit) + ", que é três vezes tua mediana de "
                        + money(median) + ".";
            return "Fora do teu padrão neste mês eu achei: " + sb
                    + ". Tua mediana de gasto é " + money(median) + ".";
        }
        if (key == PowerKey.CAT_SUBIU || key == PowerKey.CAT_CAIU) {
            int cur = monthIndex(ctx.now);
            Map<String, Long> curMap = groupSum(outMonth, 0);
            Map<String, Long> prevMap = new HashMap<String, Long>();
            for (Entry e : flow(ctx, false, false)) {
                if (monthIndex(e.ts) == cur - 1) {
                    Long v = prevMap.get(e.cat);
                    prevMap.put(e.cat, (v == null ? 0 : v) + e.cents);
                }
            }
            if (prevMap.isEmpty())
                return "Ainda não tenho o mês passado para comparar categoria.";
            String best = null; long bestDiff = key == PowerKey.CAT_SUBIU ? Long.MIN_VALUE : Long.MAX_VALUE;
            List<String> cats = new ArrayList<String>(curMap.keySet());
            for (String c : prevMap.keySet()) if (!cats.contains(c)) cats.add(c);
            for (String c : cats) {
                long diff = (curMap.containsKey(c) ? curMap.get(c) : 0)
                        - (prevMap.containsKey(c) ? prevMap.get(c) : 0);
                if (key == PowerKey.CAT_SUBIU ? diff > bestDiff : diff < bestDiff) {
                    bestDiff = diff; best = c;
                }
            }
            return (key == PowerKey.CAT_SUBIU ? "A categoria que mais subiu foi "
                    : "A categoria que mais caiu foi ") + best + ", "
                    + (bestDiff >= 0 ? "+" : "-") + money(Math.abs(bestDiff))
                    + " contra o mês passado.";
        }
        if (key == PowerKey.TAXA_POUPANCA) {
            if (in == 0) return "Sem entrada neste mês eu não calculo taxa de poupança.";
            long left = in - out;
            return "Neste mês sobrou " + money(left) + " de " + money(in)
                    + " que entrou: tua taxa de poupança está em "
                    + pct(Math.max(0, left), in) + ".";
        }
        if (key == PowerKey.MESES_RESERVA || key == PowerKey.DIAS_SALDO
                || key == PowerKey.QUEIMA) {
            long avgDay = out / day;
            if (avgDay == 0) return "Sem gasto neste mês eu não estimo duração de saldo.";
            long balance = Math.max(0, ctx.accountsBalance);
            if (key == PowerKey.QUEIMA)
                return "Tua queima média é " + money(avgDay)
                        + " por dia neste mês. No ritmo, o mês fecha perto de "
                        + money(avgDay * dim) + " de gasto.";
            long days = balance / avgDay;
            if (key == PowerKey.DIAS_SALDO)
                return "Com saldo de " + money(balance) + " e gasto médio de "
                        + money(avgDay) + " por dia, teu dinheiro dura cerca de "
                        + days + " dias sem entrada nova.";
            return "Com saldo de " + money(balance) + " e gasto médio mensal perto de "
                    + money(avgDay * dim) + ", tua reserva cobre cerca de "
                    + (days / 30) + " meses e " + (days % 30) + " dias.";
        }
        if (key == PowerKey.PROJECAO_DETALHE || key == PowerKey.PROJECAO_3M
                || key == PowerKey.PROJECAO_ANO) {
            long avgDay = out / day;
            long projected = avgDay * dim;
            long left = in - projected;
            if (key == PowerKey.PROJECAO_DETALHE)
                return "No teu ritmo de " + money(avgDay) + " por dia, o mês "
                        + "fecha com gasto perto de " + money(projected) + ".\n\n"
                        + "Com as entradas de " + money(in) + " até aqui, isso dá "
                        + (left >= 0 ? "uma sobra de " + money(left)
                                     : "uma falta de " + money(-left)) + ".";
            List<Integer> months = monthsPresent(ctx);
            long avgLeft = 0;
            if (!months.isEmpty()) {
                long total = 0;
                for (int mi : months) total += monthTotal(ctx, mi, true) - monthTotal(ctx, mi, false);
                avgLeft = total / months.size();
            }
            int horizon = key == PowerKey.PROJECAO_3M ? 3 : 12;
            return "Pela tua sobra média de " + money(avgLeft) + " por mês, em "
                    + horizon + " meses tu acumularia cerca de "
                    + money(avgLeft * horizon) + ", se o ritmo se mantiver.";
        }
        if (key == PowerKey.CENARIO_CORTE || key == PowerKey.CENARIO_RENDA) {
            long value = BiboCalc.firstMoneyCents(question);
            if (value <= 0)
                return "Me passa o valor do cenário, tipo: se eu cortar R$ 200 por mês, quanto economizo?";
            if (key == PowerKey.CENARIO_CORTE)
                return "Cortando " + money(value) + " por mês, tu economiza "
                        + money(value * 6) + " em 6 meses e " + money(value * 12)
                        + " em um ano, sem contar rendimento.";
            return "Com " + money(value) + " a mais por mês, em um ano são "
                    + money(value * 12) + " entrando, e tua sobra mensal iria de "
                    + money(in - out) + " para " + money(in - out + value)
                    + " no ritmo deste mês.";
        }
        if (key == PowerKey.META_RITMO || key == PowerKey.META_TEMPO) {
            if (ctx.goals.isEmpty())
                return "Tu ainda não tem caixinha com meta. Cria uma que eu calculo o ritmo contigo.";
            StringBuilder sb = new StringBuilder();
            for (Goal g : ctx.goals) {
                long missing = Math.max(0, g.target - g.saved);
                if (sb.length() > 0) sb.append("\n");
                if (ctx.goals.size() > 1) sb.append("- ");
                if (missing == 0) {
                    sb.append(g.name).append(" já bateu a meta de ").append(money(g.target)).append(".");
                } else if (g.deadlineTs > ctx.now) {
                    long months = Math.max(1, (g.deadlineTs - ctx.now) / (30L * 24 * 3600 * 1000));
                    sb.append(g.name).append(": faltam ").append(money(missing))
                      .append(", guarda ").append(money(missing / months))
                      .append(" por mês por ").append(months).append(" meses.");
                } else {
                    long monthly = Math.max(0, in - out);
                    sb.append(g.name).append(": faltam ").append(money(missing));
                    if (monthly > 0)
                        sb.append(", no ritmo da sobra deste mês leva cerca de ")
                          .append(Math.max(1, (missing + monthly - 1) / monthly))
                          .append(" meses.");
                    else sb.append(", e neste mês não sobrou para acelerar.");
                }
            }
            return sb.toString();
        }
        if (key == PowerKey.ORCAMENTO_RESTANTE || key == PowerKey.ORCAMENTO_ESTOURADO
                || key == PowerKey.ORCAMENTO_RITMO) {
            if (ctx.budgets.isEmpty())
                return "Tu ainda não definiu orçamento por categoria. Em Perfil, Orçamentos, a gente cria o primeiro.";
            Map<String, Long> spent = groupSum(outMonth, 0);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Long> b : ctx.budgets.entrySet()) {
                long s = spent.containsKey(b.getKey()) ? spent.get(b.getKey()) : 0;
                long rest = b.getValue() - s;
                sb.append("\n- **").append(b.getKey()).append("** — ")
                  .append(rest >= 0 ? "restam " + money(rest)
                                    : "estourou " + money(-rest));
                if (key == PowerKey.ORCAMENTO_RITMO && s > 0) {
                    long projected = s / day * dim;
                    sb.append(projected > b.getValue() ? " e no ritmo estoura"
                            : " e no ritmo aguenta");
                }
            }
            return "Teus orçamentos neste mês estão assim:" + sb;
        }
        if (key == PowerKey.FIXOS_PCT || key == PowerKey.VARIAVEIS_PCT) {
            long fixedTotal = 0;
            for (Fixed f : ctx.fixed) fixedTotal += f.cents;
            if (key == PowerKey.FIXOS_PCT) {
                if (in == 0) return "Teus fixos somam " + money(fixedTotal)
                        + " por mês. Sem entrada neste mês eu não tiro o percentual.";
                return "Teus custos fixos somam " + money(fixedTotal)
                        + " por mês, " + pct(fixedTotal, in)
                        + " do que entrou neste mês.";
            }
            long fixedPaid = 0;
            for (Entry e : outMonth) if (e.kind == TxKind.FIXED) fixedPaid += e.cents;
            long variable = Math.max(0, out - fixedPaid);
            return "Do gasto do mês, " + money(variable) + " é variável ("
                    + pct(variable, out) + ") e " + money(fixedPaid)
                    + " é custo fixo pago.";
        }
        if (key == PowerKey.DIVIDA_TOTAL) {
            long debt = 0;
            for (Entry e : outMonth) {
                String c = AssistantBrain.normalize(e.cat + " " + e.desc);
                if (c.contains("divida") || c.contains("financiamento")
                        || c.contains("renegoci")) debt += e.cents;
            }
            return "De dívida e financiamento saiu " + money(debt)
                    + " neste mês. Parcelas futuras cadastradas somam "
                    + money(ctx.futureInstallments) + ".";
        }
        if (key == PowerKey.FATURAS_TOTAL)
            return "Somando os cartões, tua fatura atual está em "
                    + money(ctx.invoicesTotal) + ".";
        if (key == PowerKey.LIMITE_TOTAL)
            return "Teu limite disponível somado é " + money(ctx.limitAvailable)
                    + " de " + money(ctx.limitTotal) + " no total.";
        if (key == PowerKey.LIMITE_USO) {
            if (ctx.limitTotal <= 0) return "Tu ainda não cadastrou cartão com limite.";
            long used = ctx.limitTotal - ctx.limitAvailable;
            return "Tu está usando " + money(used) + " de " + money(ctx.limitTotal)
                    + " de limite, " + pct(used, ctx.limitTotal) + ".";
        }
        if (key == PowerKey.PARCELAS_FUTURAS)
            return "Tuas parcelas futuras cadastradas somam "
                    + money(ctx.futureInstallments) + ".";
        if (key == PowerKey.VENCIMENTOS || key == PowerKey.VENCIDAS
                || key == PowerKey.VENCE_HOJE || key == PowerKey.VENCE_SEMANA) {
            int today = dayOfMonth(ctx.now);
            StringBuilder sb = new StringBuilder();
            for (Fixed f : ctx.fixed) {
                boolean show;
                if (key == PowerKey.VENCIDAS) show = !f.paid && f.day < today;
                else if (key == PowerKey.VENCE_HOJE) show = !f.paid && f.day == today;
                else if (key == PowerKey.VENCE_SEMANA) show = !f.paid && f.day >= today && f.day <= today + 7;
                else show = !f.paid;
                if (show) {
                    sb.append("\n- **").append(f.name).append("** — ")
                      .append(money(f.cents)).append(", dia ").append(f.day);
                }
            }
            if (sb.length() == 0)
                return key == PowerKey.VENCIDAS ? "Nada vencido por aqui. Tudo em dia."
                        : "Nada vencendo nesse recorte. Eu fico de olho.";
            return "Olhei aqui e achei isto:" + sb;
        }
        if (key == PowerKey.SALDO_CONTAS)
            return "Somando tuas contas, o saldo está em "
                    + money(ctx.accountsBalance) + ".";
        if (key == PowerKey.TRANSFERENCIAS || key == PowerKey.SAQUES
                || key == PowerKey.PIX_SAIDA || key == PowerKey.PIX_ENTRADA
                || key == PowerKey.TAXAS || key == PowerKey.RENDIMENTOS
                || key == PowerKey.ESTORNOS) {
            long total = 0; int n = 0;
            for (Entry e : ctx.entries) {
                if (!sameMonth(e, ctx.now)) continue;
                String s = AssistantBrain.normalize(e.desc + " " + e.cat + " " + e.kind.key);
                boolean hit = false;
                if (key == PowerKey.TRANSFERENCIAS) hit = e.kind == TxKind.TRANSFER || s.contains("transferencia");
                else if (key == PowerKey.SAQUES) hit = s.contains("saque");
                else if (key == PowerKey.PIX_SAIDA) hit = !e.income && s.contains("pix");
                else if (key == PowerKey.PIX_ENTRADA) hit = e.income && s.contains("pix");
                else if (key == PowerKey.TAXAS) hit = !e.income && (s.contains("taxa") || s.contains("tarifa"));
                else if (key == PowerKey.RENDIMENTOS) hit = e.income && (s.contains("rendimento") || s.contains("juros"));
                else if (key == PowerKey.ESTORNOS) hit = s.contains("estorno") || s.contains("devoluc") || s.contains("reembolso");
                if (hit) { total += e.cents; n++; }
            }
            String what = key == PowerKey.TRANSFERENCIAS ? "em transferências"
                    : key == PowerKey.SAQUES ? "em saques"
                    : key == PowerKey.PIX_SAIDA ? "saindo no Pix"
                    : key == PowerKey.PIX_ENTRADA ? "entrando no Pix"
                    : key == PowerKey.TAXAS ? "em taxas"
                    : key == PowerKey.RENDIMENTOS ? "de rendimentos" : "em estornos";
            return "Neste mês foram " + money(total) + " " + what
                    + ", em " + n + (n == 1 ? " lançamento" : " lançamentos") + ".";
        }
        if (key == PowerKey.CAT_SEM_GASTO) {
            Map<String, Long> spent = groupSum(outMonth, 0);
            String[] known = {"Mercado","Transporte","Moradia","Contas","Lazer",
                    "Saúde","Educação","Beleza","Compras online","Streaming"};
            StringBuilder sb = new StringBuilder();
            for (String c : known) {
                boolean found = false;
                for (String k : spent.keySet())
                    if (AssistantBrain.normalize(k).equals(AssistantBrain.normalize(c))) found = true;
                if (!found) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(c);
                }
            }
            return sb.length() == 0 ? "Tu gastou em todas as categorias principais neste mês."
                    : "Sem gasto neste mês: " + sb + ".";
        }
        if (key == PowerKey.OUTROS_PCT || key == PowerKey.MELHORAR_CAT) {
            long others = 0;
            for (Entry e : outMonth)
                if (AssistantBrain.normalize(e.cat).startsWith("outr")) others += e.cents;
            String base = "Em Outros estão " + money(others) + ", "
                    + pct(others, out) + " dos gastos do mês.";
            if (key == PowerKey.OUTROS_PCT) return base;
            return base + " Para melhorar, toca nos maiores lançamentos de Outros "
                    + "e recategoriza ensinando o destinatário: eu aprendo e aplico "
                    + "nos próximos sem tu repetir o trabalho.";
        }
        if (key == PowerKey.DUPLICADOS) {
            Map<String, Integer> seen = new HashMap<String, Integer>();
            StringBuilder sb = new StringBuilder();
            for (Entry e : outMonth) {
                String k = AssistantBrain.normalize(e.desc) + "|" + e.cents;
                Integer c = seen.get(k);
                seen.put(k, c == null ? 1 : c + 1);
                if (c != null && c == 1 && sb.length() < 220) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(e.desc).append(" ").append(money(e.cents));
                }
            }
            return sb.length() == 0
                    ? "Não achei lançamento duplicado suspeito neste mês."
                    : "Suspeitos de duplicidade para tu conferir: " + sb + ".";
        }
        if (key == PowerKey.PESSOA_PCT || key == PowerKey.ENTRADA_PESSOA
                || key == PowerKey.SALDO_PESSOA) {
            Map<String, Long> outBy = groupSum(outMonth, 1);
            Map<String, Long> inBy = groupSum(inMonth, 1);
            StringBuilder sb = new StringBuilder();
            List<String> people = new ArrayList<String>(outBy.keySet());
            for (String p : inBy.keySet()) if (!people.contains(p)) people.add(p);
            for (String p : people) {
                long o = outBy.containsKey(p) ? outBy.get(p) : 0;
                long i = inBy.containsKey(p) ? inBy.get(p) : 0;
                if (sb.length() > 0) sb.append(", ");
                if (key == PowerKey.PESSOA_PCT)
                    sb.append(p).append(" ").append(money(o)).append(" (").append(pct(o, out)).append(")");
                else if (key == PowerKey.ENTRADA_PESSOA)
                    sb.append(p).append(" trouxe ").append(money(i));
                else
                    sb.append(p).append(" sobrou ").append(money(i - o));
            }
            return sb.length() == 0 ? "Ainda não tenho lançamento por pessoa neste mês."
                    : "Por pessoa neste mês: " + sb + ".";
        }
        if (key == PowerKey.COMPARAR_ANOS || key == PowerKey.MELHOR_MES
                || key == PowerKey.PIOR_MES) {
            List<Integer> months = monthsPresent(ctx);
            if (months.isEmpty()) return "Ainda não tenho histórico para comparar.";
            if (key == PowerKey.COMPARAR_ANOS) {
                int curYear = cal(ctx.now).get(Calendar.YEAR);
                long curOut = 0, prevOut = 0, curIn = 0, prevIn = 0;
                for (Entry e : flow(ctx, null, false)) {
                    int y = cal(e.ts).get(Calendar.YEAR);
                    if (y == curYear) { if (e.income) curIn += e.cents; else curOut += e.cents; }
                    if (y == curYear - 1) { if (e.income) prevIn += e.cents; else prevOut += e.cents; }
                }
                return "Este ano entrou " + money(curIn) + " e saiu " + money(curOut)
                        + "; no ano passado entrou " + money(prevIn)
                        + " e saiu " + money(prevOut) + ".";
            }
            int bestMonth = months.get(0); long bestLeft = Long.MIN_VALUE;
            int worstMonth = months.get(0); long worstLeft = Long.MAX_VALUE;
            for (int mi : months) {
                long left = monthTotal(ctx, mi, true) - monthTotal(ctx, mi, false);
                if (left > bestLeft) { bestLeft = left; bestMonth = mi; }
                if (left < worstLeft) { worstLeft = left; worstMonth = mi; }
            }
            int chosen = key == PowerKey.MELHOR_MES ? bestMonth : worstMonth;
            long left = key == PowerKey.MELHOR_MES ? bestLeft : worstLeft;
            return (key == PowerKey.MELHOR_MES ? "Teu melhor mês foi " : "Teu pior mês foi ")
                    + MONTHS[chosen % 12] + " de " + (chosen / 12)
                    + ", com sobra de " + money(left) + ".";
        }
        if (key == PowerKey.SEQUENCIA) {
            boolean[] spentDay = new boolean[32];
            for (Entry e : outMonth) spentDay[cal(e.ts).get(Calendar.DAY_OF_MONTH)] = true;
            int best = 0, run = 0;
            for (int d = 1; d <= day; d++) {
                if (!spentDay[d]) { run++; best = Math.max(best, run); }
                else run = 0;
            }
            return "Tua maior sequência sem gastar neste mês foi de " + best
                    + (best == 1 ? " dia" : " dias") + ".";
        }
        if (key == PowerKey.MEDIA_CATEGORIA || key == PowerKey.FREQ_CATEGORIA) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês.";
            Map<String, Long> totals = groupSum(outMonth, 0);
            Map<String, Integer> counts = groupCount(outMonth, 0);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Long> e : sortedDesc(totals)) {
                if (sb.length() > 0) sb.append(", ");
                int n = counts.get(e.getKey());
                sb.append(e.getKey()).append(" ");
                if (key == PowerKey.MEDIA_CATEGORIA)
                    sb.append(money(e.getValue() / Math.max(1, n))).append(" por gasto");
                else sb.append(n).append(n == 1 ? " vez" : " vezes");
                if (sb.length() > 260) break;
            }
            return (key == PowerKey.MEDIA_CATEGORIA ? "Média por categoria: "
                    : "Frequência por categoria: ") + sb + ".";
        }
        if (key == PowerKey.SAUDE_RESUMO || key == PowerKey.NOTA) {
            long left = in - out;
            int score = 50;
            if (in > 0) score += (int) Math.max(-30, Math.min(30, left * 60 / in));
            long others = 0;
            for (Entry e : outMonth)
                if (AssistantBrain.normalize(e.cat).startsWith("outr")) others += e.cents;
            if (out > 0 && others * 2 > out) score -= 10;
            if (ctx.accountsBalance > out && out > 0) score += 10;
            score = Math.max(0, Math.min(100, score));
            return "Do meu jeito de urso, tua nota do mês é **" + score
                    + " de 100**.\n\nEntrou " + money(in) + ", saiu "
                    + money(out) + " e sobrou " + money(left)
                    + ". O saldo em contas está em "
                    + money(ctx.accountsBalance) + ".";
        }
        if (key == PowerKey.PLANOS_RESUMO) {
            if (ctx.plans.isEmpty()) return "Tu ainda não me contou nenhum plano. Me fala um objetivo que eu guardo e acompanho contigo.";
            StringBuilder sb = new StringBuilder("Teus planos comigo: ");
            for (int i = 0; i < ctx.plans.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(ctx.plans.get(i));
            }
            return sb.append(".").toString();
        }
        if (key == PowerKey.PLANO_PERTO || key == PowerKey.PLANO_ATRASADO) {
            if (ctx.goals.isEmpty())
                return "Sem caixinha com meta eu não sei qual plano está mais perto. Cria uma que eu acompanho.";
            Goal best = null; long bestPct = key == PowerKey.PLANO_PERTO ? -1 : Long.MAX_VALUE;
            for (Goal g : ctx.goals) {
                long p = g.target > 0 ? g.saved * 100 / g.target : 0;
                if (key == PowerKey.PLANO_PERTO ? p > bestPct : p < bestPct) {
                    bestPct = p; best = g;
                }
            }
            return (key == PowerKey.PLANO_PERTO ? "O plano mais perto é "
                    : "O plano mais longe é ") + best.name + ", com "
                    + money(best.saved) + " de " + money(best.target)
                    + " (" + bestPct + "%).";
        }
        if (key == PowerKey.MEMORIA_QTD)
            return "Eu guardo " + ctx.memories
                    + (ctx.memories == 1 ? " memória tua" : " memórias tuas")
                    + " aqui no aparelho. Tu vê e apaga quando quiser em Perfil, Memória do assistente.";
        if (key == PowerKey.LEMBRETE_PROXIMO) {
            int today = dayOfMonth(ctx.now);
            Fixed next = null;
            for (Fixed f : ctx.fixed) {
                if (!f.paid && f.day >= today && (next == null || f.day < next.day)) next = f;
            }
            return next == null ? "Nenhum vencimento próximo no meu radar."
                    : "O próximo é " + next.name + ", " + money(next.cents)
                    + ", dia " + next.day + ". Eu te lembro.";
        }
        return null;
    }
}
