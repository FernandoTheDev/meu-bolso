package br.com.fernandothedev.exemplo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Raciocínio comparativo do assistente (1.0.1).
 *
 * Antes, "quem gastou menos?" caía no mesmo template de "quem gastou
 * mais?" e a resposta se repetia com um prefixo. Aqui a direção da
 * pergunta (mais/menos), a métrica (gasto/entrada) e a entidade citada
 * numa confirmação são interpretadas de verdade, e a resposta é composta
 * a partir dos números — focada no que foi perguntado, sem repetir o
 * bloco inteiro. Classe pura (sem Android) para ser testável no harness.
 */
public final class ComparativeBrain {

    public static final int MORE = 1;
    public static final int LESS = -1;
    public static final int NONE = 0;

    private ComparativeBrain() {
    }

    /** Um item comparável: nome + valor principal (centavos ou %). */
    public static final class Item {
        public final String name;
        public final long value;

        public Item(String name, long value) {
            this.name = name;
            this.value = value;
        }
    }

    static String money(long cents) {
        long abs = Math.abs(cents);
        String reais = String.format(Locale.US, "%,d", abs / 100).replace(',', '.');
        return (cents < 0 ? "-R$ " : "R$ ") + reais
                + String.format(Locale.US, ",%02d", abs % 100);
    }

    /**
     * Direção pedida na pergunta normalizada. "menos/menor/econômico/
     * barato/leve" é LESS; "mais/maior/pesa/caro" é MORE. Continuação
     * do tipo "e o contrário?" inverte a direção anterior.
     */
    public static int direction(String norm, int previous) {
        if (norm == null) return NONE;
        if (norm.contains("contrario") || norm.contains("oposto")
                || norm.contains("inverso") || norm.contains("outro lado")) {
            return previous == MORE ? LESS : previous == LESS ? MORE : NONE;
        }
        // normalize() tira o "s" final: "menos" vira "meno".
        if (norm.contains("mais longe") || norm.contains("mais distante")) return LESS;
        if (norm.contains("mais perto")) return MORE;
        boolean less = containsAny(norm, "menos", "meno", "menor", "economico", "economica",
                "barato", "barata", "leve", "pouco", "pouca", "minimo", "minima",
                "longe da meta", "mais longe", "mais distante");
        boolean more = containsAny(norm, "mais", "maior", "pesa", "pesando", "caro",
                "cara", "maximo", "maxima", "perto da meta", "mais perto");
        if (less && !more) return LESS;
        if (more && !less) return MORE;
        if (less && more) {
            // "quem gastou menos, não mais?" — vale o que vem primeiro
            return norm.indexOf("meno") >= 0
                    && (norm.indexOf("mais") < 0 || norm.indexOf("meno") < norm.indexOf("mais"))
                    ? LESS : MORE;
        }
        return NONE;
    }

    static boolean containsAny(String norm, String... words) {
        for (String w : words) if (norm.contains(w)) return true;
        return false;
    }

    /** Índice do item extremo na direção pedida (primeiro em caso de empate). */
    public static int extremeIndex(List<Item> items, int dir) {
        int best = -1;
        for (int i = 0; i < items.size(); i++) {
            if (best < 0
                    || (dir == LESS && items.get(i).value < items.get(best).value)
                    || (dir != LESS && items.get(i).value > items.get(best).value)) {
                best = i;
            }
        }
        return best;
    }

    static List<Item> sorted(List<Item> items, final int dir) {
        List<Item> copy = new ArrayList<Item>(items);
        Collections.sort(copy, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return dir == LESS
                        ? Long.compare(a.value, b.value)
                        : Long.compare(b.value, a.value);
            }
        });
        return copy;
    }

    /**
     * Quem gastou/trouxe mais ou menos, focado na pergunta: nomeia o
     * extremo, o valor, a diferença para o outro extremo e só então, se
     * houver mais gente, o restante em uma frase curta. A composição
     * varia com a direção, então "mais" e "menos" nunca saem iguais.
     */
    public static String personAnswer(List<String> names, long[] spent, long[] brought,
                                      boolean income, int dir) {
        List<Item> items = new ArrayList<Item>();
        for (int i = 0; i < names.size(); i++) {
            items.add(new Item(names.get(i), income ? brought[i] : spent[i]));
        }
        if (items.isEmpty()) return null;
        int win = extremeIndex(items, dir);
        int other = extremeIndex(items, dir == LESS ? MORE : LESS);
        Item w = items.get(win);
        Item o = items.get(other);
        String verb = income ? "trouxe" : "gastou";
        String adv = dir == LESS ? "menos" : "mais";
        if (w.value == o.value) {
            return "Empate: todo mundo " + verb + " " + money(w.value)
                    + " neste mês, ninguém " + verb + " " + adv + " que o outro.";
        }
        StringBuilder sb = new StringBuilder();
        if (dir == LESS) {
            sb.append("Quem ").append(verb).append(" menos foi ").append(w.name)
                    .append(", com ").append(money(w.value)).append(". ");
            sb.append(o.name).append(" ").append(verb).append(" ").append(money(o.value))
                    .append(" — diferença de ").append(money(o.value - w.value)).append(".");
            if (!income && w.value == 0) {
                sb.append(" Ou seja, ").append(w.name)
                        .append(" não gastou nada neste mês.");
            }
        } else {
            sb.append("Quem ").append(verb).append(" mais foi ").append(w.name)
                    .append(": ").append(money(w.value)).append(". ");
            sb.append("Na outra ponta, ").append(o.name).append(" ").append(verb)
                    .append(" ").append(money(o.value))
                    .append(", ").append(money(w.value - o.value)).append(" a menos.");
        }
        if (items.size() > 2) {
            sb.append(" No meio ficou ");
            boolean first = true;
            for (Item it : sorted(items, dir)) {
                if (it == w || it == o) continue;
                if (!first) sb.append(", ");
                first = false;
                sb.append(it.name).append(" (").append(money(it.value)).append(")");
            }
            sb.append(".");
        }
        return sb.toString();
    }

    /**
     * Confirmação com entidade: "Então a Rayssa gastou menos?" confirma
     * ou corrige com o dado certo, sem repetir o relatório inteiro.
     * Retorna null se a pessoa citada não estiver na lista.
     */
    public static String confirmPerson(List<String> names, long[] spent, long[] brought,
                                       boolean income, int dir, String citedNorm) {
        int cited = -1;
        for (int i = 0; i < names.size(); i++) {
            if (citedNorm != null
                    && citedNorm.contains(AssistantBrain.normalize(names.get(i)))) {
                cited = i;
                break;
            }
        }
        if (cited < 0) return null;
        List<Item> items = new ArrayList<Item>();
        for (int i = 0; i < names.size(); i++) {
            items.add(new Item(names.get(i), income ? brought[i] : spent[i]));
        }
        int win = extremeIndex(items, dir);
        int other = extremeIndex(items, dir == LESS ? MORE : LESS);
        Item c = items.get(cited);
        Item w = items.get(win);
        Item o = items.get(other);
        String verb = income ? "trouxe" : "gastou";
        String adv = dir == LESS ? "menos" : "mais";
        if (c.value == o.value && c.value == w.value) {
            return "Na verdade empatou: todo mundo " + verb + " " + money(c.value)
                    + " neste mês.";
        }
        if (cited == win) {
            Item rival = items.get(other);
            return "Isso, foi " + c.name + ": " + money(c.value) + " contra "
                    + money(rival.value) + " de " + rival.name + ".";
        }
        return "Não foi " + c.name + ", não. Quem " + verb + " " + adv + " foi "
                + w.name + ", com " + money(w.value) + "; " + c.name + " "
                + verb + " " + money(c.value) + ".";
    }

    /**
     * Ranking genérico focado (categoria, dia, mês, caixinha, conta):
     * nomeia o extremo na direção pedida e mostra o outro lado só como
     * contraste curto. {@code format} decide se o valor é dinheiro ou %.
     */
    public static String rankingAnswer(String subject, List<Item> items, int dir,
                                       boolean percent, String moreLabel, String lessLabel) {
        if (items == null || items.isEmpty()) return null;
        int win = extremeIndex(items, dir);
        int other = extremeIndex(items, dir == LESS ? MORE : LESS);
        Item w = items.get(win);
        Item o = items.get(other);
        String wv = percent ? w.value + "%" : money(w.value);
        String ov = percent ? o.value + "%" : money(o.value);
        if (w.value == o.value) {
            return subject + " está empatado em " + wv + " para todo mundo.";
        }
        if (dir == LESS) {
            return lessLabel + " é " + w.name + ", com " + wv + ". "
                    + "Na outra ponta, " + o.name + " marca " + ov + ".";
        }
        return moreLabel + " é " + w.name + ", com " + wv + ". "
                + "O menor valor é de " + o.name + ", " + ov + ".";
    }

    // ---------- perguntas de motivo (1.0.2) ----------
    // "Pq Fernando gastou mais?" era tratado como confirmação ("Isso,
    // foi Fernando") porque tinha nome + direção. Motivo pede causa nos
    // lançamentos, nunca confirmação. normalize(): pq -> porque,
    // por quê -> "por que", gastou -> gast.

    /** A pergunta pede o motivo/causa, e não uma confirmação? */
    public static boolean isWhy(String norm) {
        if (norm == null) return false;
        String n = " " + norm + " ";
        return n.contains(" porque ") || n.contains(" por que ")
                || n.contains(" o que fez ") || n.contains(" que fez ")
                || n.contains(" motivo") || n.contains(" razao");
    }

    static String pct(long part, long total) {
        if (total <= 0) return "0%";
        return Math.round(part * 100.0 / total) + "%";
    }

    static String topCatsText(List<Item> cats, long total, int max) {
        StringBuilder sb = new StringBuilder();
        int n = Math.min(max, cats.size());
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(i == n - 1 ? " e " : ", ");
            Item c = cats.get(i);
            sb.append(c.name).append(" ").append(money(c.value))
                    .append(" (").append(pct(c.value, total)).append(")");
        }
        return sb.toString();
    }

    /**
     * Por que a pessoa gastou mais/menos (ou tanto): categorias que
     * pesam para ela, maior gasto único, dias com gasto e o contraste
     * com a outra ponta. Se a premissa estiver errada (citou quem não
     * gastou mais), diz isso e explica quem realmente pesou.
     */
    public static String whyPerson(String name, long spent, List<Item> cats,
                                   String biggestDesc, long biggestCents,
                                   int txCount, int activeDays,
                                   String otherName, long otherSpent, int dir) {
        if (spent <= 0) {
            return "Porque " + name + " não tem gasto lançado neste mês: "
                    + money(0) + " contra " + money(otherSpent) + " de "
                    + otherName + ". Sem lançamento, não há causa para "
                    + "apontar além disso.";
        }
        StringBuilder sb = new StringBuilder();
        if (dir == LESS && otherSpent > spent) {
            sb.append(name).append(" gastou menos porque o total ")
                    .append("ficou em ").append(money(spent)).append(", contra ")
                    .append(money(otherSpent)).append(" de ").append(otherName)
                    .append(". ");
        } else {
            sb.append("O que pesou para ").append(name).append(" foi o ")
                    .append("total de ").append(money(spent)).append(" no mês");
            if (otherName != null && otherSpent != spent) {
                sb.append(", contra ").append(money(otherSpent)).append(" de ")
                        .append(otherName);
            }
            sb.append(". ");
        }
        if (cats != null && !cats.isEmpty()) {
            sb.append("Por categoria: ").append(topCatsText(cats, spent, 3))
                    .append(". ");
        }
        if (biggestCents > 0) {
            sb.append("O maior gasto único foi ")
                    .append(biggestDesc == null || biggestDesc.isEmpty()
                            ? "um lançamento" : "“" + biggestDesc + "”")
                    .append(", de ").append(money(biggestCents))
                    .append(" (").append(pct(biggestCents, spent))
                    .append(" do total). ");
        }
        if (txCount > 0) {
            sb.append("Foram ").append(txCount)
                    .append(txCount == 1 ? " lançamento" : " lançamentos");
            if (activeDays > 0) {
                sb.append(" em ").append(activeDays)
                        .append(activeDays == 1 ? " dia" : " dias");
            }
            sb.append(".");
        }
        return sb.toString().trim();
    }

    /** Por que a categoria pesa: tamanho, fatia do mês e maior lançamento. */
    public static String whyCategory(String cat, long catTotal, long monthTotal,
                                     int txCount, String biggestDesc,
                                     long biggestCents, String topPerson,
                                     long topPersonCents) {
        if (catTotal <= 0) {
            return "Nos lançamentos deste mês, " + cat + " está em "
                    + money(0) + " — não há gasto nessa categoria para "
                    + "explicar. Se você gastou e não lançou, é isso que falta.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(cat).append(" pesa porque soma ").append(money(catTotal))
                .append(", ").append(pct(catTotal, monthTotal))
                .append(" de tudo que saiu no mês (").append(money(monthTotal))
                .append("). ");
        if (txCount > 0) {
            sb.append("São ").append(txCount)
                    .append(txCount == 1 ? " lançamento" : " lançamentos")
                    .append(", média de ").append(money(catTotal / txCount))
                    .append(" cada. ");
        }
        if (biggestCents > 0) {
            sb.append("O maior foi ")
                    .append(biggestDesc == null || biggestDesc.isEmpty()
                            ? "um lançamento" : "“" + biggestDesc + "”")
                    .append(", ").append(money(biggestCents)).append(". ");
        }
        if (topPerson != null && topPersonCents > 0) {
            sb.append("Quem mais lançou em ").append(cat).append(" foi ")
                    .append(topPerson).append(" (").append(money(topPersonCents))
                    .append(").");
        }
        return sb.toString().trim();
    }

    /** Por que o mês foi caro: total, comparação com o mês anterior e causas. */
    public static String whyMonth(long monthOut, long prevMonthOut,
                                  List<Item> cats, String biggestDesc,
                                  long biggestCents) {
        if (monthOut <= 0) {
            return "Pelos lançamentos, este mês ainda não teve gasto: "
                    + money(0) + " de saída. Não há o que explicar além "
                    + "disso — se gastou e não lançou, lança que eu leio de novo.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Este mês saiu ").append(money(monthOut)).append(". ");
        if (prevMonthOut > 0) {
            long diff = monthOut - prevMonthOut;
            if (diff > 0) {
                sb.append("É ").append(money(diff)).append(" a mais que o mês ")
                        .append("passado (").append(money(prevMonthOut)).append("). ");
            } else if (diff < 0) {
                sb.append("Na verdade é ").append(money(-diff))
                        .append(" a menos que o mês passado (")
                        .append(money(prevMonthOut)).append(") — caro ele não ")
                        .append("está, comparado ao anterior. ");
            } else {
                sb.append("É o mesmo total do mês passado. ");
            }
        }
        if (cats != null && !cats.isEmpty()) {
            sb.append("O que puxou foi ").append(topCatsText(cats, monthOut, 3))
                    .append(". ");
        }
        if (biggestCents > 0) {
            sb.append("O maior gasto único foi ")
                    .append(biggestDesc == null || biggestDesc.isEmpty()
                            ? "um lançamento" : "“" + biggestDesc + "”")
                    .append(", de ").append(money(biggestCents)).append(".");
        }
        return sb.toString().trim();
    }

    /** Por que o saldo caiu: entradas x saídas do mês e o que mais pesou. */
    public static String whyBalance(long balance, long monthIn, long monthOut,
                                    long pendingFixed, List<Item> cats) {
        long net = monthIn - monthOut;
        StringBuilder sb = new StringBuilder();
        if (net >= 0) {
            sb.append("Pelos lançamentos deste mês, o saldo não caiu: ")
                    .append("entraram ").append(money(monthIn)).append(" e saíram ")
                    .append(money(monthOut)).append(", sobrando ")
                    .append(money(net)).append(". O saldo atual é ")
                    .append(money(balance)).append(". ");
            if (pendingFixed > 0) {
                sb.append("O que ainda pode apertar são os fixos pendentes: ")
                        .append(money(pendingFixed)).append(".");
            } else {
                sb.append("Se ele caiu, foi por ajuste ou lançamento de outro mês.");
            }
            return sb.toString().trim();
        }
        sb.append("Caiu porque neste mês saiu mais do que entrou: ")
                .append(money(monthOut)).append(" de gasto contra ")
                .append(money(monthIn)).append(" de entrada, diferença de ")
                .append(money(-net)).append(". Saldo atual: ")
                .append(money(balance)).append(". ");
        if (cats != null && !cats.isEmpty()) {
            sb.append("Onde mais pesou: ").append(topCatsText(cats, monthOut, 3))
                    .append(". ");
        }
        if (pendingFixed > 0) {
            sb.append("E ainda faltam ").append(money(pendingFixed))
                    .append(" de fixos pendentes.");
        }
        return sb.toString().trim();
    }

    /** Por que a caixinha está longe: guardado, alvo, falta e ritmo. */
    public static String whyBox(String name, long saved, long target,
                                int deposits, long lastDepositCents,
                                int monthsLeft) {
        if (target <= 0) {
            return "A caixinha " + name + " não tem alvo definido, então "
                    + "não dá para medir distância da meta. Tem "
                    + money(saved) + " guardado.";
        }
        long missing = Math.max(0, target - saved);
        if (missing == 0) {
            return "Ela não está longe, não: " + name + " já bateu o alvo de "
                    + money(target) + ", com " + money(saved) + " guardado.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(name).append(" está em ").append(pct(saved, target))
                .append(" porque tem ").append(money(saved)).append(" de ")
                .append(money(target)).append(" — faltam ")
                .append(money(missing)).append(". ");
        if (deposits <= 0) {
            sb.append("Ainda não houve depósito nela; sem guardar, ela não anda.");
        } else {
            sb.append("Foram ").append(deposits)
                    .append(deposits == 1 ? " depósito" : " depósitos");
            if (lastDepositCents > 0) {
                sb.append(", o último de ").append(money(lastDepositCents));
            }
            sb.append(". ");
            if (monthsLeft > 0) {
                sb.append("Para fechar no prazo, precisa guardar ")
                        .append(money((missing + monthsLeft - 1) / monthsLeft))
                        .append(" por mês nos próximos ")
                        .append(monthsLeft)
                        .append(monthsLeft == 1 ? " mês." : " meses.");
            } else {
                sb.append("No ritmo de guardar aos poucos, é o valor que falta "
                        + "que manda: quanto maior o depósito, mais rápido fecha.");
            }
        }
        return sb.toString().trim();
    }
}
