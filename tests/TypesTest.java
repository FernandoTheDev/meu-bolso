package br.com.fernandothedev.exemplo;

/** Regressão da refatoração string -> enum com índice numérico. */
public class TypesTest {
    static int checks = 0;
    static int failures = 0;

    static void ok(String name, boolean cond) {
        checks++;
        if (!cond) {
            failures++;
            System.out.println("FALHOU: " + name);
        }
    }

    public static void main(String[] args) {
        // kind antigo (string salva) continua lendo; código estável
        ok("box antigo", TxKind.fromKey("box") == TxKind.BOX);
        ok("box codigo 2", TxKind.fromCode(2) == TxKind.BOX
                && TxKind.BOX.code == 2);
        ok("meu_caixa antigo", TxKind.fromKey("meu_caixa") == TxKind.CAIXA);
        ok("adjust antigo preservado",
                TxKind.fromKey("adjust") == TxKind.ADJUST);
        ok("card antigo preservado", TxKind.fromKey("card") == TxKind.CARD);
        ok("kind vazio = normal", TxKind.fromKey("") == TxKind.NORMAL);
        ok("kind desconhecido tolerante",
                TxKind.fromKey("kind_do_futuro") == TxKind.UNKNOWN);
        ok("codigo desconhecido tolerante",
                TxKind.fromCode(777) == TxKind.UNKNOWN);
        ok("ordinal nao e codigo", TxKind.UNKNOWN.code == 99);

        // alvo exato do Fernando
        ok("direcao enum", AmbiguityKind.fromKey("direcao")
                == AmbiguityKind.DIRECAO);
        ok("valores mesma categoria enum",
                AmbiguityKind.fromKey("valores_mesma_categoria")
                        == AmbiguityKind.VALORES_MESMA_CATEGORIA);
        ok("ambiguidade codigos distintos",
                AmbiguityKind.DIRECAO.code
                        != AmbiguityKind.VALORES_MESMA_CATEGORIA.code);

        // mês como número: dezembro = 12
        int dec = MonthKeys.encode(2026, 12);
        ok("dezembro 12", MonthKeys.monthOf(dec) == 12
                && MonthKeys.yearOf(dec) == 2026);
        ok("chave antiga 2026-12", MonthKeys.parseKey("2026-12") == dec);
        ok("chave volta 2026-12", "2026-12".equals(MonthKeys.keyString(dec)));
        ok("mes invalido rejeitado", MonthKeys.parseKey("2026-13") < 0
                && MonthKeys.parseKey("lixo") < 0);
        int day = DayKeys.encode(2026, 12, 31);
        ok("dia numerico", day == 20261231
                && DayKeys.parseKey("2026-12-31") == day
                && "2026-12-31".equals(DayKeys.keyString(day)));

        // categoria conhecida vira enum; personalizada continua texto
        ok("mercado enum", CategoryKind.fromKey("Mercado")
                == CategoryKind.MERCADO);
        ok("categoria custom", CategoryKind.fromKey("Minha Loja")
                == CategoryKind.CUSTOM);
        ok("dividas enum", CategoryKind.fromKey("Dívidas e financiamentos")
                == CategoryKind.DIVIDAS);

        // tags internas como bits, calculados uma vez
        int mask = TagKind.maskOf("open-finance,pagamento-fatura,livre");
        ok("tag bit fatura", TagKind.has(mask, TagKind.PAGAMENTO_FATURA));
        ok("tag bit open finance", TagKind.has(mask, TagKind.OPEN_FINANCE));
        ok("tag ausente", !TagKind.has(mask, TagKind.ESTORNO));
        ok("ajuste-saldo bit", TagKind.has(
                TagKind.maskOf("ajuste-saldo"), TagKind.AJUSTE_SALDO));

        // operationType externo vira bits uma vez na borda
        int flags = PluggyImport.opFlags("CREDIT_CARD_FATURA");
        ok("op fatura bit", OpFlag.has(flags, OpFlag.FATURA));
        ok("op nulo zero", PluggyImport.opFlags(null) == 0);

        // demais tipos fechados
        ok("conta cartao", AccountType.fromKey("cartao") == AccountType.CARD);
        ok("conta desconhecida", AccountType.fromKey("cripto")
                == AccountType.UNKNOWN);
        ok("memoria viagem", MemoryType.fromKey("viagem") == MemoryType.TRIP);
        ok("estado arquivado", MemoryState.fromKey("arquivado")
                == MemoryState.ARCHIVED);
        ok("origem manual", CatSource.fromKey("manual") == CatSource.MANUAL);
        ok("intencao saldo", IntentKind.fromKey("saldo") == IntentKind.SALDO);
        ok("periodo ontem", PeriodKind.fromKey("ontem") == PeriodKind.ONTEM);
        ok("tema escuro", ThemeMode.fromKey("dark") == ThemeMode.DARK);
        ok("dialogo data", DialogueStage.fromKey("awaiting_date")
                == DialogueStage.AWAITING_DATE);
        ok("lembrete 2x", ReminderFreq.fromKey("2x")
                == ReminderFreq.TWICE_WEEK);

        // monthIndex aritmético == Calendar em America/Sao_Paulo,
        // inclusive virada de mês/ano e horário de verão histórico
        java.util.Calendar cal = java.util.Calendar.getInstance(
                PluggyImport.TZ_BR);
        long[] stamps = {
                0L,
                1767225600000L,  // 2026-01-01 UTC
                1798761600000L,  // fim de 2026 UTC
                1546300800000L,  // 2019-01-01 (DST histórico)
                1577836800000L,  // 2020-01-01
                1798675200000L   // 2026-12-31-ish
        };
        boolean monthOk = true;
        for (long ts : stamps) {
            cal.setTimeInMillis(ts);
            int expected = cal.get(java.util.Calendar.YEAR) * 12
                    + cal.get(java.util.Calendar.MONTH);
            if (PluggyImport.monthIndex(ts) != expected) monthOk = false;
        }
        ok("monthIndex aritmetico == Calendar", monthOk);
        ok("dezembro monthIndex", MonthKeys.monthOf(
                PluggyImport.monthIndex(1798761600000L)) >= 1);

        System.out.println("TypesTest: " + checks + " verificacoes, "
                + failures + " falhas");
        if (failures > 0) System.exit(1);
    }
}
