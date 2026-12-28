import br.com.fernandothedev.exemplo.AssistantBrain;

import java.io.FileInputStream;
import java.util.Arrays;
import java.util.List;

/** Casos de borda de entidades: valores/datas estranhos. */
public class EntityHarness {
    public static void main(String[] args) throws Exception {
        AssistantBrain brain = new AssistantBrain(new FileInputStream(args[0]));
        List<String> profiles = Arrays.asList("Fernando", "Maria");
        List<String> boxes = Arrays.asList("Viagem", "Moto");
        List<String> fixed = Arrays.asList("Aluguel", "Luz", "Internet");
        String[][] cases = {
            // frase, moneyCents esperado (-2 = qualquer), trecho esperado da data
            {"gastei 1.250,00 no mercado", "125000", ""},
            {"gastei R$ 99,90 de gasolina", "9990", ""},
            {"recebi 5 mil de freela", "500000", ""},
            {"quero juntar 2k pra moto", "200000", ""},
            {"guarda oitenta reais na caixinha", "8000", ""},
            {"mil e quinhentos caiu hoje", "150000", ""},
            {"gastei 37 conto no lazer", "3700", ""},
            {"posso gastar 0 reais", "-2", ""},
            {"viagem dia 20 de janeiro", "-2", "janeiro"},
            {"daqui a 6 meses quero viajar", "-2", "6 meses"},
            {"em dezembro vou pra Jamaica", "-2", "dezembro"},
            {"ano que vem compro a moto", "-2", "ano que vem"},
            {"paguei a luz dia 10", "-2", "dia 10"},
            {"quero viajar em 20/12/2027", "-2", "dezembro"},
            {"gastei 50 no mercado ontem", "5000", ""},
            {"recebi um milhao de reais", "100000000", ""},
        };
        int ok = 0;
        for (String[] c : cases) {
            AssistantBrain.Entities e = brain.extract(c[0], profiles, boxes, fixed);
            long expected = Long.parseLong(c[1]);
            boolean moneyOk = expected == -2 || e.moneyCents == expected;
            boolean dateOk = c[2].isEmpty()
                    || (e.dateLabel != null && e.dateLabel.contains(c[2]));
            if (moneyOk && dateOk) ok++;
            else System.out.printf("ERRO %-40s money=%d (esperado %d) date=%s%n",
                    c[0], e.moneyCents, expected, e.dateLabel);
        }
        System.out.printf("entidades: %d/%d%n", ok, cases.length);
    }
}
