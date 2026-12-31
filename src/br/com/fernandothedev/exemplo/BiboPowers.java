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
        public String person = "";
        public String kind = "";
        public String account = "";
        public boolean countable = true;
        public Entry(boolean income, long cents, long ts, String desc,
                     String cat, String person, String kind, boolean countable) {
            this.income = income; this.cents = cents; this.ts = ts;
            this.desc = desc == null ? "" : desc;
            this.cat = cat == null ? "" : cat;
            this.person = person == null ? "" : person;
            this.kind = kind == null ? "" : kind;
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
    public static String genericFlow(String question) {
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
                || core.equals("o que entr")) return "in";
        if (core.equals("quanto saiu") || core.equals("quanto gast")
                || core.equals("gast") || core.equals("quanto foi de saida")
                || core.equals("quanto de saida")
                || core.equals("o que saiu")) return "out";
        if (core.equals("quanto sobr") || core.equals("quanto restou")
                || core.equals("sobr") || core.equals("o que sobr")) return "left";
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
    public static String answer(String key, Context ctx, String question) {
        if (key == null || ctx == null) return null;
        List<Entry> outMonth = flow(ctx, false, true);
        List<Entry> inMonth = flow(ctx, true, true);
        long out = sum(outMonth), in = sum(inMonth);
        int day = Math.max(1, dayOfMonth(ctx.now));
        int dim = daysInMonth(ctx.now);

        if (key.equals("fluxo_entrada")) {
            return "Neste mês entraram " + money(in) + ".";
        }
        if (key.equals("fluxo_saida")) {
            return "Neste mês saíram " + money(out) + ".";
        }
        if (key.equals("fluxo_sobra")) {
            long left = in - out;
            String head = left >= 0
                    ? "Sobraram " + money(left) + " neste mês"
                    : "Neste mês faltaram " + money(-left);
            return head + " — entraram " + money(in) + " e saíram "
                    + money(out) + ". Teu saldo em contas está em "
                    + money(ctx.accountsBalance) + ".";
        }
        if (key.equals("media_diaria")) {
            return "Tua média está em " + money(out / day)
                    + " de gasto por dia neste mês — " + money(out) + " em "
                    + day + (day == 1 ? " dia" : " dias") + ".";
        }
        if (key.equals("media_semanal")) {
            long weeks = Math.max(1, Math.round(day / 7.0));
            return "Tua média semanal de gasto neste mês está em "
                    + money(out / weeks) + " por semana, de um total de "
                    + money(out) + " até aqui.";
        }
        if (key.equals("media_mensal") || key.equals("renda_media")
                || key.equals("sobra_media")) {
            List<Integer> months = monthsPresent(ctx);
            if (months.isEmpty()) return "Ainda não tenho meses com lançamento para tirar média.";
            long total = 0;
            for (int mi : months) {
                long o = monthTotal(ctx, mi, false);
                long i = monthTotal(ctx, mi, true);
                total += key.equals("media_mensal") ? o
                        : key.equals("renda_media") ? i : (i - o);
            }
            String what = key.equals("media_mensal") ? "de gasto"
                    : key.equals("renda_media") ? "de entrada" : "de sobra";
            return "Nos " + months.size() + " meses que eu tenho aqui, tua média "
                    + what + " é " + money(total / months.size()) + " por mês.";
        }
        if (key.equals("mediana") || key.equals("ticket_medio")) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês para eu medir.";
            List<Long> vals = new ArrayList<Long>();
            for (Entry e : outMonth) vals.add(e.cents);
            Collections.sort(vals);
            long median = vals.size() % 2 == 1 ? vals.get(vals.size() / 2)
                    : (vals.get(vals.size() / 2 - 1) + vals.get(vals.size() / 2)) / 2;
            if (key.equals("mediana"))
                return "A mediana dos teus gastos do mês é " + money(median)
                        + ": metade das compras fica abaixo disso e metade acima. "
                        + "A média é " + money(out / Math.max(1, outMonth.size())) + ".";
            return "Teu ticket médio neste mês é "
                    + money(out / Math.max(1, outMonth.size())) + " por gasto, em "
                    + outMonth.size() + " lançamentos que somam " + money(out) + ".";
        }
        if (key.equals("qtd_lancamentos") || key.equals("qtd_gastos")
                || key.equals("qtd_entradas")) {
            int n = key.equals("qtd_lancamentos") ? outMonth.size() + inMonth.size()
                    : key.equals("qtd_gastos") ? outMonth.size() : inMonth.size();
            String what = key.equals("qtd_lancamentos") ? "lançamentos no fluxo"
                    : key.equals("qtd_gastos") ? "gastos" : "entradas";
            return "Contei aqui: " + n + " " + what + " neste mês.";
        }
        if (key.equals("maior_entrada") || key.equals("menor_gasto")
                || key.equals("menor_entrada")) {
            List<Entry> list = key.equals("menor_gasto") ? outMonth : inMonth;
            if (list.isEmpty()) return "Ainda não há lançamento desse tipo neste mês.";
            Entry best = list.get(0);
            for (Entry e : list) {
                if (key.equals("maior_entrada") ? e.cents > best.cents
                        : e.cents < best.cents) best = e;
            }
            String what = key.equals("maior_entrada") ? "Tua maior entrada"
                    : key.equals("menor_gasto") ? "Teu menor gasto" : "Tua menor entrada";
            return what + " do mês foi " + best.desc + ", " + money(best.cents)
                    + ", em " + dateLabel(best.ts) + ".";
        }
        if (key.equals("desc_frequente") || key.equals("cat_frequente")) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês.";
            Map<String, Integer> counts = groupCount(outMonth, key.equals("cat_frequente") ? 0 : 2);
            String best = null; int bestN = -1;
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getValue() > bestN) { bestN = e.getValue(); best = e.getKey(); }
            }
            return (key.equals("cat_frequente") ? "A categoria que tu mais usa é "
                    : "Onde tu mais compra é ") + best + ", " + bestN
                    + (bestN == 1 ? " vez" : " vezes") + " neste mês.";
        }
        if (key.equals("desc_maior_total") || key.equals("fonte_renda")) {
            List<Entry> list = key.equals("fonte_renda") ? inMonth : outMonth;
            if (list.isEmpty()) return "Ainda não há lançamento desse tipo neste mês.";
            Map<String, Long> m = groupSum(list, 2);
            List<Map.Entry<String, Long>> sorted = sortedDesc(m);
            long total = sum(list);
            return (key.equals("fonte_renda") ? "Tua principal fonte de entrada é **"
                    : "Para quem tu mais pagou foi **") + sorted.get(0).getKey()
                    + "**, com " + money(sorted.get(0).getValue()) + " ("
                    + pct(sorted.get(0).getValue(), total) + " do total)."
                    + rankingList(m, 3, total);
        }
        if (key.equals("dia_maior") || key.equals("dia_menor")) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês.";
            Map<Integer, Long> byDay = new HashMap<Integer, Long>();
            for (Entry e : outMonth) {
                int d = cal(e.ts).get(Calendar.DAY_OF_MONTH);
                Long v = byDay.get(d);
                byDay.put(d, (v == null ? 0 : v) + e.cents);
            }
            int bestDay = -1; long bestVal = key.equals("dia_maior") ? -1 : Long.MAX_VALUE;
            for (Map.Entry<Integer, Long> e : byDay.entrySet()) {
                if (key.equals("dia_maior") ? e.getValue() > bestVal
                        : e.getValue() < bestVal) {
                    bestVal = e.getValue(); bestDay = e.getKey();
                }
            }
            return (key.equals("dia_maior") ? "Teu dia mais caro do mês foi dia "
                    : "Teu dia mais barato com gasto foi dia ") + bestDay
                    + ", com " + money(bestVal) + ".";
        }
        if (key.equals("fim_semana") || key.equals("dia_util")) {
            long total = 0; int days = 0;
            boolean[] seen = new boolean[32];
            for (Entry e : outMonth) {
                int dow = cal(e.ts).get(Calendar.DAY_OF_WEEK);
                boolean weekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;
                if (weekend == key.equals("fim_semana")) {
                    total += e.cents;
                    int d = cal(e.ts).get(Calendar.DAY_OF_MONTH);
                    if (!seen[d]) { seen[d] = true; days++; }
                }
            }
            String what = key.equals("fim_semana") ? "fim de semana" : "dia útil";
            if (days == 0) return "Ainda não tenho gasto de " + what + " neste mês.";
            return "Em " + what + " tu gastou " + money(total) + " neste mês, média de "
                    + money(total / days) + " por dia com gasto.";
        }
        if (key.equals("semanas_mes")) {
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
        if (key.equals("tendencia") || key.equals("aceleracao")
                || key.equals("comparar_semanas")) {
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
        if (key.equals("concentracao")) {
            if (out == 0) return "Ainda não há gasto neste mês.";
            Map<String, Long> m = groupSum(outMonth, 0);
            List<Map.Entry<String, Long>> sorted = sortedDesc(m);
            long top = sorted.get(0).getValue();
            return "**" + sorted.get(0).getKey() + "** concentra " + pct(top, out)
                    + " dos teus gastos do mês — " + money(top) + " de "
                    + money(out) + "." + rankingList(m, 3, out);
        }
        if (key.equals("recorrentes") || key.equals("assinaturas")
                || key.equals("assinaturas_total")) {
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
        if (key.equals("gasto_formiga")) {
            long total = 0; int n = 0;
            for (Entry e : outMonth) if (e.cents <= 2000) { total += e.cents; n++; }
            return "Teus gastos formiga, até R$ 20,00, foram " + n
                    + " neste mês e somaram " + money(total) + " ("
                    + pct(total, out) + " dos gastos).";
        }
        if (key.equals("anomalia") || key.equals("alerta_alto")) {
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
        if (key.equals("cat_subiu") || key.equals("cat_caiu")) {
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
            String best = null; long bestDiff = key.equals("cat_subiu") ? Long.MIN_VALUE : Long.MAX_VALUE;
            List<String> cats = new ArrayList<String>(curMap.keySet());
            for (String c : prevMap.keySet()) if (!cats.contains(c)) cats.add(c);
            for (String c : cats) {
                long diff = (curMap.containsKey(c) ? curMap.get(c) : 0)
                        - (prevMap.containsKey(c) ? prevMap.get(c) : 0);
                if (key.equals("cat_subiu") ? diff > bestDiff : diff < bestDiff) {
                    bestDiff = diff; best = c;
                }
            }
            return (key.equals("cat_subiu") ? "A categoria que mais subiu foi "
                    : "A categoria que mais caiu foi ") + best + ", "
                    + (bestDiff >= 0 ? "+" : "-") + money(Math.abs(bestDiff))
                    + " contra o mês passado.";
        }
        if (key.equals("taxa_poupanca")) {
            if (in == 0) return "Sem entrada neste mês eu não calculo taxa de poupança.";
            long left = in - out;
            return "Neste mês sobrou " + money(left) + " de " + money(in)
                    + " que entrou: tua taxa de poupança está em "
                    + pct(Math.max(0, left), in) + ".";
        }
        if (key.equals("meses_reserva") || key.equals("dias_saldo")
                || key.equals("queima")) {
            long avgDay = out / day;
            if (avgDay == 0) return "Sem gasto neste mês eu não estimo duração de saldo.";
            long balance = Math.max(0, ctx.accountsBalance);
            if (key.equals("queima"))
                return "Tua queima média é " + money(avgDay)
                        + " por dia neste mês. No ritmo, o mês fecha perto de "
                        + money(avgDay * dim) + " de gasto.";
            long days = balance / avgDay;
            if (key.equals("dias_saldo"))
                return "Com saldo de " + money(balance) + " e gasto médio de "
                        + money(avgDay) + " por dia, teu dinheiro dura cerca de "
                        + days + " dias sem entrada nova.";
            return "Com saldo de " + money(balance) + " e gasto médio mensal perto de "
                    + money(avgDay * dim) + ", tua reserva cobre cerca de "
                    + (days / 30) + " meses e " + (days % 30) + " dias.";
        }
        if (key.equals("projecao_detalhe") || key.equals("projecao_3m")
                || key.equals("projecao_ano")) {
            long avgDay = out / day;
            long projected = avgDay * dim;
            long left = in - projected;
            if (key.equals("projecao_detalhe"))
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
            int horizon = key.equals("projecao_3m") ? 3 : 12;
            return "Pela tua sobra média de " + money(avgLeft) + " por mês, em "
                    + horizon + " meses tu acumularia cerca de "
                    + money(avgLeft * horizon) + ", se o ritmo se mantiver.";
        }
        if (key.equals("cenario_corte") || key.equals("cenario_renda")) {
            long value = BiboCalc.firstMoneyCents(question);
            if (value <= 0)
                return "Me passa o valor do cenário, tipo: se eu cortar R$ 200 por mês, quanto economizo?";
            if (key.equals("cenario_corte"))
                return "Cortando " + money(value) + " por mês, tu economiza "
                        + money(value * 6) + " em 6 meses e " + money(value * 12)
                        + " em um ano, sem contar rendimento.";
            return "Com " + money(value) + " a mais por mês, em um ano são "
                    + money(value * 12) + " entrando, e tua sobra mensal iria de "
                    + money(in - out) + " para " + money(in - out + value)
                    + " no ritmo deste mês.";
        }
        if (key.equals("meta_ritmo") || key.equals("meta_tempo")) {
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
        if (key.equals("orcamento_restante") || key.equals("orcamento_estourado")
                || key.equals("orcamento_ritmo")) {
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
                if (key.equals("orcamento_ritmo") && s > 0) {
                    long projected = s / day * dim;
                    sb.append(projected > b.getValue() ? " e no ritmo estoura"
                            : " e no ritmo aguenta");
                }
            }
            return "Teus orçamentos neste mês estão assim:" + sb;
        }
        if (key.equals("fixos_pct") || key.equals("variaveis_pct")) {
            long fixedTotal = 0;
            for (Fixed f : ctx.fixed) fixedTotal += f.cents;
            if (key.equals("fixos_pct")) {
                if (in == 0) return "Teus fixos somam " + money(fixedTotal)
                        + " por mês. Sem entrada neste mês eu não tiro o percentual.";
                return "Teus custos fixos somam " + money(fixedTotal)
                        + " por mês, " + pct(fixedTotal, in)
                        + " do que entrou neste mês.";
            }
            long fixedPaid = 0;
            for (Entry e : outMonth) if ("fixed".equals(e.kind)) fixedPaid += e.cents;
            long variable = Math.max(0, out - fixedPaid);
            return "Do gasto do mês, " + money(variable) + " é variável ("
                    + pct(variable, out) + ") e " + money(fixedPaid)
                    + " é custo fixo pago.";
        }
        if (key.equals("divida_total")) {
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
        if (key.equals("faturas_total"))
            return "Somando os cartões, tua fatura atual está em "
                    + money(ctx.invoicesTotal) + ".";
        if (key.equals("limite_total"))
            return "Teu limite disponível somado é " + money(ctx.limitAvailable)
                    + " de " + money(ctx.limitTotal) + " no total.";
        if (key.equals("limite_uso")) {
            if (ctx.limitTotal <= 0) return "Tu ainda não cadastrou cartão com limite.";
            long used = ctx.limitTotal - ctx.limitAvailable;
            return "Tu está usando " + money(used) + " de " + money(ctx.limitTotal)
                    + " de limite, " + pct(used, ctx.limitTotal) + ".";
        }
        if (key.equals("parcelas_futuras"))
            return "Tuas parcelas futuras cadastradas somam "
                    + money(ctx.futureInstallments) + ".";
        if (key.equals("vencimentos") || key.equals("vencidas")
                || key.equals("vence_hoje") || key.equals("vence_semana")) {
            int today = dayOfMonth(ctx.now);
            StringBuilder sb = new StringBuilder();
            for (Fixed f : ctx.fixed) {
                boolean show;
                if (key.equals("vencidas")) show = !f.paid && f.day < today;
                else if (key.equals("vence_hoje")) show = !f.paid && f.day == today;
                else if (key.equals("vence_semana")) show = !f.paid && f.day >= today && f.day <= today + 7;
                else show = !f.paid;
                if (show) {
                    sb.append("\n- **").append(f.name).append("** — ")
                      .append(money(f.cents)).append(", dia ").append(f.day);
                }
            }
            if (sb.length() == 0)
                return key.equals("vencidas") ? "Nada vencido por aqui. Tudo em dia."
                        : "Nada vencendo nesse recorte. Eu fico de olho.";
            return "Olhei aqui e achei isto:" + sb;
        }
        if (key.equals("saldo_contas"))
            return "Somando tuas contas, o saldo está em "
                    + money(ctx.accountsBalance) + ".";
        if (key.equals("transferencias") || key.equals("saques")
                || key.equals("pix_saida") || key.equals("pix_entrada")
                || key.equals("taxas") || key.equals("rendimentos")
                || key.equals("estornos")) {
            long total = 0; int n = 0;
            for (Entry e : ctx.entries) {
                if (!sameMonth(e, ctx.now)) continue;
                String s = AssistantBrain.normalize(e.desc + " " + e.cat + " " + e.kind);
                boolean hit = false;
                if (key.equals("transferencias")) hit = "transfer".equals(e.kind) || s.contains("transferencia");
                else if (key.equals("saques")) hit = s.contains("saque");
                else if (key.equals("pix_saida")) hit = !e.income && s.contains("pix");
                else if (key.equals("pix_entrada")) hit = e.income && s.contains("pix");
                else if (key.equals("taxas")) hit = !e.income && (s.contains("taxa") || s.contains("tarifa"));
                else if (key.equals("rendimentos")) hit = e.income && (s.contains("rendimento") || s.contains("juros"));
                else if (key.equals("estornos")) hit = s.contains("estorno") || s.contains("devoluc") || s.contains("reembolso");
                if (hit) { total += e.cents; n++; }
            }
            String what = key.equals("transferencias") ? "em transferências"
                    : key.equals("saques") ? "em saques"
                    : key.equals("pix_saida") ? "saindo no Pix"
                    : key.equals("pix_entrada") ? "entrando no Pix"
                    : key.equals("taxas") ? "em taxas"
                    : key.equals("rendimentos") ? "de rendimentos" : "em estornos";
            return "Neste mês foram " + money(total) + " " + what
                    + ", em " + n + (n == 1 ? " lançamento" : " lançamentos") + ".";
        }
        if (key.equals("cat_sem_gasto")) {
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
        if (key.equals("outros_pct") || key.equals("melhorar_cat")) {
            long others = 0;
            for (Entry e : outMonth)
                if (AssistantBrain.normalize(e.cat).startsWith("outr")) others += e.cents;
            String base = "Em Outros estão " + money(others) + ", "
                    + pct(others, out) + " dos gastos do mês.";
            if (key.equals("outros_pct")) return base;
            return base + " Para melhorar, toca nos maiores lançamentos de Outros "
                    + "e recategoriza ensinando o destinatário: eu aprendo e aplico "
                    + "nos próximos sem tu repetir o trabalho.";
        }
        if (key.equals("duplicados")) {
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
        if (key.equals("pessoa_pct") || key.equals("entrada_pessoa")
                || key.equals("saldo_pessoa")) {
            Map<String, Long> outBy = groupSum(outMonth, 1);
            Map<String, Long> inBy = groupSum(inMonth, 1);
            StringBuilder sb = new StringBuilder();
            List<String> people = new ArrayList<String>(outBy.keySet());
            for (String p : inBy.keySet()) if (!people.contains(p)) people.add(p);
            for (String p : people) {
                long o = outBy.containsKey(p) ? outBy.get(p) : 0;
                long i = inBy.containsKey(p) ? inBy.get(p) : 0;
                if (sb.length() > 0) sb.append(", ");
                if (key.equals("pessoa_pct"))
                    sb.append(p).append(" ").append(money(o)).append(" (").append(pct(o, out)).append(")");
                else if (key.equals("entrada_pessoa"))
                    sb.append(p).append(" trouxe ").append(money(i));
                else
                    sb.append(p).append(" sobrou ").append(money(i - o));
            }
            return sb.length() == 0 ? "Ainda não tenho lançamento por pessoa neste mês."
                    : "Por pessoa neste mês: " + sb + ".";
        }
        if (key.equals("comparar_anos") || key.equals("melhor_mes")
                || key.equals("pior_mes")) {
            List<Integer> months = monthsPresent(ctx);
            if (months.isEmpty()) return "Ainda não tenho histórico para comparar.";
            if (key.equals("comparar_anos")) {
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
            int chosen = key.equals("melhor_mes") ? bestMonth : worstMonth;
            long left = key.equals("melhor_mes") ? bestLeft : worstLeft;
            return (key.equals("melhor_mes") ? "Teu melhor mês foi " : "Teu pior mês foi ")
                    + MONTHS[chosen % 12] + " de " + (chosen / 12)
                    + ", com sobra de " + money(left) + ".";
        }
        if (key.equals("sequencia")) {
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
        if (key.equals("media_categoria") || key.equals("freq_categoria")) {
            if (outMonth.isEmpty()) return "Ainda não há gasto neste mês.";
            Map<String, Long> totals = groupSum(outMonth, 0);
            Map<String, Integer> counts = groupCount(outMonth, 0);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Long> e : sortedDesc(totals)) {
                if (sb.length() > 0) sb.append(", ");
                int n = counts.get(e.getKey());
                sb.append(e.getKey()).append(" ");
                if (key.equals("media_categoria"))
                    sb.append(money(e.getValue() / Math.max(1, n))).append(" por gasto");
                else sb.append(n).append(n == 1 ? " vez" : " vezes");
                if (sb.length() > 260) break;
            }
            return (key.equals("media_categoria") ? "Média por categoria: "
                    : "Frequência por categoria: ") + sb + ".";
        }
        if (key.equals("saude_resumo") || key.equals("nota")) {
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
        if (key.equals("planos_resumo")) {
            if (ctx.plans.isEmpty()) return "Tu ainda não me contou nenhum plano. Me fala um objetivo que eu guardo e acompanho contigo.";
            StringBuilder sb = new StringBuilder("Teus planos comigo: ");
            for (int i = 0; i < ctx.plans.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(ctx.plans.get(i));
            }
            return sb.append(".").toString();
        }
        if (key.equals("plano_perto") || key.equals("plano_atrasado")) {
            if (ctx.goals.isEmpty())
                return "Sem caixinha com meta eu não sei qual plano está mais perto. Cria uma que eu acompanho.";
            Goal best = null; long bestPct = key.equals("plano_perto") ? -1 : Long.MAX_VALUE;
            for (Goal g : ctx.goals) {
                long p = g.target > 0 ? g.saved * 100 / g.target : 0;
                if (key.equals("plano_perto") ? p > bestPct : p < bestPct) {
                    bestPct = p; best = g;
                }
            }
            return (key.equals("plano_perto") ? "O plano mais perto é "
                    : "O plano mais longe é ") + best.name + ", com "
                    + money(best.saved) + " de " + money(best.target)
                    + " (" + bestPct + "%).";
        }
        if (key.equals("memoria_qtd"))
            return "Eu guardo " + ctx.memories
                    + (ctx.memories == 1 ? " memória tua" : " memórias tuas")
                    + " aqui no aparelho. Tu vê e apaga quando quiser em Perfil, Memória do assistente.";
        if (key.equals("lembrete_proximo")) {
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
