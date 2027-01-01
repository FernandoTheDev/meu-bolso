package br.com.fernandothedev.exemplo;

/**
 * Tipos fechados do app como enums com código numérico estável (1.8.1).
 *
 * Pedido do Fernando: comparar string percorre bytes; comparar enum é
 * comparar referência/código inteiro. A lógica interna usa estes enums
 * com == e switch. String continua só na borda: JSON salvo, backup,
 * descrição do banco, handler do modelo e texto exibido. A conversão
 * acontece uma vez na entrada (fromKey) e uma vez na saída (key).
 *
 * O código é explícito e não depende do ordinal: reordenar constantes
 * não muda o significado. Valor desconhecido vira UNKNOWN sem quebrar;
 * quem persiste guarda também a chave original quando UNKNOWN, para
 * nunca apagar dado de versão futura ou formato antigo.
 */
enum TxKind {
    NORMAL(0, ""),
    FIXED(1, "fixed"),
    BOX(2, "box"),
    TRANSFER(3, "transfer"),
    FATURA(4, "fatura"),
    OPENFINANCE(5, "openfinance"),
    CAIXA(6, "meu_caixa"), ADJUST(7, "adjust"), CARD(8, "card"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    TxKind(int code, String key) { this.code = code; this.key = key; }
    public static TxKind fromKey(String key) {
        if (key != null) for (TxKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static TxKind fromCode(int code) {
        for (TxKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum CatSource {
    NONE(0, ""),
    AUTO(1, "automatica"),
    LEARNED(2, "aprendida"),
    MANUAL(3, "manual"),
    SUGGESTED(4, "sugerida"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    CatSource(int code, String key) { this.code = code; this.key = key; }
    public static CatSource fromKey(String key) {
        if (key != null) for (CatSource v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static CatSource fromCode(int code) {
        for (CatSource v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum AccountType {
    CASH(0, "dinheiro"),
    BANK(1, "conta"),
    SAVINGS(2, "poupanca"),
    CARD(3, "cartao"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    AccountType(int code, String key) { this.code = code; this.key = key; }
    public static AccountType fromKey(String key) {
        if (key != null) for (AccountType v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static AccountType fromCode(int code) {
        for (AccountType v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum MemoryType {
    TRIP(0, "viagem"),
    PURCHASE(1, "compra"),
    EVENT(2, "evento"),
    DREAM(3, "sonho"),
    FACT(4, "fato"),
    COMMITMENT(5, "compromisso"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    MemoryType(int code, String key) { this.code = code; this.key = key; }
    public static MemoryType fromKey(String key) {
        if (key != null) for (MemoryType v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static MemoryType fromCode(int code) {
        for (MemoryType v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum MemoryState {
    PLANNING(0, "planejando"),
    SAVING(1, "guardando"),
    DONE(2, "concluido"),
    ARCHIVED(3, "arquivado"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    MemoryState(int code, String key) { this.code = code; this.key = key; }
    public static MemoryState fromKey(String key) {
        if (key != null) for (MemoryState v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static MemoryState fromCode(int code) {
        for (MemoryState v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum ActionType {
    INCOME(0, "entrada"),
    EXPENSE(1, "gasto"),
    BOX_SAVE(2, "caixinha_guardar"),
    BOX_WITHDRAW(3, "caixinha_retirar"),
    FIXED(4, "fixo"),
    COMMAND(5, "comando"),
    AMBIGUOUS(6, "ambiguo"),
    PLAN_BOX(7, "plano_caixinha"),
    MEMORY_DELETE(8, "memoria_apagar"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    ActionType(int code, String key) { this.code = code; this.key = key; }
    public static ActionType fromKey(String key) {
        if (key != null) for (ActionType v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static ActionType fromCode(int code) {
        for (ActionType v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum AmbiguityKind {
    NONE(0, ""),
    DIRECAO(1, "direcao"),
    VALORES_MESMA_CATEGORIA(2, "valores_mesma_categoria"),
    CATEGORIA(3, "categoria"),
    VALOR_SEM_CONTEXTO(4, "valor_sem_contexto"),
    CAIXINHA(5, "caixinha"),
    FIXO_VALOR(6, "fixo_valor"),
    DATA_INVALIDA(7, "data_invalida"),
    DATA_IMPRECISA(8, "data_imprecisa"),
    PARCELAS(9, "parcelas"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    AmbiguityKind(int code, String key) { this.code = code; this.key = key; }
    public static AmbiguityKind fromKey(String key) {
        if (key != null) for (AmbiguityKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static AmbiguityKind fromCode(int code) {
        for (AmbiguityKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum ResolveMode {
    NONE(0, ""),
    SUM(1, "soma"),
    SEPARATE(2, "separado"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    ResolveMode(int code, String key) { this.code = code; this.key = key; }
    public static ResolveMode fromKey(String key) {
        if (key != null) for (ResolveMode v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static ResolveMode fromCode(int code) {
        for (ResolveMode v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum CaixaSummaryKind {
    UNKNOWN(0, ""),
    SALE(1, "venda"),
    DAY(2, "dia"),
    MONTH(3, "mes");
    public final int code; public final String key;
    CaixaSummaryKind(int code, String key) { this.code = code; this.key = key; }
    public static CaixaSummaryKind fromKey(String key) {
        if (key != null) for (CaixaSummaryKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static CaixaSummaryKind fromCode(int code) {
        for (CaixaSummaryKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum PaymentKind {
    UNKNOWN(0, ""),
    CASH(1, "dinheiro"),
    PIX(2, "pix"),
    CARD(3, "cartao"),
    FIADO(4, "fiado");
    public final int code; public final String key;
    PaymentKind(int code, String key) { this.code = code; this.key = key; }
    public static PaymentKind fromKey(String key) {
        if (key != null) for (PaymentKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static PaymentKind fromCode(int code) {
        for (PaymentKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum HandlerKind {
    UNKNOWN(0, ""),
    POWER(1, "power"),
    CALC(2, "calc"),
    TEXT(3, "text");
    public final int code; public final String key;
    HandlerKind(int code, String key) { this.code = code; this.key = key; }
    public static HandlerKind fromKey(String key) {
        if (key != null) for (HandlerKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static HandlerKind fromCode(int code) {
        for (HandlerKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum IntentKind {
    UNKNOWN(0, ""),
    ACAO_ENTRADA(1, "acao_entrada"),
    ACAO_GASTO(2, "acao_gasto"),
    ACAO_GUARDAR(3, "acao_guardar"),
    ACAO_PAGAR_FIXO(4, "acao_pagar_fixo"),
    AGRADECIMENTO(5, "agradecimento"),
    AJUDA(6, "ajuda"),
    AJUDA_LANCAR(7, "ajuda_lancar"),
    AJUDA_PERFIL(8, "ajuda_perfil"),
    AJUDA_TEMA(9, "ajuda_tema"),
    CAIXINHA_SIMULACAO(10, "caixinha_simulacao"),
    CAIXINHA_STATUS(11, "caixinha_status"),
    CARTAO_FATURA(12, "cartao_fatura"),
    COMO_ESTA(13, "como_esta"),
    COMPARAR_CATEGORIAS(14, "comparar_categorias"),
    COMPARAR_MESES(15, "comparar_meses"),
    COMPARAR_PESSOAS(16, "comparar_pessoas"),
    CONCEITO_CAIXINHA(17, "conceito_caixinha"),
    CONCEITO_FIXO(18, "conceito_fixo"),
    CONCEITO_META(19, "conceito_meta"),
    CONFIRMACAO(20, "confirmacao"),
    CONTAS_SALDO(21, "contas_saldo"),
    DESPEDIDA(22, "despedida"),
    DIA_SEMANA(23, "dia_semana"),
    DIAS_SEM_GASTAR(24, "dias_sem_gastar"),
    ECONOMIZAR(25, "economizar"),
    ELOGIO(26, "elogio"),
    ENTRADAS(27, "entradas"),
    FATO_PESSOAL(28, "fato_pessoal"),
    FIXOS_STATUS(29, "fixos_status"),
    FIXOS_VENCIMENTO(30, "fixos_vencimento"),
    FLUXO_CAIXA(31, "fluxo_caixa"),
    FRUSTRACAO(32, "frustracao"),
    GASTOS_CATEGORIA(33, "gastos_categoria"),
    GASTOS_PESSOA(34, "gastos_pessoa"),
    GASTOS_TOTAL(35, "gastos_total"),
    INFORMAL_FINANCEIRO(36, "informal_financeiro"),
    LEMBRETE_CONFIG(37, "lembrete_config"),
    MAIOR_GASTO(38, "maior_gasto"),
    MEDIA(39, "media"),
    MELHOR_DIA_COMPRAS(40, "melhor_dia_compras"),
    MEMORIA_APAGAR(41, "memoria_apagar"),
    MEMORIA_CONSULTAR(42, "memoria_consultar"),
    MEMORIA_EDITAR(43, "memoria_editar"),
    MEMORIA_ESQUECER(44, "memoria_esquecer"),
    MEMORIA_LISTAR(45, "memoria_listar"),
    MEMORIA_SALVAR(46, "memoria_salvar"),
    MES_MAIS_CARO(47, "mes_mais_caro"),
    META(48, "meta"),
    MOTIVACAO(49, "motivacao"),
    NEGACAO(50, "negacao"),
    ORCAMENTO_CATEGORIA(51, "orcamento_categoria"),
    PERDIDO(52, "perdido"),
    PIADA(53, "piada"),
    PLANEJAMENTO(54, "planejamento"),
    PLANEJAMENTO_RETOMAR(55, "planejamento_retomar"),
    PLANO_CAIXINHA(56, "plano_caixinha"),
    PLANO_COMPRA(57, "plano_compra"),
    PLANO_EVENTO(58, "plano_evento"),
    PLANO_SEGURAR(59, "plano_segurar"),
    PLANO_SONHO(60, "plano_sonho"),
    PLANO_VIAGEM(61, "plano_viagem"),
    POSSO_GASTAR(62, "posso_gastar"),
    PROJECAO(63, "projecao"),
    QUEM_E_VOCE(64, "quem_e_voce"),
    RESUMO(65, "resumo"),
    SALDO(66, "saldo"),
    SAUDACAO(67, "saudacao"),
    SEMANA_GASTO(68, "semana_gasto"),
    ULTIMOS(69, "ultimos");
    public final int code; public final String key;
    IntentKind(int code, String key) { this.code = code; this.key = key; }
    public static IntentKind fromKey(String key) {
        if (key != null) for (IntentKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static IntentKind fromCode(int code) {
        for (IntentKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum PowerKey {
    UNKNOWN(0, ""),
    ACELERACAO(1, "aceleracao"),
    ALERTA_ALTO(2, "alerta_alto"),
    ANOMALIA(3, "anomalia"),
    ASSINATURAS(4, "assinaturas"),
    ASSINATURAS_TOTAL(5, "assinaturas_total"),
    CAT_CAIU(6, "cat_caiu"),
    CAT_FREQUENTE(7, "cat_frequente"),
    CAT_SEM_GASTO(8, "cat_sem_gasto"),
    CAT_SUBIU(9, "cat_subiu"),
    CENARIO_CORTE(10, "cenario_corte"),
    CENARIO_RENDA(11, "cenario_renda"),
    COMPARAR_ANOS(12, "comparar_anos"),
    COMPARAR_SEMANAS(13, "comparar_semanas"),
    CONCENTRACAO(14, "concentracao"),
    DESC_FREQUENTE(15, "desc_frequente"),
    DESC_MAIOR_TOTAL(16, "desc_maior_total"),
    DIA_MAIOR(17, "dia_maior"),
    DIA_MENOR(18, "dia_menor"),
    DIA_UTIL(19, "dia_util"),
    DIAS_SALDO(20, "dias_saldo"),
    DIVIDA_TOTAL(21, "divida_total"),
    DUPLICADOS(22, "duplicados"),
    ENTRADA_PESSOA(23, "entrada_pessoa"),
    ESTORNOS(24, "estornos"),
    FATURAS_TOTAL(25, "faturas_total"),
    FIM_SEMANA(26, "fim_semana"),
    FIXOS_PCT(27, "fixos_pct"),
    FLUXO_ENTRADA(28, "fluxo_entrada"),
    FLUXO_SAIDA(29, "fluxo_saida"),
    FLUXO_SOBRA(30, "fluxo_sobra"),
    FONTE_RENDA(31, "fonte_renda"),
    FREQ_CATEGORIA(32, "freq_categoria"),
    GASTO_FORMIGA(33, "gasto_formiga"),
    LEMBRETE_PROXIMO(34, "lembrete_proximo"),
    LIMITE_TOTAL(35, "limite_total"),
    LIMITE_USO(36, "limite_uso"),
    MAIOR_ENTRADA(37, "maior_entrada"),
    MEDIA_CATEGORIA(38, "media_categoria"),
    MEDIA_DIARIA(39, "media_diaria"),
    MEDIA_MENSAL(40, "media_mensal"),
    MEDIA_SEMANAL(41, "media_semanal"),
    MEDIANA(42, "mediana"),
    MELHOR_MES(43, "melhor_mes"),
    MELHORAR_CAT(44, "melhorar_cat"),
    MEMORIA_QTD(45, "memoria_qtd"),
    MENOR_ENTRADA(46, "menor_entrada"),
    MENOR_GASTO(47, "menor_gasto"),
    MESES_RESERVA(48, "meses_reserva"),
    META_RITMO(49, "meta_ritmo"),
    META_TEMPO(50, "meta_tempo"),
    NOTA(51, "nota"),
    ORCAMENTO_ESTOURADO(52, "orcamento_estourado"),
    ORCAMENTO_RESTANTE(53, "orcamento_restante"),
    ORCAMENTO_RITMO(54, "orcamento_ritmo"),
    OUTROS_PCT(55, "outros_pct"),
    PARCELAS_FUTURAS(56, "parcelas_futuras"),
    PESSOA_PCT(57, "pessoa_pct"),
    PIOR_MES(58, "pior_mes"),
    PIX_ENTRADA(59, "pix_entrada"),
    PIX_SAIDA(60, "pix_saida"),
    PLANO_ATRASADO(61, "plano_atrasado"),
    PLANO_PERTO(62, "plano_perto"),
    PLANOS_RESUMO(63, "planos_resumo"),
    PROJECAO_3M(64, "projecao_3m"),
    PROJECAO_ANO(65, "projecao_ano"),
    PROJECAO_DETALHE(66, "projecao_detalhe"),
    QTD_ENTRADAS(67, "qtd_entradas"),
    QTD_GASTOS(68, "qtd_gastos"),
    QTD_LANCAMENTOS(69, "qtd_lancamentos"),
    QUEIMA(70, "queima"),
    RECORRENTES(71, "recorrentes"),
    RENDA_MEDIA(72, "renda_media"),
    RENDIMENTOS(73, "rendimentos"),
    SALDO_CONTAS(74, "saldo_contas"),
    SALDO_PESSOA(75, "saldo_pessoa"),
    SAQUES(76, "saques"),
    SAUDE_RESUMO(77, "saude_resumo"),
    SEMANAS_MES(78, "semanas_mes"),
    SEQUENCIA(79, "sequencia"),
    SOBRA_MEDIA(80, "sobra_media"),
    TAXA_POUPANCA(81, "taxa_poupanca"),
    TAXAS(82, "taxas"),
    TENDENCIA(83, "tendencia"),
    TICKET_MEDIO(84, "ticket_medio"),
    TRANSFERENCIAS(85, "transferencias"),
    VARIAVEIS_PCT(86, "variaveis_pct"),
    VENCE_HOJE(87, "vence_hoje"),
    VENCE_SEMANA(88, "vence_semana"),
    VENCIDAS(89, "vencidas"),
    VENCIMENTOS(90, "vencimentos");
    public final int code; public final String key;
    PowerKey(int code, String key) { this.code = code; this.key = key; }
    public static PowerKey fromKey(String key) {
        if (key != null) for (PowerKey v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static PowerKey fromCode(int code) {
        for (PowerKey v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum CalcKey {
    UNKNOWN(0, ""),
    ACRESCIMO(1, "acrescimo"),
    CONVERSAO(2, "conversao"),
    DESCONTO(3, "desconto"),
    DIAS_ENTRE(4, "dias_entre"),
    DIVIDIR(5, "dividir"),
    ECONOMIA_CORTE(6, "economia_corte"),
    EQUILIBRIO(7, "equilibrio"),
    JUROS_COMPOSTOS(8, "juros_compostos"),
    JUROS_SIMPLES(9, "juros_simples"),
    MARGEM(10, "margem"),
    META_MENSAL(11, "meta_mensal"),
    PARCELA(12, "parcela"),
    PORCENTAGEM(13, "porcentagem"),
    PRECO_FREELA(14, "preco_freela"),
    REGRA72(15, "regra72"),
    RENDA_EXTRA_CALC(16, "renda_extra_calc"),
    RESERVA_CALC(17, "reserva_calc"),
    SALARIO_DIA(18, "salario_dia"),
    SALARIO_HORA(19, "salario_hora"),
    TEMPO_META(20, "tempo_meta");
    public final int code; public final String key;
    CalcKey(int code, String key) { this.code = code; this.key = key; }
    public static CalcKey fromKey(String key) {
        if (key != null) for (CalcKey v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static CalcKey fromCode(int code) {
        for (CalcKey v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}

enum PeriodKind {
    NONE(0, ""), HOJE(1, "hoje"), ONTEM(2, "ontem"), SEMANA(3, "semana"),
    SEMANA_PASSADA(4, "semana_passada"), MES(5, "mes"), MES_PASSADO(6, "mes_passado"),
    DIAS_30(7, "30dias"), ANO(8, "ano"), MES_NOMEADO(9, "mes_nome"),
    SEMANA_RETRASADA(10, "semana_retrasada"), MES_RETRASADO(11, "mes_retrasado"),
    DIAS_7(12, "7dias"), DIAS_15(13, "15dias"), DIAS_60(14, "60dias"),
    DIAS_90(15, "90dias"), DIAS_365(16, "365dias"), ANO_PASSADO(17, "ano_passado"),
    UNKNOWN(99, "");
    public final int code; public final String key;
    PeriodKind(int code, String key) { this.code = code; this.key = key; }
    public static PeriodKind fromKey(String key) {
        if (key != null) for (PeriodKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static PeriodKind fromCode(int code) {
        for (PeriodKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum ThemeMode {
    SYSTEM(0, "system"), LIGHT(1, "light"), DARK(2, "dark"), UNKNOWN(99, "");
    public final int code; public final String key;
    ThemeMode(int code, String key) { this.code = code; this.key = key; }
    public static ThemeMode fromKey(String key) {
        if (key != null) for (ThemeMode v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static ThemeMode fromCode(int code) {
        for (ThemeMode v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum DialogueStage {
    NONE(0, ""), AWAITING_DATE(1, "awaiting_date"),
    AWAITING_BUDGET(2, "awaiting_budget"), AWAITING_BOX(3, "awaiting_box"), UNKNOWN(99, "");
    public final int code; public final String key;
    DialogueStage(int code, String key) { this.code = code; this.key = key; }
    public static DialogueStage fromKey(String key) {
        if (key != null) for (DialogueStage v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static DialogueStage fromCode(int code) {
        for (DialogueStage v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum ReactionKind {
    ENTRADA(1, "entrada"), GASTO(2, "gasto"), TRANSFERENCIA(3, "transferencia"),
    CAIXINHA(4, "caixinha"), META(5, "meta"), RETIRADA(6, "retirada"),
    ERRO(7, "erro"), SYNC_OK(8, "sync_ok"), SYNC_ERRO(9, "sync_erro"), UNKNOWN(99, "");
    public final int code; public final String key;
    ReactionKind(int code, String key) { this.code = code; this.key = key; }
    public static ReactionKind fromKey(String key) {
        if (key != null) for (ReactionKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static ReactionKind fromCode(int code) {
        for (ReactionKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum TabKind {
    HOME(0, "home"), HISTORY(1, "history"), STATS(2, "stats"),
    ASSISTANT(3, "assistant"), PROFILE(4, "profile"), UNKNOWN(99, "");
    public final int code; public final String key;
    TabKind(int code, String key) { this.code = code; this.key = key; }
    public static TabKind fromKey(String key) {
        if (key != null) for (TabKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static TabKind fromCode(int code) {
        for (TabKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum ComparativeFamily {
    NONE(0, ""), PESSOA(1, "pessoa"), CATEGORIA(2, "categoria"), DIA(3, "dia"),
    MES(4, "mes"), CAIXINHA(5, "caixinha"), CONTA(6, "conta"), UNKNOWN(99, "");
    public final int code; public final String key;
    ComparativeFamily(int code, String key) { this.code = code; this.key = key; }
    public static ComparativeFamily fromKey(String key) {
        if (key != null) for (ComparativeFamily v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static ComparativeFamily fromCode(int code) {
        for (ComparativeFamily v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum BoxIcon {
    TARGET(0, "target"), PLANE(1, "plane"), HOUSE(2, "house"), CART(3, "cart"),
    PLAY(4, "play"), WALLET(5, "wallet"), SPARK(6, "spark"), UNKNOWN(99, "");
    public final int code; public final String key;
    BoxIcon(int code, String key) { this.code = code; this.key = key; }
    public static BoxIcon fromKey(String key) {
        if (key != null) for (BoxIcon v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static BoxIcon fromCode(int code) {
        for (BoxIcon v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
/**
 * Categorias conhecidas viram índice numérico uma única vez, ao atribuir
 * (setCat). Categoria personalizada continua texto exibido/persistido e
 * cai em CUSTOM; a lógica interna só compara o enum, nunca normaliza de
 * novo a cada leitura. Sem HashMap de string em caminho quente: fromKey
 * roda na borda/atribuição, não na comparação.
 */
enum CategoryKind {
    CUSTOM(0, ""), SALARIO_FREELA(1, "Salário/Freela"), MERCADO(2, "Mercado"),
    ALIMENTACAO_DELIVERY(3, "Alimentação/Delivery"), TRANSPORTE(4, "Transporte"),
    MORADIA(5, "Moradia"), CONTAS(6, "Contas"), STREAMING(7, "Streaming/Assinaturas"),
    COMPRAS_ONLINE(8, "Compras online"), LAZER(9, "Lazer"), SAUDE(10, "Saúde"),
    BELEZA(11, "Beleza"), EDUCACAO(12, "Educação"), TAXAS(13, "Taxas"),
    JOGOS_DE_AZAR(14, "Jogos de azar"), DIVIDAS(15, "Dívidas e financiamentos"),
    RENDIMENTOS(16, "Rendimentos"), OUTROS(17, "Outros"), AJUSTE(18, "Ajuste"),
    MOVIMENTACAO_INTERNA(19, "Movimentação interna"), ESTORNO(20, "Estorno"),
    CARTAO_CREDITO(21, "Cartão de crédito"), FINANCIAMENTO(22, "Financiamento"),
    SAQUE(23, "Saque"), CAIXINHA(24, "Caixinha"), UNKNOWN(99, "");
    public final int code; public final String key;
    CategoryKind(int code, String key) { this.code = code; this.key = key; }
    public static CategoryKind fromKey(String key) {
        if (key != null) for (CategoryKind v : values()) if (v.key.equals(key)) return v;
        return CUSTOM; }
    public static CategoryKind fromCode(int code) {
        for (CategoryKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum SyncStatus {
    JA_EXISTIA(0, "ja_existia"), CRIADO(1, "criado"), ATUALIZADO(2, "atualizado"), UNKNOWN(99, "");
    public final int code; public final String key;
    SyncStatus(int code, String key) { this.code = code; this.key = key; }
    public static SyncStatus fromKey(String key) {
        if (key != null) for (SyncStatus v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static SyncStatus fromCode(int code) {
        for (SyncStatus v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum CaixaLineKind {
    UNKNOWN(0, ""), DINHEIRO(1, "dinheiro"), PIX(2, "pix"), CARTAO(3, "cartao"),
    FIADO(4, "fiado"), COGS(5, "cogs"), EXPENSES(6, "expenses"), FEES(7, "fees"),
    TAX(8, "tax"), RESULTADO(9, "resultado");
    public final int code; public final String key;
    CaixaLineKind(int code, String key) { this.code = code; this.key = key; }
    public static CaixaLineKind fromKey(String key) {
        if (key != null) for (CaixaLineKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static CaixaLineKind fromCode(int code) {
        for (CaixaLineKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
/**
 * Mês como número, não texto: dezembro é 12 (mês 1..12) e a chave de
 * mês/ano é ano*12+(mês-1), um inteiro só. A string "2026-12" existe
 * apenas no JSON salvo; parseKey converte uma vez na leitura e
 * keyString converte uma vez na escrita. Comparar mês é 12 == 12.
 */
final class MonthKeys {
    private MonthKeys() { }
    static int encode(int year, int month1to12) { return year * 12 + (month1to12 - 1); }
    static int yearOf(int key) { return key / 12; }
    static int monthOf(int key) { return key % 12 + 1; }
    static int parseKey(String s) {
        if (s == null) return -1;
        int dash = s.indexOf('-');
        if (dash <= 0) return -1;
        try {
            int y = Integer.parseInt(s.substring(0, dash));
            int m = Integer.parseInt(s.substring(dash + 1));
            if (m < 1 || m > 12) return -1;
            return encode(y, m);
        } catch (NumberFormatException e) { return -1; }
    }
    static String keyString(int key) { return yearOf(key) + "-" + monthOf(key); }
}

/** Dia como inteiro AAAAMMDD; "2026-12-31" só no JSON salvo. */
final class DayKeys {
    private DayKeys() { }
    static int encode(int year, int month1to12, int day) {
        return year * 10000 + month1to12 * 100 + day; }
    static int parseKey(String s) {
        if (s == null || s.length() != 10) return 0;
        try {
            int y = Integer.parseInt(s.substring(0, 4));
            int m = Integer.parseInt(s.substring(5, 7));
            int d = Integer.parseInt(s.substring(8, 10));
            if (m < 1 || m > 12 || d < 1 || d > 31) return 0;
            return encode(y, m, d);
        } catch (NumberFormatException e) { return 0; }
    }
    static String keyString(int key) {
        if (key <= 0) return "";
        int y = key / 10000, m = (key / 100) % 100, d = key % 100;
        return y + "-" + (m < 10 ? "0" : "") + m + "-" + (d < 10 ? "0" : "") + d;
    }
}

enum CatConfidence {
    NONE(0, "nenhuma"), MEDIUM(1, "media"), HIGH(2, "alta"), UNKNOWN(99, "");
    public final int code; public final String key;
    CatConfidence(int code, String key) { this.code = code; this.key = key; }
    public static CatConfidence fromKey(String key) {
        if (key != null) for (CatConfidence v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static CatConfidence fromCode(int code) {
        for (CatConfidence v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}

/**
 * Tags internas conhecidas como bits numéricos. A string de tags continua
 * persistida/exibida e tags livres do usuário continuam texto; a máscara
 * é calculada uma vez na atribuição (setTags) e a lógica quente testa
 * bit, sem contains de string a cada leitura.
 */
enum TagKind {
    OPEN_FINANCE(0, "open-finance"), MOVIMENTACAO_INTERNA(1, "movimentacao-interna"),
    CONTA_PROPRIA(2, "conta-propria"), PAGAMENTO_FATURA(3, "pagamento-fatura"),
    ESTORNO(4, "estorno"), ESTORNO_PAR(5, "estorno-par"), SAQUE(6, "saque"),
    DIVIDA_EXTERNA(7, "divida-externa"), RENDIMENTO(8, "rendimento"),
    RENDIMENTO_COFRINHO(9, "rendimento-cofrinho"),
    COFRINHO_FORA_ENTRADAS(10, "cofrinho-fora-entradas"),
    RESGATE_COFRINHO(11, "resgate-cofrinho"),
    APLICACAO_COFRINHO(12, "aplicacao-cofrinho"),
    CONFIRMAR_RENDIMENTO(13, "confirmar-rendimento"),
    DUPLICADO_PENDENTE(14, "duplicado-pendente"),
    PENDENTE_FUTURO(15, "pendente-futuro"), FINANCIAMENTO(16, "financiamento"),
    CONFIRMAR_DIVIDA(17, "confirmar-divida"),
    INSTITUICAO_FINANCEIRA(18, "instituicao-financeira"),
    EMPRESTIMO_ENTRADA(19, "emprestimo-entrada"), TRANSFERENCIA(20, "transferencia"),
    CARTAO(21, "cartao"), AJUSTE_SALDO(22, "ajuste-saldo"),
    CONCILIADO_BANCO(23, "conciliado-banco"),
    CONFIRMAR_CONCILIACAO(24, "confirmar-conciliacao");
    public final int code; public final String key; public final int bit;
    TagKind(int code, String key) { this.code = code; this.key = key; this.bit = 1 << code; }
    public static int maskOf(String tags) {
        if (tags == null || tags.isEmpty()) return 0;
        int mask = 0;
        for (TagKind v : values()) if (tags.contains(v.key)) mask |= v.bit;
        return mask;
    }
    public static boolean has(int mask, TagKind v) { return (mask & v.bit) != 0; }
}
enum PluggyStatus {
    UNKNOWN(0, ""), POSTED(1, "POSTED"), PENDING(2, "PENDING");
    public final int code; public final String key;
    PluggyStatus(int code, String key) { this.code = code; this.key = key; }
    public static PluggyStatus fromKey(String key) {
        if (key != null) for (PluggyStatus v : values())
            if (v.key.equalsIgnoreCase(key)) return v;
        return UNKNOWN; }
    public static PluggyStatus fromCode(int code) {
        for (PluggyStatus v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum PluggyAccountKind {
    UNKNOWN(0, ""), BANK(1, "BANK"), CREDIT(2, "CREDIT");
    public final int code; public final String key;
    PluggyAccountKind(int code, String key) { this.code = code; this.key = key; }
    public static PluggyAccountKind fromKey(String key) {
        if (key != null) for (PluggyAccountKind v : values())
            if (v.key.equalsIgnoreCase(key)) return v;
        return UNKNOWN; }
    public static PluggyAccountKind fromCode(int code) {
        for (PluggyAccountKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}

/** Sinais do operationType externo como bits, calculados uma vez na borda. */
enum OpFlag {
    TARIFA(0), ENCARGOS(1), RENDIMENTO(2), FOLHA(3), ESTORNO(4), FATURA(5),
    CREDITO(6), RESGATE(7), APLICACAO(8), SAQUE(9), YIELD(10);
    public final int code; public final int bit;
    OpFlag(int code) { this.code = code; this.bit = 1 << code; }
    public static boolean has(int mask, OpFlag v) { return (mask & v.bit) != 0; }
}

enum OfferKind {
    NONE(0, ""), PLANO_SEGURAR(1, "plano_segurar"),
    ACOMPANHAR_RITMO(2, "acompanhar_ritmo"), RESUMO_MES(3, "resumo_mes"),
    DETALHE_FIXOS(4, "detalhe_fixos"), ONDE_FOI(5, "onde_foi"),
    DETALHE_CATEGORIA(6, "detalhe_categoria"), RITMO_PLANO(7, "ritmo_plano"),
    RETOMAR_PLANO(8, "retomar_plano"), SUGESTOES(9, "sugestoes"),
    LEMBRETE_PAGAR(10, "lembrete_pagar"), UNKNOWN(99, "");
    public final int code; public final String key;
    OfferKind(int code, String key) { this.code = code; this.key = key; }
    public static OfferKind fromKey(String key) {
        if (key != null) for (OfferKind v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static OfferKind fromCode(int code) {
        for (OfferKind v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum ReminderFreq {
    TWICE_WEEK(0, "2x"), WEEKLY(1, "semanal"), DAILY(2, "diario"), UNKNOWN(99, "");
    public final int code; public final String key;
    ReminderFreq(int code, String key) { this.code = code; this.key = key; }
    public static ReminderFreq fromKey(String key) {
        if (key != null) for (ReminderFreq v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static ReminderFreq fromCode(int code) {
        for (ReminderFreq v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum StatsPeriod {
    MONTH(0, "mes"), LAST_MONTH(1, "mes_passado"), MONTHS_3(2, "3meses"),
    YEAR(3, "ano"), ALL(4, "tudo"), UNKNOWN(99, "");
    public final int code; public final String key;
    StatsPeriod(int code, String key) { this.code = code; this.key = key; }
    public static StatsPeriod fromKey(String key) {
        if (key != null) for (StatsPeriod v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static StatsPeriod fromCode(int code) {
        for (StatsPeriod v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum CaixaResultStatus {
    UNKNOWN(0, ""), INVALIDO(1, "invalido"), NAO_LIGADO(2, "nao_ligado"),
    DESATIVADO(3, "desativado"), CRIADO(4, "criado"),
    ATUALIZADO(5, "atualizado"), JA_EXISTIA(6, "ja_existia");
    public final int code; public final String key;
    CaixaResultStatus(int code, String key) { this.code = code; this.key = key; }
    public static CaixaResultStatus fromKey(String key) {
        if (key != null) for (CaixaResultStatus v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static CaixaResultStatus fromCode(int code) {
        for (CaixaResultStatus v : values()) if (v.code == code) return v;
        return UNKNOWN; }
    public static CaixaResultStatus fromSync(SyncStatus s) {
        if (s == SyncStatus.CRIADO) return CRIADO;
        if (s == SyncStatus.ATUALIZADO) return ATUALIZADO;
        if (s == SyncStatus.JA_EXISTIA) return JA_EXISTIA;
        return UNKNOWN; }
}

enum GenerativeTopic {
    NONE(0, ""), SOCIAL(1, "social"), MOTIVACAO(2, "motivacao"),
    FINANCAS(3, "financas"), EXPLICACAO(4, "explicacao"), UNKNOWN(99, "");
    public final int code; public final String key;
    GenerativeTopic(int code, String key) { this.code = code; this.key = key; }
    public static GenerativeTopic fromKey(String key) {
        if (key != null) for (GenerativeTopic v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static GenerativeTopic fromCode(int code) {
        for (GenerativeTopic v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
enum RecategorizeScope {
    ONLY(0, "only"), NEXT(1, "next"), BOTH(2, "both"), UNKNOWN(99, "");
    public final int code; public final String key;
    RecategorizeScope(int code, String key) { this.code = code; this.key = key; }
    public static RecategorizeScope fromKey(String key) {
        if (key != null) for (RecategorizeScope v : values()) if (v.key.equals(key)) return v;
        return UNKNOWN; }
    public static RecategorizeScope fromCode(int code) {
        for (RecategorizeScope v : values()) if (v.code == code) return v;
        return UNKNOWN; }
}
