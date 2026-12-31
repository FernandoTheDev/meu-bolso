package br.com.fernandothedev.exemplo;

/** Testes da formatação de dinheiro (lógica pura, sem Android). */
public class MoneyTest {
    static int checks = 0;
    static int failures = 0;

    static void eq(String expected, String actual, String label) {
        checks++;
        if (!expected.equals(actual)) {
            failures++;
            System.out.println("FALHA " + label + ": esperado [" + expected
                    + "] obtido [" + actual + "]");
        }
    }

    public static void main(String[] args) {
        eq("R$ 0,00", Money.format(0), "zero neutro");
        eq("R$ 0,09", Money.format(9), "centavos");
        eq("R$ 1,23", Money.format(123), "saldo real");
        eq("R$ 2.981,75", Money.format(298175), "recebido dezembro");
        eq("R$ 2.346,15", Money.format(234615), "gasto dezembro");
        eq("-R$ 207,90", Money.format(-20790), "negativo");
        eq("R$ 1.000.000,00", Money.format(100000000L), "milhão");
        // Valor grande onde double / 100.0 perderia o centavo.
        eq("R$ 90.071.992.547.409,93", Money.format(9007199254740993L), "grande exato");
        eq("R$ 900", Money.compact(90000), "compacto inteiro");
        eq("R$ 1.234", Money.compact(123400), "compacto milhar");
        eq("R$ 90,50", Money.compact(9050), "compacto com centavos");
        eq("-R$ 90", Money.compact(-9000), "compacto negativo");
        System.out.println("Money: " + checks + " verificações, " + failures + " falhas");
        if (failures > 0) System.exit(1);
    }
}
