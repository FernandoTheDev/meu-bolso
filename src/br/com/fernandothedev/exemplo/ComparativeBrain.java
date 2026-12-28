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
}
