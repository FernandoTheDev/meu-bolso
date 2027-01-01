package br.com.fernandothedev.exemplo;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Verificador final de fatos do Bibo (1.9.0).
 *
 * Texto gerado nunca carrega fato novo: qualquer valor monetário ou
 * percentual num trecho gerado precisa existir no conjunto de fatos
 * autorizados (calculados pelo motor determinístico) ou o trecho é
 * descartado e vale a resposta determinística segura. Ausência de
 * dado não é zero, resultado do mês não é disponibilidade e simulação
 * não é movimentação — quem separa isso é o motor, não o gerador.
 */
public final class BiboFactCheck {
    private BiboFactCheck() { }

    private static final Pattern MONEY = Pattern.compile(
            "R\\$\\s*([0-9]{1,3}(?:\\.[0-9]{3})*(?:,[0-9]{2})?|[0-9]+(?:,[0-9]{2})?)");
    private static final Pattern PERCENT = Pattern.compile(
            "([0-9]+(?:,[0-9]+)?)\\s*%");
    private static final Pattern BARE_NUMBER = Pattern.compile(
            "(?<![0-9.,])([0-9]{2,})(?![0-9.,])");

    /** Converte "1.234,56" para centavos; -1 se não parsear. */
    public static long moneyToCents(String raw) {
        try {
            String s = raw.replace(".", "").replace(',', '.');
            double v = Double.parseDouble(s);
            return Math.round(v * 100.0);
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Verdadeiro se todo valor monetário/percentual do trecho gerado
     * está autorizado. Número solto grande também é fato e precisa de
     * autorização (em centavos ou como contagem autorizada).
     */
    public static boolean generatedTextIsGrounded(String generated,
                                                  Set<Long> allowedCents,
                                                  Set<Long> allowedCounts) {
        if (generated == null) return false;
        Set<Long> cents = allowedCents == null
                ? new HashSet<Long>() : allowedCents;
        Set<Long> counts = allowedCounts == null
                ? new HashSet<Long>() : allowedCounts;
        Matcher m = MONEY.matcher(generated);
        while (m.find()) {
            long c = moneyToCents(m.group(1));
            if (c < 0 || !cents.contains(c)) return false;
        }
        Matcher p = PERCENT.matcher(generated);
        while (p.find()) {
            long c = moneyToCents(p.group(1));
            // percentual autorizado entra como centésimos de por cento
            if (c < 0 || !counts.contains(c)) return false;
        }
        Matcher n = BARE_NUMBER.matcher(
                MONEY.matcher(generated).replaceAll(" "));
        while (n.find()) {
            long v;
            try {
                v = Long.parseLong(n.group(1));
            } catch (Exception e) {
                return false;
            }
            if (!counts.contains(v) && !cents.contains(v * 100))
                return false;
        }
        return true;
    }
}
