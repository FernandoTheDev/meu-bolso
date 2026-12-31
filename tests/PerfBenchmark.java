package br.com.fernandothedev.exemplo;

import java.io.File;
import java.io.FileInputStream;
import java.lang.management.ManagementFactory;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Benchmark reproduzível da lógica pura do Meu Bolso (sem framework).
 *
 * NÃO é teste de regressão e NÃO entra no run-tests.sh: é medição manual
 * para comparar a mesma árvore antes/depois de uma otimização, rodando o
 * mesmo comando nas duas. Números são de JVM desktop (HotSpot), não do
 * Android/ART no aparelho: servem para ordem de grandeza, escala
 * (1k -> 10k -> 100k) e alocação relativa, nunca como promessa de ms no
 * celular.
 *
 * Dados sintéticos determinísticos (seed fixa, prefixo igual entre os
 * tamanhos): ~18% entradas, datas espalhadas por 24 meses até
 * 31/12/2026, descrições no formato de extrato bancário brasileiro,
 * categorias/tags/kinds misturados (inclusive movimentação interna,
 * fatura, saque, estorno) e 50 associações aprendidas de categorização.
 * "Agora" é fixo (31/12/2026 15:00 America/Sao_Paulo) para a medição não
 * depender do relógio da máquina.
 *
 * Como rodar (a partir da raiz do app):
 *   SRC=src/br/com/fernandothedev/exemplo
 *   ANDROID_JAR=$HOME/workspace/tools/android-sdk/platforms/android-34/android.jar
 *   mkdir -p /tmp/perf-classes
 *   $HOME/workspace/tools/jdk/bin/javac -encoding UTF-8 -cp "$ANDROID_JAR" \
 *     -d /tmp/perf-classes \
 *     $SRC/Types.java $SRC/Money.java $SRC/Categorizer.java \
 *     $SRC/PluggyImport.java $SRC/Money.java $SRC/FinanceTime.java \
 *     $SRC/FinanceProjection.java $SRC/InformalFinance.java \
 *     $SRC/AssistantBrain.java $SRC/BiboIntentEngine.java \
 *     $SRC/BiboCalc.java $SRC/BiboPowers.java $SRC/MultiIntent.java \
 *     tests/PerfBenchmark.java
 *   $HOME/workspace/tools/jdk/bin/java -Xmx1g -cp /tmp/perf-classes \
 *     br.com.fernandothedev.exemplo.PerfBenchmark assets/model
 *
 * Argumentos opcionais: [pastaAssetsModel] [tamanhos...]
 *   ex.: PerfBenchmark assets/model 1000 10000   (pula o 100k)
 *
 * Linhas marcadas [simulação] NÃO são código atual: são a correção
 * proposta escrita aqui dentro, para quantificar o ganho antes de mexer
 * em src/. Linhas [réplica] copiam um algoritmo que mora em classe
 * Android (BolsoFeatures.runSearch) e por isso não compila na JVM pura.
 *
 * plan/migrate são quadráticos no pareamento (markInternalPairs /
 * markRefundPairs): rodam só até 10k. Em 100k o custo esperado é ~100x
 * o de 10k só no laço de pares; rodar de verdade levaria minutos e não
 * acrescenta informação além da extrapolação.
 */
public final class PerfBenchmark {

    private PerfBenchmark() { }

    // ---------------- harness de medição ----------------

    interface Bench {
        /** Executa uma repetição inteira; devolve checksum anti-DCE. */
        long run();
    }

    /** Prepara estado novo por repetição (fora do tempo medido). */
    interface Setup {
        Bench prepare();
    }

    static long sink;

    static final com.sun.management.ThreadMXBean ALLOC_BEAN = allocBean();

    static com.sun.management.ThreadMXBean allocBean() {
        try {
            java.lang.management.ThreadMXBean b =
                    ManagementFactory.getThreadMXBean();
            if (b instanceof com.sun.management.ThreadMXBean) {
                com.sun.management.ThreadMXBean sun =
                        (com.sun.management.ThreadMXBean) b;
                if (sun.isThreadAllocatedMemorySupported()) {
                    sun.setThreadAllocatedMemoryEnabled(true);
                    return sun;
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    static long allocatedBytes() {
        if (ALLOC_BEAN == null) return -1;
        try {
            return ALLOC_BEAN.getThreadAllocatedBytes(
                    Thread.currentThread().getId());
        } catch (Exception e) {
            return -1;
        }
    }

    static long usedHeap() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    static double median(long[] v) {
        long[] s = v.clone();
        Arrays.sort(s);
        int n = s.length;
        return n % 2 == 1 ? s[n / 2] : (s[n / 2 - 1] + s[n / 2]) / 2.0;
    }

    /**
     * Warmup + repetições medidas; imprime mediana (não média: mediana
     * ignora pausa de GC esporádica) e alocação mediana por repetição.
     * heavy=true reduz repetições (parse/migração/intenção em 100k).
     */
    static void measure(String label, int n, boolean heavy, Setup setup) {
        int warmup = heavy ? 1 : (n >= 100000 ? 1 : 2);
        int reps = heavy ? (n >= 100000 ? 2 : (n >= 10000 ? 3 : 5))
                : (n >= 100000 ? 5 : (n >= 10000 ? 7 : 9));
        for (int i = 0; i < warmup; i++) sink += setup.prepare().run();
        System.gc();
        long[] times = new long[reps];
        long[] allocs = new long[reps];
        long checksum = 0;
        for (int i = 0; i < reps; i++) {
            Bench b = setup.prepare();
            long a0 = allocatedBytes();
            long t0 = System.nanoTime();
            checksum = b.run();
            times[i] = System.nanoTime() - t0;
            long a1 = allocatedBytes();
            allocs[i] = (a0 < 0 || a1 < 0) ? -1 : (a1 - a0);
            sink += checksum;
        }
        double medMs = median(times) / 1e6;
        double perItemUs = median(times) / 1000.0 / Math.max(1, n);
        String alloc = allocs[0] < 0 ? "n/d"
                : String.format(Locale.US, "%.2f", median(allocs) / 1048576.0);
        System.out.printf(Locale.US,
                "%-44s %7d %10.2f %10.2f %10s %14d%n",
                label, n, medMs, perItemUs, alloc, checksum);
    }

    static Setup fixed(final Bench b) {
        return new Setup() {
            public Bench prepare() { return b; }
        };
    }

    // ---------------- dados sintéticos determinísticos ----------------

    static final String[] DESCS_OUT = {
            "PIX ENVIADO PARA MERCADO EXTRABOM LTDA",
            "Compra cartao NETFLIX.COM",
            "MP *IFOOD",
            "Pagamento via Mercado Pago para Padaria Central",
            "UBER *TRIP HELP.UBER.COM",
            "Drogaria Pague Menos Linhares ES",
            "Boleto conta de luz EDP Espirito Santo",
            "PIX ENVIADO PARA MARIA OLIVEIRA",
            "Compra cartao AMAZON PRIME",
            "TARIFA PACOTE SERVICOS",
            "Pagamento de fatura cartao Nubank",
            "Transferencia entre contas proprias",
            "Saque caixa eletronico Banco24Horas",
            "Aplicacao cofrinho reserva",
            "PIX ENVIADO PARA POSTO IPIRANGA",
            "Compra cartao SHOPEE",
            "Debito automatico internet Vivo",
            "Aluguel apartamento Centro",
            "Estorno compra loja Exemplo",
            "PIX ENVIADO PARA FARMACIA INDIANA",
    };
    static final String[] DESCS_IN = {
            "Pix recebido de Maria Oliveira",
            "Salario empresa Exemplo LTDA",
            "Pix recebido de Joao Santos freela",
            "Rendimento cofrinho",
            "Resgate cofrinho reserva",
            "Devolucao de Pix enviado Loja Exemplo",
            "Transferencia recebida conta propria",
            "Pix recebido de Ana Costa",
    };
    static final String[] CATS = {
            "Mercado", "Alimentação/Delivery", "Transporte", "Moradia",
            "Contas", "Streaming/Assinaturas", "Compras online", "Lazer",
            "Saúde", "Beleza", "Educação", "Taxas", "Outros",
            "Salário/Freela", "Rendimentos", "Dívidas e financiamentos",
    };
    static final String[] TAGS = {
            "open-finance", "open-finance", "open-finance", "open-finance",
            "open-finance,movimentacao-interna,conta-propria",
            "open-finance,pagamento-fatura",
            "open-finance,saque",
            "open-finance,estorno",
            "open-finance,resgate-cofrinho,movimentacao-interna",
            "open-finance,rendimento-cofrinho,cofrinho-fora-entradas",
    };

    static long NOW;

    static class Data {
        int n;
        List<PluggyImport.Tx> txs;
        TxKind[] kinds;
        CatSource[] sources;
        BiboPowers.Context ctx;
        String json;
        List<Categorizer.Association> learned;
        String[] haystackRaw; // desc + cat + tags + conta + autor (busca)
    }

    static Data gen(int n) {
        Random rnd = new Random(42L);
        Data d = new Data();
        d.n = n;
        d.txs = new ArrayList<PluggyImport.Tx>(n);
        d.kinds = new TxKind[n];
        d.sources = new CatSource[n];
        d.haystackRaw = new String[n];
        d.ctx = new BiboPowers.Context();
        d.ctx.now = NOW;
        d.ctx.entries = new ArrayList<BiboPowers.Entry>(n);
        PluggyImport.FlowSettings fs = new PluggyImport.FlowSettings();
        StringBuilder json = new StringBuilder(n * 180);
        json.append("{\"results\":[");
        long spanMs = 730L * 24 * 3600 * 1000; // 24 meses
        for (int i = 0; i < n; i++) {
            boolean income = rnd.nextInt(100) < 18;
            String desc = income
                    ? DESCS_IN[rnd.nextInt(DESCS_IN.length)]
                    : DESCS_OUT[rnd.nextInt(DESCS_OUT.length)];
            long cents = 100 + (long) (Math.pow(rnd.nextDouble(), 2.0) * 300000);
            long ts = NOW - (long) (rnd.nextDouble() * spanMs);
            String cat = income && rnd.nextInt(100) < 60
                    ? "Salário/Freela" : CATS[rnd.nextInt(CATS.length)];
            String tags = TAGS[rnd.nextInt(TAGS.length)];
            TxKind kind = rnd.nextInt(100) < 80
                    ? TxKind.OPENFINANCE : TxKind.NORMAL;

            PluggyImport.Tx t = new PluggyImport.Tx();
            t.externalId = "pluggy:p1:tx" + i;
            t.accountExternalId = "pluggy:p1:acc" + (i % 2);
            t.income = income;
            t.cents = cents;
            t.desc = desc;
            t.setCat(cat);
            t.ts = ts;
            t.setTags(tags);
            t.status = rnd.nextInt(100) < 2
                    ? PluggyStatus.PENDING : PluggyStatus.POSTED;
            t.operationType = income ? "PIX_CREDITO" : "PIX_DEBITO";
            t.opFlags = PluggyImport.opFlags(t.operationType);
            t.catSource = CatSource.AUTO;
            t.catKey = Categorizer.extractKey(desc);
            t.profileId = "p1";
            t.countsFlow = PluggyImport.countsInFlow(
                    income, t.catKind, kind, t.tagMask, ts, NOW, fs);
            d.txs.add(t);
            d.kinds[i] = kind;
            d.sources[i] = CatSource.AUTO;
            d.haystackRaw[i] = desc + " " + cat + " " + tags
                    + " Mercado Pago Fernando";
            d.ctx.entries.add(new BiboPowers.Entry(income, cents, ts,
                    desc, cat, "Fernando", TxKind.NORMAL, t.countsFlow));

            if (i > 0) json.append(',');
            Calendar c = Calendar.getInstance(PluggyImport.TZ_BR);
            c.setTimeInMillis(ts);
            json.append("{\"id\":\"tx").append(i)
                    .append("\",\"date\":\"")
                    .append(c.get(Calendar.YEAR)).append('-')
                    .append(pad2(c.get(Calendar.MONTH) + 1)).append('-')
                    .append(pad2(c.get(Calendar.DAY_OF_MONTH)))
                    .append("T13:00:00.000Z\",\"description\":\"")
                    .append(desc).append("\",\"descriptionRaw\":\"")
                    .append(desc).append("\",\"amount\":")
                    .append(income ? "" : "-")
                    .append(cents / 100).append('.').append(pad2((int) (cents % 100)))
                    .append(",\"type\":\"").append(income ? "CREDIT" : "DEBIT")
                    .append("\",\"status\":\"").append(t.status.key)
                    .append("\",\"operationType\":\"").append(t.operationType)
                    .append("\",\"category\":\"\",\"currencyCode\":\"BRL\"}");
        }
        json.append("],\"next\":null}");
        d.json = json.toString();

        d.learned = new ArrayList<Categorizer.Association>();
        for (int i = 0; i < 50; i++) {
            Categorizer.Association a = new Categorizer.Association();
            a.profileId = "p1";
            a.key = "destinatario conhecido " + i;
            a.label = "Destinatario " + i;
            a.setCat(CATS[i % CATS.length]);
            a.income = i % 5 == 0;
            a.auto = true;
            d.learned.add(a);
        }
        return d;
    }

    static String pad2(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    static PluggyImport.Tx cloneTx(PluggyImport.Tx t) {
        PluggyImport.Tx c = new PluggyImport.Tx();
        c.externalId = t.externalId;
        c.accountExternalId = t.accountExternalId;
        c.income = t.income;
        c.cents = t.cents;
        c.desc = t.desc;
        c.cat = t.cat;
        c.catKind = t.catKind;
        c.ts = t.ts;
        c.tags = t.tags;
        c.tagMask = t.tagMask;
        c.cardPayment = t.cardPayment;
        c.status = t.status;
        c.operationType = t.operationType;
        c.opFlags = t.opFlags;
        c.countsFlow = t.countsFlow;
        c.catSource = t.catSource;
        c.catKey = t.catKey;
        c.suggestedCat = t.suggestedCat;
        c.suggestedCatKind = t.suggestedCatKind;
        c.suggestionDismissed = t.suggestionDismissed;
        c.profileId = t.profileId;
        return c;
    }

    static List<PluggyImport.Tx> cloneAll(List<PluggyImport.Tx> in) {
        List<PluggyImport.Tx> out =
                new ArrayList<PluggyImport.Tx>(in.size());
        for (PluggyImport.Tx t : in) out.add(cloneTx(t));
        return out;
    }

    /** Réplica fiel de BolsoFeatures.normalize (classe Android). */
    static String normalizeReplica(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}", "");
        return n.toLowerCase(new Locale("pt", "BR")).trim();
    }

    // ---------------- frases dos parsers/classificadores ----------------

    static final String[] INFORMAL = {
            "recebi 500 paguei 200 quanto sobrou",
            "gastei 25 no mercado e mais 30 na farmácia",
            "agr recebi 700 do trampo gastei 90 no mercado qto sobrou",
            "mercado 50 farmácia 30 uber 22",
            "hj foi 40 de uber 22 no lanche e 15 na padaria",
            "recebi pix 420 paguei boleto 180 guardei 100",
            "paguei aluguel 800 luz 110 internet 99 quanto sobrou",
            "ganhei 150 vendi o tenis gastei 60 no mercado",
    };
    static final String[] QUESTIONS = {
            "quanto gastei esse mês",
            "qual minha média de gasto por dia",
            "quais assinaturas eu tenho escondidas",
            "quanto entrou esse mês e quanto saiu",
            "qual categoria mais subiu",
            "me conta uma piada",
            "como exporto csv",
            "quanto é 15% de 800",
            "qual meu maior gasto formiga",
            "como tá minha saúde financeira",
    };
    static final String MULTI =
            "quanto entrou esse mês, quanto saiu, quanto sobrou "
            + "e qual minha média por dia?";

    // ---------------- main ----------------

    public static void main(String[] args) throws Exception {
        System.setOut(new java.io.PrintStream(System.out, true, "UTF-8"));
        String assetsDir = "assets/model";
        List<Integer> sizes = new ArrayList<Integer>();
        for (String a : args) {
            try {
                sizes.add(Integer.parseInt(a));
            } catch (NumberFormatException e) {
                assetsDir = a;
            }
        }
        if (sizes.isEmpty()) {
            sizes.add(1000);
            sizes.add(10000);
            sizes.add(100000);
        }
        Calendar cal = Calendar.getInstance(PluggyImport.TZ_BR);
        cal.clear();
        cal.set(2026, Calendar.DECEMBER, 31, 15, 0, 0);
        NOW = cal.getTimeInMillis();

        System.out.println("PerfBenchmark Meu Bolso (lógica pura, JVM)");
        System.out.println("java=" + System.getProperty("java.version")
                + " os=" + System.getProperty("os.name")
                + " cpus=" + Runtime.getRuntime().availableProcessors()
                + " maxHeapMB="
                + Runtime.getRuntime().maxMemory() / 1048576
                + " allocBean=" + (ALLOC_BEAN != null));
        System.out.println("dados: seed=42, 18% entradas, 24 meses, "
                + "50 aprendizados, agora fixo 2026-12-31 15:00 BR");

        // Carga dos modelos: uma vez, fora das medições por item.
        AssistantBrain brain = null;
        BiboIntentEngine engine = null;
        File bolsoBin = new File(assetsDir, "bolso_model.bin");
        File intentsBin = new File(assetsDir, "bibo_intents.bin");
        if (bolsoBin.isFile()) {
            long t0 = System.nanoTime();
            brain = new AssistantBrain(new FileInputStream(bolsoBin));
            System.out.printf(Locale.US,
                    "carga bolso_model.bin: %.1f ms loaded=%s intents=%d dim=%d%n",
                    (System.nanoTime() - t0) / 1e6, brain.modelLoaded,
                    brain.intentCount, brain.embeddingDim);
        } else {
            System.out.println("sem bolso_model.bin em " + assetsDir
                    + " (assistant-classify pulado)");
        }
        if (intentsBin.isFile()) {
            long t0 = System.nanoTime();
            engine = new BiboIntentEngine(new FileInputStream(intentsBin));
            System.out.printf(Locale.US,
                    "carga bibo_intents.bin: %.1f ms loaded=%s intents=%d%n",
                    (System.nanoTime() - t0) / 1e6, engine.loaded,
                    engine.intentCount());
        } else {
            System.out.println("sem bibo_intents.bin em " + assetsDir
                    + " (bibo-intent-classify pulado)");
        }
        final AssistantBrain fBrain = brain;
        final BiboIntentEngine fEngine = engine;

        System.out.printf(Locale.US, "%-44s %7s %10s %10s %10s %14s%n",
                "benchmark", "n", "mediana_ms", "us/item",
                "alloc_MB", "checksum");

        for (int size : sizes) {
            System.gc();
            long heap0 = usedHeap();
            final Data d = gen(size);
            System.gc();
            System.out.printf(Locale.US,
                    "-- n=%d dados+JSON retidos ~%.1f MB (JSON %.1f MB)%n",
                    size, (usedHeap() - heap0) / 1048576.0,
                    d.json.length() / 1048576.0);
            final PluggyImport.FlowSettings fs =
                    new PluggyImport.FlowSettings();

            // 1) Agregação estilo home: monthIn + monthOut + monthOutByCat
            //    = 3 varreduras, cada uma sameMonth + countsInFlow por tx
            //    (MainActivity.monthIn/monthOut/monthOutByCat).
            measure("agregacao-home 3 varreduras (sameMonth+counts)", size,
                    false, fixed(new Bench() {
                public long run() {
                    long in = 0, out = 0;
                    for (int i = 0; i < d.n; i++) {
                        PluggyImport.Tx t = d.txs.get(i);
                        if (t.income && PluggyImport.sameMonth(t.ts, NOW)
                                && PluggyImport.countsInFlow(t.income,
                                        t.catKind, d.kinds[i], t.tagMask,
                                        t.ts, NOW, fs)) {
                            in += t.cents;
                        }
                    }
                    for (int i = 0; i < d.n; i++) {
                        PluggyImport.Tx t = d.txs.get(i);
                        if (!t.income && PluggyImport.sameMonth(t.ts, NOW)
                                && PluggyImport.countsInFlow(t.income,
                                        t.catKind, d.kinds[i], t.tagMask,
                                        t.ts, NOW, fs)) {
                            out += t.cents;
                        }
                    }
                    Map<String, Long> byCat = new HashMap<String, Long>();
                    for (int i = 0; i < d.n; i++) {
                        PluggyImport.Tx t = d.txs.get(i);
                        if (!t.income && PluggyImport.sameMonth(t.ts, NOW)
                                && PluggyImport.countsInFlow(t.income,
                                        t.catKind, d.kinds[i], t.tagMask,
                                        t.ts, NOW, fs)) {
                            Long v = byCat.get(t.cat);
                            byCat.put(t.cat,
                                    (v == null ? 0 : v) + t.cents);
                        }
                    }
                    return in - out + byCat.size();
                }
            }));

            // 1b) [simulação] mesma agregação em 1 varredura, faixa do mês
            //     e fim-do-dia pré-computados, sem Calendar por tx.
            measure("[simulação] agregacao 1 varredura sem Calendar", size,
                    false, fixed(new Bench() {
                public long run() {
                    long from = PluggyImport.monthStart(NOW);
                    long to = PluggyImport.nextMonthStart(NOW);
                    long endToday = PluggyImport.endOfToday(NOW);
                    long in = 0, out = 0;
                    Map<String, Long> byCat = new HashMap<String, Long>();
                    for (int i = 0; i < d.n; i++) {
                        PluggyImport.Tx t = d.txs.get(i);
                        if (t.ts < from || t.ts >= to || t.ts > endToday) {
                            continue;
                        }
                        if (d.kinds[i] == TxKind.BOX
                                || t.catKind == CategoryKind.AJUSTE) continue;
                        int mask = t.tagMask;
                        if (TagKind.has(mask, TagKind.DUPLICADO_PENDENTE)
                                || TagKind.has(mask, TagKind.SAQUE)
                                || TagKind.has(mask,
                                        TagKind.MOVIMENTACAO_INTERNA)
                                || TagKind.has(mask,
                                        TagKind.PAGAMENTO_FATURA)
                                || TagKind.has(mask, TagKind.ESTORNO)) {
                            continue;
                        }
                        if (t.income) {
                            in += t.cents;
                        } else {
                            out += t.cents;
                            Long v = byCat.get(t.cat);
                            byCat.put(t.cat,
                                    (v == null ? 0 : v) + t.cents);
                        }
                    }
                    return in - out + byCat.size();
                }
            }));

            // 2) Auditoria: motivo por lançamento (tela de auditoria).
            measure("auditoria auditReason por tx", size, false,
                    fixed(new Bench() {
                public long run() {
                    long s = 0;
                    for (int i = 0; i < d.n; i++) {
                        PluggyImport.Tx t = d.txs.get(i);
                        s += PluggyImport.auditReason(t.income, t.catKind,
                                d.kinds[i], t.tagMask, t.ts, NOW, fs,
                                d.sources[i]).length();
                    }
                    return s;
                }
            }));

            // 3) BiboPowers sobre todos os lançamentos (pergunta ao Bibo).
            measure("bibo-powers SAUDE_RESUMO (ctx inteiro)", size, false,
                    fixed(new Bench() {
                public long run() {
                    String a = BiboPowers.answer(PowerKey.SAUDE_RESUMO,
                            d.ctx, "como ta minha saude");
                    return a == null ? 0 : a.length();
                }
            }));

            // 4) Importação: parse JSON Pluggy + classificação completa.
            final PluggyImport.Account bank = new PluggyImport.Account();
            bank.id = "acc0";
            bank.type = PluggyAccountKind.BANK;
            measure("import parseTransactions+classify (JSON)", size, true,
                    fixed(new Bench() {
                public long run() {
                    PluggyImport.Page p = PluggyImport.parseTransactions(
                            d.json, bank, "p1", "Fernando Exemplo", NOW,
                            d.learned, null);
                    long s = p.txs.size();
                    for (PluggyImport.Tx t : p.txs) {
                        if (t.countsFlow) s += t.cents;
                    }
                    return s;
                }
            }));

            // 5) Só o categorizador, descrição a descrição.
            measure("categorizer classify por descricao", size, false,
                    fixed(new Bench() {
                public long run() {
                    long s = 0;
                    for (PluggyImport.Tx t : d.txs) {
                        Categorizer.Result r = Categorizer.classify(
                                t.desc, t.desc, "", t.opFlags, t.income,
                                "p1", d.learned);
                        s += r.catKind.code + r.key.length();
                    }
                    return s;
                }
            }));

            // 6) Busca textual [réplica de BolsoFeatures.runSearch]:
            //    normaliza o haystack de cada tx a cada tecla e faz
            //    query.split dentro do laço, como o código atual.
            measure("busca textual [réplica runSearch atual]", size, false,
                    fixed(new Bench() {
                public long run() {
                    String query = normalizeReplica("mercado padaria");
                    long found = 0;
                    for (int i = 0; i < d.n; i++) {
                        String hay = normalizeReplica(d.haystackRaw[i]);
                        boolean ok = true;
                        for (String word : query.split("\\s+")) {
                            if (!word.isEmpty() && !hay.contains(word)) {
                                ok = false;
                                break;
                            }
                        }
                        if (ok) found++;
                    }
                    return found;
                }
            }));

            // 6b) [simulação] haystack pré-normalizado uma vez (cache por
            //     tx) + split da query fora do laço.
            final String[] hayCache = new String[size];
            for (int i = 0; i < size; i++) {
                hayCache[i] = normalizeReplica(d.haystackRaw[i]);
            }
            measure("[simulação] busca com haystack em cache", size, false,
                    fixed(new Bench() {
                public long run() {
                    String[] words = normalizeReplica("mercado padaria")
                            .split("\\s+");
                    long found = 0;
                    for (int i = 0; i < d.n; i++) {
                        boolean ok = true;
                        for (String w : words) {
                            if (!hayCache[i].contains(w)) {
                                ok = false;
                                break;
                            }
                        }
                        if (ok) found++;
                    }
                    return found;
                }
            }));

            // 7) Borda enum: setCat + setTags (fromKey/maskOf com
            //    values() clonado a cada chamada).
            measure("borda enum setCat+setTags por tx", size, false,
                    fixed(new Bench() {
                public long run() {
                    PluggyImport.Tx scratch = new PluggyImport.Tx();
                    long s = 0;
                    for (PluggyImport.Tx t : d.txs) {
                        scratch.setCat(t.cat);
                        scratch.setTags(t.tags);
                        s += scratch.catKind.code + scratch.tagMask;
                    }
                    return s;
                }
            }));

            // 8) Parser informal: frases, não lançamentos. Teto de
            //    10k frases: são independentes, µs/frase extrapola
            //    linear e 100k frases levariam minutos sem informação
            //    nova. O n impresso é o n real medido.
            final int phraseN = Math.min(size, 10000);
            measure("informal parse (frases, teto 10k)", phraseN, true,
                    fixed(new Bench() {
                public long run() {
                    long s = 0;
                    for (int i = 0; i < phraseN; i++) {
                        InformalFinance.Result r = InformalFinance.parse(
                                INFORMAL[i % INFORMAL.length]);
                        s += r.actions.size() + r.questions.size()
                                + r.allValues.size();
                    }
                    return s;
                }
            }));

            // 8b) Atribuição valor-categoria: DP O(n x m) em
            // valores x categorias (não linear). Lista longa numa
            // mensagem só é o caso que era exponencial antes da DP;
            // mede parse de lista de 50 gastos.
            final StringBuilder listPhrase = new StringBuilder();
            String[] listCats = {"mercado", "farmacia", "padaria",
                "uber", "almoco", "gasolina"};
            for (int i = 0; i < 50; i++) {
                if (i > 0) listPhrase.append(" e ");
                listPhrase.append("gastei ").append(10 + i)
                        .append(" no ").append(listCats[i % listCats.length]);
            }
            final String listText = listPhrase.toString();
            final int listN = Math.min(size, 1000);
            measure("informal lista 50 gastos (DP O(n x m))",
                    listN, true, fixed(new Bench() {
                public long run() {
                    long s = 0;
                    for (int i = 0; i < listN; i++) {
                        s += InformalFinance.parse(listText)
                                .actions.size();
                    }
                    return s;
                }
            }));

            // 9) Multi-intenção: n segmentações da mesma mensagem.
            measure("multi-intent segment (frases, teto 10k)", phraseN, true,
                    fixed(new Bench() {
                public long run() {
                    long s = 0;
                    for (int i = 0; i < phraseN; i++) {
                        s += MultiIntent.segment(MULTI).parts.size();
                    }
                    return s;
                }
            }));

            // 10) Classificação de intenção (modelos reais dos assets).
            if (fEngine != null && fEngine.loaded) {
                measure("bibo-intent classify (perguntas, teto 10k)", phraseN, true,
                        fixed(new Bench() {
                    public long run() {
                        long s = 0;
                        for (int i = 0; i < phraseN; i++) {
                            BiboIntentEngine.Intent hit = fEngine.classify(
                                    QUESTIONS[i % QUESTIONS.length]);
                            if (hit != null) s += hit.name.length();
                        }
                        return s;
                    }
                }));
            }
            if (fBrain != null && fBrain.modelLoaded) {
                measure("assistant-brain classify (perguntas, teto 10k)",
                        phraseN, true, fixed(new Bench() {
                    public long run() {
                        long s = 0;
                        for (int i = 0; i < phraseN; i++) {
                            AssistantBrain.Result r = fBrain.classify(
                                    QUESTIONS[i % QUESTIONS.length]);
                            s += r.intent.code;
                        }
                        return s;
                    }
                }));
            }

            // 11) Calculadora do Bibo (regex de números por pergunta).
            measure("bibo-calc PORCENTAGEM (n perguntas)", size, true,
                    fixed(new Bench() {
                public long run() {
                    long s = 0;
                    for (int i = 0; i < d.n; i++) {
                        String a = BiboCalc.answer(CalcKey.PORCENTAGEM,
                                "quanto e 15% de 800");
                        s += a == null ? 0 : a.length();
                    }
                    return s;
                }
            }));

            // 12) Quadráticos: plano de importação e migração de startup.
            //     Só até 10k (ver cabeçalho). Cópia nova por repetição,
            //     fora do tempo medido, porque os dois mutam a lista.
            if (size <= 10000) {
                final Set<String> existing = new HashSet<String>();
                for (int i = 0; i < size; i += 2) {
                    existing.add("pluggy:p1:tx" + i);
                }
                measure("plan importacao (pareamento O(n^2))", size, true,
                        new Setup() {
                    public Bench prepare() {
                        final List<PluggyImport.Tx> incoming =
                                cloneAll(d.txs);
                        return new Bench() {
                            public long run() {
                                PluggyImport.Plan p = PluggyImport.plan(
                                        incoming, existing, null,
                                        "Fernando Exemplo");
                                return p.toCreate.size()
                                        + p.toUpdate.size();
                            }
                        };
                    }
                });
                final Map<String, String> owners =
                        new HashMap<String, String>();
                owners.put("p1", "Fernando Exemplo");
                measure("migrateStoredFlow (startup, O(n^2))", size, true,
                        new Setup() {
                    public Bench prepare() {
                        final List<PluggyImport.Tx> stored =
                                cloneAll(d.txs);
                        return new Bench() {
                            public long run() {
                                return PluggyImport.migrateStoredFlow(
                                        stored, owners, null, null,
                                        d.learned);
                            }
                        };
                    }
                });
            } else {
                System.out.printf(Locale.US,
                        "%-44s %7d %10s %10s %10s %14s%n",
                        "plan/migrate O(n^2) nao rodado (ver cabecalho)",
                        size, "-", "-", "-", "-");
            }
        }
        System.out.println("sink=" + sink
                + " (checksum anti-DCE, ignorar)");
    }
}
