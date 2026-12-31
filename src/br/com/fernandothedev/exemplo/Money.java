package br.com.fernandothedev.exemplo;

/**
 * Formatação de dinheiro em centavos, sem Android e sem ponto flutuante.
 *
 * Antes cada tela formatava do seu jeito: MainActivity e CheckinReceiver
 * criavam um NumberFormat novo a cada chamada e dividiam por 100.0
 * (double perde centavo em valor grande), e ComparativeBrain tinha uma
 * terceira implementação. Aqui é uma só, inteira e testável.
 */
final class Money {

    private Money() { }

    /** "R$ 1.234,56"; negativo "-R$ 1.234,56"; zero "R$ 0,00". */
    static String format(long cents) {
        long abs = cents < 0 ? -cents : cents;
        StringBuilder sb = new StringBuilder(24);
        if (cents < 0) sb.append('-');
        sb.append("R$ ");
        appendGrouped(sb, abs / 100);
        sb.append(',');
        long cent = abs % 100;
        if (cent < 10) sb.append('0');
        sb.append(cent);
        return sb.toString();
    }

    /** Valor curto p/ linhas apertadas: sem centavos quando é real inteiro. */
    static String compact(long cents) {
        if (cents % 100 != 0) return format(cents);
        StringBuilder sb = new StringBuilder(20);
        if (cents < 0) sb.append('-');
        sb.append("R$ ");
        appendGrouped(sb, (cents < 0 ? -cents : cents) / 100);
        return sb.toString();
    }

    /** Inteiro com separador de milhar pt-BR: 1234567 -> "1.234.567". */
    private static void appendGrouped(StringBuilder sb, long value) {
        String digits = Long.toString(value);
        int n = digits.length();
        for (int i = 0; i < n; i++) {
            if (i > 0 && (n - i) % 3 == 0) sb.append('.');
            sb.append(digits.charAt(i));
        }
    }
}
