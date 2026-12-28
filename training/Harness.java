import br.com.fernandothedev.exemplo.AssistantBrain;
import br.com.fernandothedev.exemplo.GenerativeBrain;

import java.io.FileInputStream;
import java.util.Arrays;
import java.util.List;

/**
 * Harness de verificação (fora do app): carrega o asset do disco pelo
 * construtor InputStream, classifica a bateria manual + fluxo Jamaica,
 * confere extração de entidades e mede tempo de carga/classificação.
 *
 * Uso: javac -cp android.jar -d /tmp/bolso-test \
 *        src/br/com/fernandothedev/exemplo/AssistantBrain.java training/Harness.java
 *      java -cp /tmp/bolso-test Harness assets/model/bolso_model.bin
 */
public class Harness {
    static final String[][] MANUAL = {
            {"oi", "saudacao"},
            {"oi bolso", "saudacao"},
            {"bom dia", "saudacao"},
            {"e ai, tudo bem?", "saudacao"},
            {"como você tá?", "como_esta"},
            {"valeu demais, ajudou muito", "agradecimento"},
            {"tchau, até amanhã", "despedida"},
            {"quem é você afinal?", "quem_e_voce"},
            {"esse app tá sensacional, parabéns", "elogio"},
            {"tô gastando demais esse mês, socorro", "frustracao"},
            {"me motiva a continuar guardando, tô quase desistindo", "motivacao"},
            {"conta uma piada de dinheiro aí", "piada"},
            {"tô perdido nas minhas contas, me ajuda", "perdido"},
            {"sim, pode continuar", "confirmacao"},
            {"não, deixa pra lá", "negacao"},
            {"quanto eu tenho de saldo hoje?", "saldo"},
            {"quanto gastei esse mês no total?", "gastos_total"},
            {"e ontem, quanto foi de gasto?", "gastos_total"},
            {"quanto saiu com mercado essa semana?", "gastos_categoria"},
            {"quanto a Maria gastou esse mês?", "gastos_pessoa"},
            {"quanto entrou de freela esse mês?", "entradas"},
            {"qual foi meu maior gasto do mês?", "maior_gasto"},
            {"gastei mais esse mês ou no passado?", "comparar_meses"},
            {"quem gastou mais aqui em casa?", "comparar_pessoas"},
            {"gasto mais com mercado ou com lazer?", "comparar_categorias"},
            {"como tá minha meta de economia?", "meta"},
            {"quanto já juntei na caixinha da viagem?", "caixinha_status"},
            {"guardando 300 por mês, em quanto tempo junto 5 mil?", "caixinha_simulacao"},
            {"meus custos fixos somam quanto?", "fixos_status"},
            {"o que ainda falta pagar esse mês?", "fixos_vencimento"},
            {"posso gastar 200 reais hoje sem apertar?", "posso_gastar"},
            {"me faz um resumo do mês", "resumo"},
            {"onde eu posso economizar?", "economizar"},
            {"vou fechar o mês no positivo?", "projecao"},
            {"gasto quanto por dia em média?", "media"},
            {"me mostra os últimos lançamentos", "ultimos"},
            {"o que você sabe fazer?", "ajuda"},
            {"o que é custo fixo?", "conceito_fixo"},
            {"pra que serve a caixinha?", "conceito_caixinha"},
            {"como eu lanço um gasto?", "ajuda_lancar"},
            {"como uso o app com minha namorada?", "ajuda_perfil"},
            {"como ativo o modo escuro?", "ajuda_tema"},
            {"gastei 80 de gasolina ontem", "acao_gasto"},
            {"recebi 600 de freela hoje", "acao_entrada"},
            {"paguei o aluguel hoje cedo", "acao_pagar_fixo"},
            {"guarda 100 na caixinha viagem pra mim", "acao_guardar"},
            {"qual dia da semana eu mais gasto?", "dia_semana"},
            {"qual foi meu mês mais caro?", "mes_mais_caro"},
            {"quantos dias estou sem gastar?", "dias_sem_gastar"},
            {"qual o melhor dia pra fazer mercado?", "melhor_dia_compras"},
            {"qual semana do mês eu gasto mais?", "semana_gasto"},
            {"não, foi mês passado", "correcao"},
            {"na verdade foi em lazer, não mercado", "correcao"},
            {"quero muito viajar pra Jamaica em dezembro, me ajuda a planejar?", "plano_viagem"},
            {"quanto preciso juntar pra ir pra Jamaica?", "plano_viagem"},
            {"lembra que minha viagem pra Jamaica é em dezembro", "memoria_salvar"},
            {"quando é minha viagem mesmo?", "memoria_consultar"},
            {"o que você lembra de mim?", "memoria_listar"},
            {"muda a data da viagem pra janeiro, por favor", "memoria_editar"},
            {"continua meu plano da viagem de onde paramos", "planejamento_retomar"},
            {"me lembra de guardar 300 todo dia 5", "lembrete_config"},
            {"esquece a viagem pra Jamaica, não vou mais", "memoria_esquecer"},
            {"meu nome é Fernando e moro em Linhares", "fato_pessoal"},
            {"quero comprar uma moto ano que vem", "plano_compra"},
            {"tô juntando pra trocar de celular", "plano_compra"},
            {"quero fazer uma festa de aniversário em agosto", "plano_evento"},
            {"meu sonho é abrir meu próprio negócio", "plano_sonho"},
            {"daqui a três meses quero viajar pra praia", "plano_viagem"},
            {"anota aí: recebo salário dia 5", "memoria_salvar"},
            {"qual o nome da minha namorada mesmo?", "memoria_consultar"},
            {"cria um lembrete pra pagar a luz dia 10", "lembrete_config"},
            {"e meu planejamento, como tá?", "planejamento_retomar"},
            {"apaga essa memória que você guardou", "memoria_esquecer"},
            {"trabalho com PHP e moro em Linhares", "fato_pessoal"},
            {"quero juntar cinco mil pra trocar de moto", "plano_compra"},
            {"planeja um churrasco pra 20 pessoas no mês que vem", "plano_evento"},
            {"meu objetivo é ter uma reserva de emergência", "plano_sonho"},
            {"Eu gastei mais no mercado?", "comparar_categorias"},
            {"mercado tá pesando?", "comparar_categorias"},
            {"qual categoria mais pesa?", "comparar_categorias"},
            {"onde eu mais gasto esse mês?", "comparar_categorias"},
            {"em que eu gasto mais?", "comparar_categorias"},
            {"lazer tá comendo meu dinheiro?", "comparar_categorias"},
            {"qual área mais pesa nas minhas contas?", "comparar_categorias"},
            {"meu dinheiro vai mais pra onde?", "comparar_categorias"},
            {"se eu guardar 200 por mês, quando junto pra Jamaica e ainda sobra pro aluguel?", "caixinha_simulacao"},
            {"não era isso, quis dizer mercado", "correcao"},
            {"tô apertado, o que eu faço primeiro?", "frustracao"},
            {"me explica juros compostos de um jeito simples", "conceito_meta"}
    };

    public static void main(String[] args) throws Exception {
        String path = args.length > 0 ? args[0] : "assets/model/bolso_model.bin";
        long t0 = System.nanoTime();
        AssistantBrain brain = new AssistantBrain(new FileInputStream(path));
        long loadMs = (System.nanoTime() - t0) / 1000000;
        System.out.println("modelLoaded=" + brain.modelLoaded
                + " trainingExamples=" + brain.trainingExamples
                + " intentCount=" + brain.intentCount
                + " tokenizerVocab=" + brain.tokenizerVocabSize
                + " merges=" + brain.mergeCount
                + " carga=" + loadMs + "ms");
        String ex = "quero viajar pra Jamaica em dezembro";
        System.out.println("tokenize: \"" + ex + "\" -> " + brain.tokenize(ex)
                + " ids=" + Arrays.toString(brain.encode(ex)));
        if (!brain.modelLoaded) { System.out.println("FALHOU ao carregar"); return; }

        int correct = 0;
        long tc = System.nanoTime();
        for (String[] pair : MANUAL) {
            AssistantBrain.Result r = brain.classify(pair[0]);
            boolean ok = pair[1].equals(r.intent);
            if (ok) correct++;
            else System.out.printf("ERRO %-55s esperado=%s veio=%s (%.2f, 2a=%s %.2f)%n",
                    pair[0], pair[1], r.intent, r.confidence, r.secondIntent, r.secondConfidence);
        }
        long classMs = (System.nanoTime() - tc) / 1000000;
        System.out.printf("manual Java: %d/%d = %.2f%% | %d frases em %dms (%.2fms/frase)%n",
                correct, MANUAL.length, 100.0 * correct / MANUAL.length,
                MANUAL.length, classMs, (double) classMs / MANUAL.length);

        // fluxo Jamaica + entidades
        List<String> profiles = Arrays.asList("Fernando", "Maria");
        List<String> boxes = Arrays.asList("Viagem", "Moto");
        List<String> fixed = Arrays.asList("Aluguel", "Luz", "Internet");
        String[] flow = {
                "quero viajar pra Jamaica em dezembro",
                "preciso juntar cinco mil até lá",
                "lembra que minha viagem pra Jamaica é em dezembro",
                "me lembra de guardar 300 todo dia 5",
                "quando é minha viagem mesmo?",
                "muda a data da viagem pra janeiro",
                "continua meu plano da viagem",
                "daqui a 3 meses quero comprar uma moto de 2k",
                "gastei uns 500 no mercado ontem",
                "mil e quinhentos de freela caiu hoje",
                "quero juntar 5 mil pra trocar de celular ano que vem",
                "meu aniversário é dia 15 de agosto, lembra disso",
        };
        for (String q : flow) {
            AssistantBrain.Result r = brain.classify(q);
            AssistantBrain.Entities e = brain.extract(q, profiles, boxes, fixed);
            System.out.printf("%-55s -> %-22s conf=%.2f money=%d period=%s date=%s dest=%s obj=%s cat=%s%n",
                    q, r.intent, r.confidence, e.moneyCents, e.period,
                    e.dateLabel, e.destination, e.targetObject, e.categories);
        }

        // embeddings / recuperação semântica
        System.out.println("embeddingDim=" + brain.embeddingDim
                + " beta=" + brain.ensembleBeta);
        String[][] pairs = {
                {"quando é minha viagem pra Jamaica", "minha viagem pra Jamaica é em dezembro"},
                {"quando é minha viagem pra Jamaica", "quanto gastei com mercado"},
                {"salário caiu na conta", "recebi meu pagamento do trabalho"},
                {"quero comprar uma moto", "tô juntando pra trocar de carro"},
        };
        for (String[] pr : pairs) {
            System.out.printf("cosine(\"%s\", \"%s\") = %.3f%n", pr[0], pr[1],
                    AssistantBrain.cosine(brain.embed(pr[0]), brain.embed(pr[1])));
        }

        // aprendizado pessoal: corrige, persiste, reseta
        brain.learnPersonal("Eu gastei mais no mercado?", "comparar_categorias");
        String savedPersonal = brain.serializePersonal();
        AssistantBrain brain2 = new AssistantBrain(new FileInputStream(path));
        brain2.restorePersonal(savedPersonal);
        System.out.println("aprendizado pessoal: exemplos=" + brain2.personalExampleCount()
                + " classify=" + brain2.classify("Eu gastei mais no mercado?").intent);
        brain2.resetPersonal();
        System.out.println("aprendizado resetado: exemplos=" + brain2.personalExampleCount());

        // generativo GRU (segundo argumento, opcional)
        if (args.length > 1) {
            long tg = System.nanoTime();
            GenerativeBrain gen = new GenerativeBrain(new FileInputStream(args[1]));
            long genLoadMs = (System.nanoTime() - tg) / 1000000;
            System.out.println("generativo loaded=" + gen.loaded + " vocab=" + gen.vocabSize
                    + " params=" + gen.paramCount + " carga=" + genLoadMs + "ms");
            String[] topics = {"social", "motivacao", "financas", "explicacao", "geral"};
            long tgen = System.nanoTime();
            int generated = 0;
            for (String topic : topics) {
                for (int i = 0; i < 4; i++) {
                    String text = gen.generate(topic, null, 1000 + i * 17);
                    if (text != null) generated++;
                    System.out.println("  [" + topic + "] " + text);
                }
            }
            long genMs = (System.nanoTime() - tgen) / 1000000;
            System.out.printf("generativo: %d/20 frases aceitas em %dms (%.1fms/frase)%n",
                    generated, genMs, genMs / 20.0);
        }

        // fallback sem asset não pode crashar
        AssistantBrain empty = new AssistantBrain();
        System.out.println("fallback oi -> " + empty.classify("oi").intent
                + " | fallback pergunta -> " + empty.classify("quanto gastei?").intent
                + " conf=" + empty.classify("quanto gastei?").confidence);
    }
}
