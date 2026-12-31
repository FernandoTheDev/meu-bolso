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
        if (cents == Long.MIN_VALUE) cents = -Long.MAX_VALUE;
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

    /** Token monetário -> centavos em long, sem double nem overflow. */
    public static long parseTokenCents(String num) {
        try {
            String intPart;
            String fracPart = "";
            if (num.contains(",")) {
                int cut = num.lastIndexOf(',');
                intPart = num.substring(0, cut).replace(".", "");
                fracPart = num.substring(cut + 1);
            } else if (num.matches("\\d+\\.\\d{2}")) {
                int cut = num.indexOf('.');
                intPart = num.substring(0, cut);
                fracPart = num.substring(cut + 1);
            } else {
                intPart = num.replace(".", "");
            }
            if (intPart.length() > 13) return -1;
            long cents = Long.parseLong(intPart) * 100;
            if (fracPart.length() == 1) cents += (fracPart.charAt(0) - '0') * 10;
            else if (fracPart.length() >= 2) {
                cents += Long.parseLong(fracPart.substring(0, 2));
            }
            return cents;
        } catch (Exception e) {
            return -1;
        }
    }
}
