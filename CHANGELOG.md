# Changelog

## 1.9.0 (versionCode 43) — 2027-01-01
- Evolução arquitetural do Bibo: um espaço de decisão só. As 65
  intenções históricas e as 205 da expansão (269 nomes únicos +
  fora de domínio) passam a ser decididas por um classificador
  unificado treinado em CPU (linear hasheado tipo fastText,
  palavra uni/bigrama + char 3-5 gramas, 8.192 buckets,
  2.212.110 parâmetros, pesos INT8 por linha, asset de
  2.250.748 bytes, formato próprio BIBU v3, probabilidade
  calibrada por temperatura; venceu embedding médio e MLP nos
  mesmos dados). Acaba o roubo de rota por ordem de execução:
  "como tá meu saldo?" não vira duração e "posso gastar 200
  reais por favor" não vira câmbio. `wideMargin` não aceita mais
  score negativo sem evidência positiva.
- Medido em dev independente (30.881 frases, moldes disjuntos do
  treino, vazamento zero): rota 1.8.3 com 81,60% de acurácia e
  macro-F1 0,8350; unificado 94,89% e 0,9505; rota arbitrada
  94,74% e 0,9511. ECE 0,0073. Latência JVM do unificado p50
  0,041 ms. Paráfrases livres escritas à mão (48): 35,4% na
  1.8.3, 75,0% na rota 1.9.0. Fuzz metamórfico de 100 mil variantes:
  estabilidade de intenção 98,60%.
- Normalização leve que preserva significado (padaria,
  supermercado, almoço, restaurante, delivery, poupança, reserva,
  investimento e objetivo não colapsam; "me fala meu saldo" não
  vira "me oi meu saldo"). A normalização antiga ganhou
  representação dupla para os conceitos que ela apagava.
- Frame semântico com modalidade (pergunta, relato, comando,
  hipótese, desejo, correção, cancelamento), direção, negação e
  confiança necessária por risco da ação. Desejo com valor
  ("queria gastar 200") não propõe lançamento; oferece simulação.
- Verificador de fatos: trecho gerado com valor fora dos fatos
  autorizados é descartado; fato financeiro continua vindo só do
  motor determinístico.
- Aprendizado personalizado por protótipos estruturados, isolado
  por perfil, só de correção confirmada, influência limitada,
  editável e reversível no Perfil, sem backpropagation no
  aparelho e sem aprender de resposta do próprio modelo.
- Performance: GRU sem ordenar o vocabulário por token (seleção
  parcial top-k e buffers reutilizados); parser informal com
  cache de regex pré-compiladas.
- Treino reproduzível em `training/bibo_v19/` (dados, seeds,
  candidatos, baseline, bateria congelada com hash e limites
  honestos no README da pasta). Sem dado pessoal no treino.
- Testes: suítes existentes verdes mais `BiboUnifiedTest`
  (25 verificações). Dezembro intacto.

## 1.8.3 (versionCode 42) — 2026-12-31
- Correções de regressões da 1.8.2 encontradas em bateria
  independente. Associação temporal bidirecional: marcador depois
  do valor/categoria fecha a cláusula anterior e antes do verbo
  abre a seguinte, considerando tempo próprio de cada ação
  ("recebi 500 ontem e paguei 200 hoje" e "recebi 1000 ontem
  paguei 250 de aluguel hoje" respeitam as duas datas). Bateria
  combinatória de 648 permutações de posição do marcador passa
  inteira, validando o timestamp final da projeção.
- Identidade semântica por rótulo textual: exclusividade,
  negação e exceção resolvem pela identidade da ação ("padaria"),
  não só pela categoria normalizada onde padaria e mercado caem
  juntos. "Só registra a padaria" mantém só a padaria e "não
  lança o mercado" suprime o mercado, preservando a padaria.
- Performance: atribuição valor-categoria é programação dinâmica
  O(n x m) em valores x categorias — não linear. Documentado no
  código; distância de cada célula virou O(1) por índice de token
  (antes substring+split por célula) e as matrizes de custo
  viraram linhas rolantes O(m), restando O(n x m) bytes da tabela
  de escolhas. Benchmark JVM: parse de lista de 50 gastos
  ~7,8 ms/frase.
- Reprodutibilidade: geradores e seeds das baterias de fuzz no
  repositório (`tests/FuzzBatteries.java`, guia em
  `tests/FUZZ.md`). Rodada ampliada executada: 300.648 casos
  (648 temporais exaustivos + 100 mil informais + 100 mil de
  identidade + 100 mil numéricos), 0 falhas.
- Conciliação Meu Caixa x Open Finance (`Reconcile.java`): banco
  é a fonte da movimentação efetiva, Caixa é a fonte comercial,
  Bolso vincula sem duplicar. Vínculo automático só com soma
  exata, conta mapeada, sinal de forma de pagamento e unicidade;
  ambíguo pede confirmação no extrato e os dois lados continuam
  contando. Linha conciliada da loja sai de fluxo e saldo, o
  crédito do banco carrega categoria/tags da loja, metadados das
  duas origens preservados, par rejeitado nunca é re-sugerido e
  cartão concilia pela liquidação líquida de taxas. Nunca
  deduplica só por valor e data.
- Testes: 1.581 verificações, 0 falhas, mais a bateria de fuzz
  acima. Dezembro intacto: recebido R$ 2.981,75, gasto
  R$ 2.346,15, sobrou R$ 635,60, saldo R$ 1,23.

## 1.8.2 (versionCode 41) — 2026-12-31
- Correção estrutural da linguagem financeira após bateria externa
  de testes de borda na 1.8.1. Associação temporal individual por
  posição semântica do marcador (antes do verbo abre a cláusula da
  ação, com ou sem vírgula/conector; no fim fecha a anterior):
  bateria combinatória de 162 combinações de verbos e períodos
  passa inteira, incluindo "ontem recebi 500 hoje paguei 200".
- Projeção centralizada em `FinanceProjection.java` (classe pura):
  confirmados e pendentes somam pelo mesmo critério de período,
  categoria, perfil, conta e natureza; saldo acumulado, resultado
  do período e disponibilidade são respostas distintas. Receita de
  dezembro não alimenta o resultado de janeiro.
- Calendário estrito em `FinanceTime.java`: 29/02/2026 e 31/04 não
  existem e pedem esclarecimento, sem deslocar o dia; últimos 30
  dias são 30 dias de calendário com fim exclusivo; período passado
  sem dia ("mês passado") pergunta o dia em vez de lançar hoje.
  Relógio injetável para testes de virada de mês/ano.
- Negação com alcance: "não registra nada" e "nenhum dos dois"
  cancelam tudo, "só registra a farmácia" mantém só a farmácia,
  "quer dizer 35" corrige o valor preservando a categoria.
- Entidades numéricas antes da ação: quantidade ("2 cafés por 12"),
  horário (14:30), percentual, prazo e identificador nunca viram
  dinheiro; "3 parcelas de 50" pergunta total ou uma parcela e a
  contagem nunca registra R$ 3.
- Hipótese é simulação sem proposta ("se eu gastar 50 quanto
  sobra?"); devolução/estorno/reembolso invertem a direção no
  contexto ("recebi 500 mas devolvi 100" não são duas entradas).
- Dezembro intacto: recebido R$ 2.981,75, gasto R$ 2.346,15,
  sobrou R$ 635,60.
- Auditoria profunda na mesma versão: valor por extenso completo
  ("mil e meio", "vinte e cinco e cinquenta" = 25,50), decimal com
  ponto ("1000.50"), preço unitário ("2 camisetas de 30 cada" = 60),
  metade/percentual de valor citado, contexto de saldo sem duplicar,
  cadeia de autocorreção, seleção posicional ("cancela só o
  último", "tudo menos aluguel", "já lancei o primeiro"), letras
  repetidas, semana/mês retrasado e últimos 7/15/60/90/365 dias,
  mensagem gigante sem estourar pilha. BiboCalc com número
  brasileiro de verdade e papel pelo contexto (desconto, parcela,
  margem negativa, regra dos 72, taxa ao ano, overflow recusado).
  Gate das 205 intenções recalibrado por cobertura/margem e
  continuação acentuada do multi-intenção corrigida. Padrões de
  categoria/verbo pré-compilados.
- Motor financeiro auditado com dados sintéticos: leitura incompleta
  por teto de páginas não avança o checkpoint (teto 20 -> 200),
  lançamento sem id separa débito de crédito no hash, estorno
  parcial abate o mês na categoria do gasto, categoria manual
  remove a tag de estorno, moeda estrangeira não conta como real,
  data inexistente da API não rola de mês, JSON profundo é
  rejeitado sem derrubar a sincronização, tolerância do Caixa
  volta a 1 real e resumo não apaga linha de outro fechamento.

## 1.8.1 (versionCode 40) — 2026-12-31
- Refatoração de tipagem, a pedido do Fernando: tipo/kind/estado/
  categoria/direção/origem internos deixam de ser string comparada com
  equals e viram enums Java com código numérico explícito e estável
  (`Types.java`), incluindo `AmbiguityKind.DIRECAO` e
  `AmbiguityKind.VALORES_MESMA_CATEGORIA` comparados com `==`.
  String fica só na borda (JSON salvo, backup, descrição do banco,
  texto exibido, asset do modelo), convertida uma vez na entrada e
  uma vez na saída; valor desconhecido de versão futura é preservado
  na chave original e não some. Mês circula como número (dezembro =
  12), chave "2026-12" só existe no JSON; tags internas e
  operationType do Pluggy viram bits numéricos calculados uma vez.
  Nenhuma regra, resposta, classificação ou total de dezembro muda
  (recebido R$ 2.981,75, gasto R$ 2.346,15, sobrou R$ 635,60).
- Quatro correções do InformalFinance de testes externos da 1.8.0,
  generalizáveis: tempo individual por ação (ontem/hoje/anteontem/
  amanhã/dia da semana/data explícita/herdado), negação, cancelamento
  e já registrado sem proposta indevida e sem bloquear a ação vizinha,
  vocabulário cotidiano (almoço, janta, café, lanche, marmita...) e
  vocativos/cortesias ("Bibo, me diz, por favor, quanto tenho
  disponível" responde o saldo). Supressão nunca é silenciosa.
- Performance medida antes de otimizar (benchmark JVM reproduzível
  `tests/PerfBenchmark.java`, 1k/10k/100k lançamentos): índice de mês
  por aritmética sem alocar Calendar por lançamento, mês-alvo e
  configurações de fluxo calculados uma vez por agregação, regex de
  normalização pré-compiladas e busca sem re-dividir a consulta por
  lançamento. Agregação da home em 100k: 128,0 ms -> 58,5 ms e
  178,5 MB -> 3,7 MB alocados na JVM da VM (não é medição no A54).
- Testes: suítes existentes verdes, `InformalFinanceTest` 81 -> 134
  verificações e regressão nova `TypesTest` (38) de dado antigo,
  código desconhecido, mês numérico e bits de tag/operação.

## 1.8.0 (versionCode 39) — 2026-12-31
- Bibo entende linguagem informal brasileira, a pedido do Fernando:
  novo parser leve e offline (`InformalFinance.java`, lógica pura
  testável, sem modelo maior e sem internet) detecta várias ações
  financeiras numa frase só, mesmo sem conector ("recebi 500 paguei
  200 quanto sobrou" vira entrada, gasto e pergunta), verbo implícito
  ("50 no mercado", "mercado 50 farmácia 30", "recebi 900 aluguel 650
  mercado 120 qnt sobrou") e múltiplos valores associados a categorias
  diferentes por atribuição global valor-categoria ("gastei 25 no
  mercado e mais 30 na farmácia" não mistura Mercado com Farmácia).
  Cada ação entra na fila de confirmação já existente, na ordem, e a
  pergunta final é respondida com projeção condicional clara ("se
  confirmar tudo, sobram..."), sem fingir que já lançou.
- Abreviações expandidas antes da classificação sem destruir valor,
  nome ou categoria: qnt, qto, hj, tbm, tb, pq, vc, dps, agr, msm,
  pra, pro, tá, tô, obg, vlw, pfv, qnd, ond, cmg. Cortesia ("por
  favor", "obrigado", "valeu bibo") vira parte social da resposta e
  não rouba mais a ação nem a pergunta ("obrigado bibo qnt sobrou
  esse mes" responde a sobra). Lista de categorias continua intenção
  única ("quanto gastei com mercado, padaria e farmácia esse mês?"),
  milhar/decimal preservados (1.234,56) e saldo citado não vira
  lançamento ("tô com 300 paguei 45 na farmácia sobrou qto" projeta
  a partir dos 300 citados).
- Ambiguidade financeira nunca silenciosa: valor solto, Pix sem
  direção ("pix 50 da maria") e dois valores para uma categoria só
  ("gastei 25 e 30 no mercado", "mercado 25 30") viram pedido de
  esclarecimento específico mostrando o que foi entendido, sem
  lançar nada pela metade e sem descartar valor; resposta curta
  ("soma", "separado", "foi entrada", "mercado") retoma a frase
  original. Custo fixo com valor diferente do cadastrado e caixinha
  sem destino claro também perguntam antes de lançar.
- Medição na bateria de 24 frases informais naturais: antes 9/24
  frases completas, 25/46 unidades semânticas e 18/35 valores
  capturados (17 ignorados em silêncio); depois 24/24 completas,
  46/46 unidades e 35/35 valores, zero ignorado.
- Testes: regressão nova `InformalFinanceTest` (81 verificações com
  frases naturais inéditas, ambiguidade e resolução), suítes
  existentes verdes (CaixaImport 44, Money 12, PinHash 11,
  BiboAnimator 27, PluggyImport 227, Categorizer 62, BiboExpansion
  24, MultiIntent 52, BiboRichText 28) e ComparativeHarness 49/49.
  Dezembro intacto (recebido R$ 2.981,75, gasto R$ 2.346,15,
  sobrou R$ 635,60). MINOR porque é capacidade nova compatível.

## 1.7.0 (versionCode 38) — 2026-12-31
- Respostas do Bibo naturais e bonitas, a pedido do Fernando com
  print da 1.6.0: renderizador de texto rico próprio nas bolhas do
  Bibo (`BiboRichText.java`, lógica pura testável), subconjunto
  seguro de Markdown com **negrito**, *itálico*, `monospace`, lista
  com marcador e recuo, separador, parágrafos com respiro e valor em
  reais destacado em negrito na cor da marca. Sem biblioteca pesada:
  spans do Android, negrito na Sora Bold. Markdown quebrado nunca
  aparece cru, escape funciona e texto do usuário nunca vira
  formatação. Respostas principais reescritas como conversa
  (abertura humana, valores destacados, ranking/orçamento/fatura/
  caixinhas/contas/projeção em lista bonita, fechamento natural),
  multi-intenção sem lista numerada seca.
- Correção do print: "quanto entrou, quanto saiu, quanto sobrou e
  qual minha média por dia?" respondia Pix entrando/saindo nas duas
  primeiras partes. Fluxo genérico do mês agora responde o mês
  inteiro (entraram R$ 2.981,75, saíram R$ 2.346,15, sobraram
  R$ 635,60, saldo R$ 1,23 em dezembro); Pix só quando a pessoa fala
  Pix, com guarda também no segundo cérebro.
- Segmentação multi-intenção pelo conteúdo, não pela vírgula
  (correção do Fernando): frase sem vírgula pode ter várias
  intenções ("quanto gastei esse mês qual minha maior categoria e
  quanto sobrou", "adiciona 50 de mercado guarda 100 na caixinha
  quanto ficou meu saldo") e frase com vírgula pode ter uma só
  ("quanto gastei com mercado, padaria e farmácia esse mês?", "me
  fala, por favor, quanto sobrou esse mês"). Início de intenção nova
  é detectado por palavra de pergunta/verbo de comando; vírgula de
  pausa, lista de coisas, decimal e aposto não cortam.
- Correções de relatório externo conferido no código: valor com
  milhar/decimal nunca quebra na segmentação ("Adiciona R$ 1.691,64
  de mercado e guarda 100 na caixinha." extraía R$ 691,64; agora
  R$ 1.691,64, com regressão em 1.691,64, 1691,64, 2.000,00, 2.000,
  1.000, 10.000,50 e 1.234.567,89, com e sem R$, único e multi) e
  falso positivo de cofrinho (Pix de terceiro com "reserva" no nome
  ou na observação, ex. "Pix recebido de Reserva Restaurante", é
  receita; cofrinho exige sinal forte do próprio banco, rendimento
  do cofrinho continua fora das entradas e dezembro segue exato;
  migração de reparo sobe para a versão 6 para desfazer marca
  errada já gravada).
- Testes: bateria nova `BiboRichTextTest` (28 verificações),
  `MultiIntentTest` ampliada (52), `PluggyImportTest` com os cinco
  casos do relatório (227), suítes existentes verdes e
  ComparativeHarness 49/49. Dezembro intacto.

## 1.6.0 (versionCode 37) — 2026-12-31
- Múltiplas intenções numa mensagem só, a pedido do Fernando:
  "quanto gastei esse mês e qual minha maior categoria?" agora é
  segmentado (`MultiIntent.java`, lógica pura testável) por conectores
  ("e", "também", vírgula, ponto, "depois", perguntas encadeadas),
  cada parte é validada e respondida pelo caminho normal do Bibo
  (cérebro antigo de 65 intenções, segundo cérebro de 205, comparativo,
  memória e planos), em ordem, numa resposta só organizada parte por
  parte. Antes a mensagem inteira era classificada uma vez e as outras
  intenções eram ignoradas. Continuação curta funciona dentro da
  mensagem ("quanto gastei hoje e ontem?", "quem gastou mais e a
  Rayssa?"), parte incerta vira esclarecimento só daquela parte sem
  derrubar o resto, e há limite de 5 partes com aviso amigável.
- Comando em mensagem multi-intenção continua pedindo confirmação em
  sheet, um por vez em ordem, com fila de confirmações: "adiciona 50 de
  mercado e guarda 100 na caixinha" confirma o gasto e depois a
  caixinha, sem um sobrescrever o outro. Intenção única, comparativo,
  memória, planos e confirmações curtas não mudam.
- Validação: bateria nova `MultiIntentTest` (23 verificações,
  segmentação de 2, 3 e 4 intenções, mistura de pergunta e comando,
  continuação, não-quebra de intenção única e de lista de coisas) e
  validação amostrada sintética de 20.000 mensagens combinando
  intenções reais, segmentação exata em 100% da amostra. Dezembro
  intacto: R$ 2.981,75 / R$ 2.346,15 / R$ 635,60.

## 1.5.0 (versionCode 36) — 2026-12-31
- Expansão massiva de intenções do Bibo, a pedido do Fernando no
  mesmo dia em que a 1.4.0 foi testada no aparelho: de 65 para 270
  intenções. O segundo cérebro (`BiboIntentEngine.java` +
  `assets/model/bibo_intents.bin`, 476.744 bytes) cobre 205 intenções
  novas: análise determinística dos dados reais (médias, mediana,
  ticket médio, frequência, recorrentes e assinaturas detectadas,
  gasto formiga, anomalias, categoria que subiu/caiu, taxa de
  poupança, reserva em meses, projeções, cenários, orçamento,
  dívida, fatura, limite, parcelas, vencimentos, Pix, taxas,
  rendimentos, estornos, duplicados, por pessoa, melhor/pior mês,
  sequência sem gastar, nota de saúde financeira), calculadoras com
  os números da pergunta (porcentagem, desconto, juros simples e
  compostos, parcela, dividir conta, salário por dia/hora, meta,
  reserva, preço de freela, margem, equilíbrio, regra dos 72),
  educação financeira em primeira pessoa, ajuda/comandos do app e
  conversa social do Bibo.
- Dados: espaço combinatório de 114.831.360 exemplos sintéticos
  próprios (861.235.200 tokens estimados), agregados por estatísticas
  suficientes em vez de iterados um a um; método e limites em
  `training/EXPANSION_REPORT.md`. Nenhum dado externo novo, nenhuma
  licença nova. Validação: held-out amostrado de moldes distintos
  95,54% (78.345/82.000) e bateria manual 49/49. O modelo generativo
  continua o mesmo de cerca de 802 mil parâmetros; números das
  respostas vêm dos dados e de cálculo, nunca de geração.
- O caminho antigo do assistente não muda: o cérebro novo só responde
  com confiança e margem, depois das guardas existentes, então
  comparativos, memória, planos e os totais de dezembro
  (R$ 2.981,75 / R$ 2.346,15 / R$ 635,60) seguem intactos, com teste
  de regressão novo (`BiboExpansionTest`, 24 verificações).

## 1.4.0 (versionCode 35) — 2026-12-31
- Bibo vivo de verdade, a pedido do Fernando: novo sistema de
  animação com máquina de estados e mistura contínua de pose
  (`BiboAnimator.java`, lógica pura testável na JVM). Parado, ele
  balança suave de um lado para o outro, respira, pisca com intervalo
  variado e o olhar vagueia, como se estivesse vivo. Toque interrompe
  qualquer animação misturando para a próxima a partir da pose atual,
  sem corte brusco, e toque repetido varia a reação (pulo, patinha
  acenando, girinho, surpresa, comemoração) sem repetir a mesma em
  sequência. O fim de qualquer reação volta ao ocioso vivo, nunca a um
  desenho congelado. Expressões (feliz, preocupado, pensando,
  sonolento após inatividade, óculos de sol) misturam entre si, a
  moedinha da orelha tem molinha própria e as patinhas deslizam entre
  comemorar, queixo e bochechas. Sem alocação por quadro, pausa fora
  de tela e em fundo, avatar a ~30fps e Bibo grande a ~60fps,
  movimento reduzido quando o sistema desliga animações.
- O assistente agora é o próprio Bibo: aba, cabeçalho, memória,
  lembretes e notificações falam como Bibo, em primeira pessoa, com o
  avatar animado reagindo à conversa (ouvindo enquanto digita,
  pensando enquanto processa, feliz ao responder, preocupado em
  alerta, comemorando resultado positivo). Nenhuma capacidade muda:
  memória, planos, comparativos, comandos e categorização intactos.
- Bibo reage ao aplicativo inteiro, expansão pedida no mesmo dia:
  scroll rápido para baixo joga ele para baixo e ele pula de volta
  tonto, com estrelinhas girando; scroll rápido para cima faz ele
  cair e quicar tonto. Entrada de dinheiro vira olho cifrão com
  chuva de moedas, gasto é choro com lágrimas, caixinha e meta
  comemoram, transferência acena feliz, retirada e PIN errado
  preocupam, sincronização comemora ou surpreende.
- Bibo flutuante: quando ele não está na tela, fica numa bolha no
  canto inferior direito, acima da navegação, arrastável na vertical
  com posição lembrada; toque abre a conversa. Some no chat, em
  overlay e em sheet para não cobrir ação nem leitura.
- Conversa única e contínua com o Bibo, sem chat temporário:
  histórico persistente entre dias, com separadores de dia, abertura
  nas mensagens recentes e carregamento do histórico antigo em
  chunks de 40 ao rolar para cima, com posição de rolagem estável.
- Sons do Bibo sintetizados no próprio app (`BiboSounds.java`, sem
  arquivo nem licença de terceiros): cascata de moedas na entrada,
  descida suave no gasto, pop ao tocar nele, sininho na comemoração,
  descida triste no erro e ondinha de tontura no scroll rápido.
  Volume discreto, quieto no modo silencioso/vibrar e com liga/desliga
  em Perfil, seção Bibo.
- Dezembro continua batendo com o banco: recebido R$ 2.981,75, gasto
  R$ 2.346,15, sobrou R$ 635,60. Testes novos do animador (27) na
  suíte.

## 1.3.9 (versionCode 34) — 2026-12-31
- Auditoria e refatoração sem mudar comportamento nem visual, a
  pedido do Fernando. Formatação de dinheiro unificada em
  `Money.java` (lógica pura, inteira, sem double e sem criar
  NumberFormat a cada chamada; antes eram três implementações).
  Modelos de dados (`Tx`, `Profile`, `FixedCost`, `MemoryItem`,
  `Box`) saíram da MainActivity para `Models.java` e os componentes
  da marca (vidro fosco, toggle próprio e logo) para
  `BolsoViews.java`, com o mesmo desenho. MainActivity caiu de
  10.877 para 10.636 linhas; a separação por tela continua como
  dívida registrada em `docs/auditoria.md`.
- PIN de bloqueio fortalecido: hash novo com PBKDF2-HmacSHA256
  (120 mil iterações, salt aleatório) em `PinHash.java`, no lugar
  do SHA-256 rápido, que caía em força bruta em segundos se as
  preferências fossem extraídas. PIN antigo continua abrindo e é
  migrado sozinho no primeiro desbloqueio correto; nada muda para
  quem usa. Comparação em tempo constante nos dois formatos.
- Bibo sem alocação por quadro: `MascotView` reusa RectF e Path em
  vez de criar novos a cada desenho animado. Imports mortos
  removidos. Testes novos de Money (12) e PinHash (11) na suíte.
- Dezembro, Open Finance, categorização aprendida, integração com
  o Meu Caixa, temas e Bibo intactos: recebido R$ 2.981,75, gasto
  R$ 2.346,15, sobrou R$ 635,60 continuam valendo.

## 1.3.8 (versionCode 33) — 2026-12-30
- Rendimento de cofrinho, reserva ou caixinha volta a ficar fora
  das entradas do mês, igual à definição do banco, por decisão do
  Fernando: o assistente do Mercado Pago admitiu que somou os
  R$ 0,09 do Cofrinho "Casa" nas entradas por engano, e o Bolso na
  1.3.6 já estava consistente em R$ 2.981,75 recebidos
  (R$ 2.981,10 de terceiros mais R$ 0,65 de rendimento do saldo),
  R$ 2.346,15 gastos e R$ 635,60 de sobra em dezembro. A 1.3.7
  tinha passado a contar esse rendimento como receita; a migração
  de reparo versão 5 reprocessa o histórico ao abrir, antes de
  qualquer soma, e devolve o rendimento do cofrinho para fora das
  entradas, preservando marca manual e categoria aprendida de
  Rendimentos, de forma idempotente. Rendimento do saldo continua
  contando uma vez em Rendimentos e resgate de cofrinho continua
  fora das receitas. A auditoria do mês mostra o lançamento
  excluído com o motivo "Rendimento do cofrinho: fora das
  entradas, igual ao banco", sem sugestão empurrando para contar;
  recategorizar manualmente continua possível e a escolha vence.
  Gastos, dívida externa, interruptores de movimentações de
  dinheiro, swipe, checkpoint e categorização não se mexem.

## 1.3.7 (versionCode 32) — 2026-12-30
- Resíduo de R$ 0,09 das receitas de dezembro corrigido: na 1.3.6
  os gastos fecharam exatos com o banco em R$ 2.346,15, mas o
  recebido ficou R$ 2.981,75 contra R$ 2.981,84 do banco (sobrou
  R$ 635,60 em vez de R$ 635,69). Faltava o rendimento de R$ 0,09
  do cofrinho, gravado como movimentação interna e protegido na
  migração por aprendizado genérico de contraparte: a chave
  "cofrinho", aprendida do resgate, protegia também o rendimento.
  Agora rendimento com sinal explícito na descrição vence
  aprendizado genérico e categoria aprendida de movimentação
  interna na migração; marca manual continua intocada. Variantes
  de descrição do Mercado Pago reconhecidas: "Seu dinheiro
  rendeu", "Cofrinho rendeu", "Remuneração da conta", "Juros
  sobre saldo", "Crédito de rendimento" e operationType de
  rendimento/juros. Par ida/volta não engole rendimento decidido.
- Crédito pequeno citando cofrinho, reserva ou caixinha sem sinal
  de resgate ou rendimento não conta sozinho nem some como interna
  genérica: fica fora das receitas com sugestão discreta "Parece
  rendimento do cofrinho. Contar nas receitas?" no extrato, no
  detalhe e na auditoria do mês, com o motivo aparecendo na
  auditoria. Confirmar conta uma vez em Rendimentos; chave
  genérica não vira aprendizado, para o resgate não virar receita.
- Migração de reparo versão 4 reprocessa o histórico ao abrir,
  antes de qualquer soma, preservando manual e idempotente.
  Resgate continua fora, os R$ 0,65 de rendimento que já contavam
  não duplicam e os gastos não se mexem.

## 1.3.6 (versionCode 31) — 2026-12-30
- Receitas de dezembro corrigidas na origem: o banco dizia
  R$ 2.981,10 de terceiros mais R$ 0,74 de rendimentos, total
  R$ 2.981,84, e o Bolso mostrava R$ 2.991,11. A diferença de
  R$ 9,27 fecha com R$ 9,36 de resgates de cofrinho contados como
  receita e R$ 0,09 de rendimento do cofrinho excluído ao mesmo
  tempo. Resgate de cofrinho, reserva ou aplicação, inclusive
  descrição genérica de dinheiro retirado, é movimentação interna
  e fica fora das receitas; rendimento, inclusive do cofrinho,
  conta uma vez em Rendimentos; aplicação saindo fica fora dos
  gastos; estorno continua fora das receitas. Histórico antigo é
  reprocessado ao abrir, preservando manual e aprendido, de forma
  idempotente.
- Auditoria de classificação por lançamento na conferência do mês
  do Open Finance: resumo de receitas e gastos contados e
  excluídos, excluídos agrupados por motivo e lista do mês com
  descrição, data, valor, categoria, entra ou fora e motivo curto
  de cada decisão, com filtro todos, excluídos, receitas e gastos.
  Lançamento tocável para recategorizar. A auditoria lê a mesma
  regra única dos indicadores.
- Movimentações de dinheiro como configuração do usuário no
  Perfil, igual à folha do Mercado Pago: "Incluir transferências
  para contas próprias" e "Incluir saques", desligados por padrão.
  Ligados, home, Estatísticas e assistente incluem na hora e a
  auditoria mostra o motivo de configuração. Saque é identificado
  por sinal real de saque, ATM ou terminal, e fica fora dos gastos
  por padrão. Escolha global do aparelho, persistida.

## 1.3.5 (versionCode 30) — 2026-12-30
- Fatura e dívida com lógica inteligente, corrigindo a divergência
  real de dezembro: o banco dizia R$ 2.346,15 de gastos e o Bolso
  R$ 2.138,25, porque um Pix de R$ 207,90 para Nu Pagamentos S.A.,
  fatura atrasada renegociada de cartão externo, era excluído como
  se as compras já estivessem no app. Não estavam.
- Pagamento de fatura só fica fora do fluxo quando as compras já
  estão contabilizadas (cartão vinculado com compras importadas ou
  cartão local com parcelas lançadas) e o valor é compatível com a
  fatura conhecida. Sem essa prova, é saída do mês em Dívidas e
  financiamentos, sem ser despesa de consumo.
- Renegociação, quitação, acordo e parcela de empréstimo ou
  financiamento contam como saída de dívida; entrada de empréstimo
  continua fora da renda. Saldo, fluxo de caixa e consumo seguem
  separados, com a mesma regra única para home, Estatísticas,
  assistente e orçamento.
- Transferência própria e pagamento para instituição financeira são
  diferenciados por sinais combinados (descrição, tipo de operação,
  contraparte igual ao dono, cartão vinculado correspondente e valor
  compatível). Nome do banco sozinho nunca classifica: Pix só para a
  instituição conta em Outros e oferece confirmação discreta no
  extrato e na conferência ("Parece pagamento de fatura externa.
  Contar como dívida?" ou "É transferência para sua conta?"), com
  aplicar, dispensar e aprendizado por contraparte.
- Histórico reprocessado ao abrir e a cada sincronização, inclusive
  fora da janela do checkpoint, preservando correção manual e
  aprendizado. Migração idempotente; o par de devolução e o Pix para
  terceiro das versões anteriores continuam corretos.

## 1.3.4 (versionCode 29) — 2026-12-30
- Migração de reparo versionada do fluxo: ao abrir, recalcula do
  zero as marcas automáticas de movimentação interna e par de
  estorno dos lançamentos já gravados, preservando só o que foi
  marcado manualmente ou aprendido. A varredura da 1.3.3 desistia
  diante de perna oposta da mesma contraparte e o Pix para terceiro
  continuou fora dos gastos; agora ele volta na primeira abertura,
  sem sincronizar. Idempotente.
- Swipe para sincronizar mais leve: limiar menor na home, estados
  puxe/solte/sincronizando/atualizado agora/já estava atualizado.
- Indicativo de versão no Perfil: "Meu Bolso 1.3.4" visível no
  cartão do perfil, direto do pacote instalado.

## 1.3.3 (versionCode 28) — 2026-12-30
- Par de devolução um para um: cada devolução cancela exatamente um
  gasto, o de mesma contraparte, mesmo valor e data mais próxima.
  Conta diferente sozinha não casa mais contraparte diferente: na
  1.3.2 a devolução ZAMP de R$ 172,60 também cancelou o Pix para
  outra pessoa de mesmo valor no mesmo dia.
- Varredura local reversível: marca automática errada de versão
  anterior é recalculada do zero ao abrir o app, sem sincronizar e
  sem apagar dado. Gasto marcado errado volta ao fluxo; categoria
  manual ou aprendida continua intocada.

## 1.3.2 (versionCode 27) — 2026-12-30
- Swipe para sincronizar na tela inicial: puxar a home para baixo
  sincroniza os bancos configurados, com o Bibo e estados curtos
  (puxe, solte, sincronizando, atualizado agora, já estava
  atualizado). Sem Open Finance configurado, o swipe avisa para
  configurar no Perfil em vez de fingir. Nada sincroniza sozinho ao
  abrir o app, e o checkpoint incremental continua valendo.
- Tela do Open Finance simplificada: por perfil, só estado, última
  sincronização e o botão na frente. Credenciais e conferência do
  mês ficam recolhidas atrás de um toque, desconectar discreto no
  fim e resumo da sincronização curto, sem textão.
- Conferência do mês sem repetir lista: entradas e gastos do fluxo
  e uma lista só dos maiores em Outros, tocáveis para ajustar.
- Devolução de Pix é estorno: "Devolução de Pix enviado" e o gasto
  original da mesma contraparte saem do fluxo juntos, inclusive
  lançamento antigo já gravado. Terceiro com o mesmo valor no mesmo
  dia continua contando.

## 1.3.1 (versionCode 26) — 2026-12-30
- Mês pela data do lançamento, provado em teste: home, Estatísticas,
  assistente e orçamento somam pelo ano/mês local (America/Sao_Paulo)
  da data de cada lançamento, nunca pela data de sincronização.
  Lançamento de novembro sincronizado em dezembro não entra em
  dezembro, e a virada 30/11 23:30 para 01/12 00:30 cai no mês certo.
- Sincronização incremental com checkpoint por perfil e conta: guarda
  o último ponto de parada e continua a partir dele, com sobreposição
  de 7 dias para pendente que virou postado e correção do banco, em
  vez de reprocessar o histórico inteiro a cada sincronização. Falha
  no meio não avança o checkpoint, e a virada do mês não perde
  lançamento. O resumo diz desde quando buscou e quantos leu.
- Resíduo da análise do banco fora do fluxo: pagamento parcial ou
  mínimo de fatura, empréstimo e financiamento (não são renda nem
  gasto de consumo) e estorno, que devolve um gasto em vez de virar
  entrada; com o gasto original no extrato, o par sai do fluxo junto.
  Pix para conta própria citando o banco de destino também é
  movimentação interna mesmo num sentido só.
- Conferência do mês na tela Open Finance: gastos do fluxo, total em
  Outros e os maiores lançamentos em Outros do mês, tocáveis para
  recategorizar ou marcar como movimentação interna. Se o total não
  fecha com o banco, dá para ver o lançamento exato da diferença.
- Client ID e itemIds mascarados por padrão, com mostrar e editar só
  quando a pessoa pede. Client Secret continua nunca exibido.
- Nome da conta na home numa linha só, com o final da conta no
  subtítulo: "Mercado Pago" e "Conta bancária ••8777", sem quebrar.

## 1.3.0 (versionCode 25) — 2026-12-30
- Categorização inteligente e adaptativa, totalmente offline e leve,
  sem aumentar o modelo de IA: dicionário local de estabelecimentos
  conhecidos (iFood, Uber, 99, Shopee, Amazon, Mercado Livre,
  streaming, farmácias, supermercados e outros, com variações de
  nome), regras por palavra-chave e níveis de confiança. Alta
  confiança categoriza sozinha, média vira sugestão discreta no
  Extrato ("Parece Beleza. Aplicar?") e baixa fica em Outros.
- Recategorizar qualquer lançamento tocando nele no Extrato: folha de
  detalhe com categoria atual, troca de categoria e excluir. Ao
  trocar, dá para aplicar só neste, nas próximas daquele destinatário
  ou nas próximas e anteriores, e escolher se nas próximas aplica
  sozinho ou só sugere. O aprendizado fica só no aparelho, separado
  por perfil, entra no backup e pode ser editado ou removido em
  Perfil, Categorização, Categorias aprendidas.
- Correção manual sobrevive a sincronização: re-sincronizar atualiza
  valor, descrição e data, mas nunca volta a categoria que a pessoa
  escolheu. Intermediário financeiro (Mercado Pago, PagSeguro,
  PicPay, Stone e outros) é meio de pagamento, nunca estabelecimento:
  Pix via Mercado Pago para uma pessoa aprende a pessoa.
- Correção da movimentação interna, que na 1.2.1 não pegou o caso
  real no Mercado Pago mesmo re-sincronizando: agora par ida/volta de
  mesmo valor em até 7 dias, contraparte com o primeiro nome do dono
  aparecendo nos dois sentidos (conta própria com nome parcial) e
  conta de investimento saem do fluxo do mês sem depender de
  palavra-chave perfeita. E há a saída garantida: marcar um
  destinatário como "Movimentação interna" na folha de recategorizar,
  aplicando a anteriores e próximas, resolve qualquer descrição que
  a detecção automática não reconheça, com um toque por contraparte.
- Resumo honesto depois de sincronizar: quantos lançamentos entraram,
  quantos foram classificados como movimentação interna e quanto
  isso tirou do fluxo, e quantos ficaram em Outros.
- Nome da conta vinculada encurtado ("Mercado Pago (Conta corrente)"
  vira "Mercado Pago"), sem cortar na home.
- Categorias novas: Alimentação/Delivery, Streaming/Assinaturas,
  Compras online, Beleza e Educação, integradas a estatísticas,
  extrato, orçamento e assistente.

## 1.2.1 (versionCode 24) — 2026-12-30
- Correção do Open Finance: movimentação interna não infla mais o mês.
  Aplicação, resgate, caixinha/reserva/cofrinho, transferência entre
  contas próprias e Pix para si mesmo continuam no extrato e no saldo,
  mas não contam como entrada nem gasto, igual à análise do banco. O
  import agora lê operationType, status e descriptionRaw da Pluggy.
- Agendado e parcela com data futura (PENDING) não contam no mês até a
  data chegar; compra de cartão pendente já realizada continua contando.
  PENDING e POSTED do mesmo lançamento com ids diferentes não duplicam:
  fica o POSTED e o antigo sai do fluxo sem sumir do extrato.
- Categoria também pela descrição, porque no Passport a category da
  Pluggy costuma vir nula e quase tudo caía em Outros. Jogos de azar,
  Taxas, Rendimentos, Mercado, Transporte, Saúde, Contas, Moradia,
  Lazer e Salário/Freela agora são reconhecidos pela descrição.
- Sincronizar de novo reclassifica os lançamentos já importados, sem
  apagar dados nem desconectar: os totais do mês se corrigem sozinhos.
- Layout sem truncamento: descrição e perfil no Extrato, nome da conta
  na home e rótulos das Estatísticas cabem inteiros (quebra em duas
  linhas ou fonte que encolhe), sem reticências; chips de sugestão do
  assistente ganham esmaecimento na borda indicando rolagem.

## 1.2.0 (versionCode 23) — 2026-12-30
- Open Finance pessoal via Pluggy Passport, somente leitura, pensado
  para uso do casal sem servidor: cada perfil cola as próprias
  credenciais do Passport (Client ID, Client Secret e itemIds, até 5
  bancos por pessoa) em Perfil, Open Finance. A conta no Passport e a
  conexão com o banco são feitas pela pessoa, no site da Pluggy.
- Sincronizar importa contas e extrato como lançamentos locais, com
  conta vinculada por perfil e saldo conferido com o banco por um
  ajuste visível (categoria Ajuste). Cartão de crédito vira conta do
  tipo cartão: compra conta como gasto, pagamento de fatura só abate a
  fatura, sem virar renda nem contar o gasto de novo.
- Re-sincronizar não duplica: lançamento alterado atualiza o existente
  e o que a pessoa excluiu na mão não volta. Erro de rede ou da Pluggy
  não apaga nada local.
- O Client Secret fica criptografado com chave do Android Keystore,
  nunca em texto puro, e não entra em backup nem CSV. Desconectar ou
  apagar todos os dados remove as credenciais.
- Nova permissão de internet, usada só na sincronização. Depois de
  sincronizar, o app continua funcionando offline com os dados locais.

## 1.1.0 (versionCode 22) — 2026-12-29
- Integração automática com o Meu Caixa: ao tocar em lançar no Caixa, o
  Bolso abre e lança o fechamento sozinho, sem exportar, copiar e colar.
  Como os dois apps têm assinaturas diferentes, a proteção é a ligação
  inicial única ("Ligar o Meu Caixa?"); depois de permitido, nunca mais
  pergunta. Com PIN ativo, a importação espera o desbloqueio normal.
- Modo detalhado (padrão): entradas por forma de pagamento e saídas de
  custo da mercadoria, despesas, taxas e imposto estimado, em categorias
  criadas automaticamente com o nome da loja na frente, por exemplo
  "Mercadinho/Vendas no Pix". Modo resumido: um lançamento só, o lucro
  realizado do período. Lucro projetado nunca vira lançamento.
- Reenviar o mesmo fechamento não duplica: sem mudança, avisa que já
  estava lançado; com valores mudados, atualiza as linhas daquele
  fechamento e remove a que zerou, sem tocar em lançamento manual.
- Configuração em Perfil, Ferramentas, Integração com o Meu Caixa:
  lançamento automático, perfil e conta de destino, modo e separar por
  loja. O backup passa a guardar essa configuração e as marcas dos
  lançamentos gerados, então restaurar não duplica importação antiga.
- Aceita o fechamento schema 1 do Meu Caixa 0.2.4 e o schema 2 do 0.2.5.
  Continua offline e sem permissão nova.

## 1.0.2 (versionCode 21) — 2026-12-28
- Assistente responde "por quê", não só confirma: "Pq Fernando gastou
  mais?" agora explica a causa nos lançamentos (categorias que pesam
  com valor e %, maior gasto único, lançamentos e dias, contraste com
  a outra pessoa), em vez de responder "Isso, foi Fernando" como se
  fosse confirmação. Vale para pq, por que, porque, por quê, "o que
  fez" e "qual o motivo".
- Confirmação continua confirmação: "Então foi o Fernando?" e
  "Fernando gastou mais?" respondem sim/não com o dado, sem virar
  explicação.
- Mesmo padrão nas outras famílias: por que a categoria pesa, por que
  o mês foi caro (comparado ao mês anterior), por que o saldo caiu
  (entradas x saídas e fixos pendentes) e por que a caixinha está
  longe da meta (guardado, alvo, falta e ritmo). Premissa errada é
  corrigida com o dado, e sem lançamento suficiente ele diz isso em
  vez de inventar causa.
- Testes de borda novos no ComparativeHarness: fluxo exato do print,
  variações de "pq", motivo com entidade, confirmação parecida e
  checagem de que motivo e confirmação dão respostas diferentes.
  Sem retreino; números sempre dos lançamentos.

## 1.0.1 (versionCode 20) — 2026-12-28
- Assistente comparativo com direção de verdade: "quem gastou menos?"
  responde quem gastou menos (antes repetia o template de "quem gastou
  mais" com um prefixo). Vale para gasto e entrada por pessoa, com
  diferença entre os extremos e leitura curta focada na pergunta.
- Confirmação com entidade: "Então a Rayssa gastou menos?" confirma
  ("Isso, foi a Rayssa: R$ 0,00 contra R$ 1.166,98...") ou corrige com
  o dado certo, sem repetir o relatório inteiro.
- Continuações entendem o contexto: "e quem gastou menos?",
  "e o contrário?" e "e ela?" usam a família/direção da pergunta
  anterior.
- Mesmo padrão auditado e corrigido nas outras famílias: categoria
  que mais/menos pesa, dia mais/menos caro, mês mais/menos caro (e que
  mais/menos sobrou), caixinha mais perto/longe da meta e conta com
  maior/menor saldo.
- Anti-repetição sem fingimento: respostas consecutivas a perguntas
  diferentes não saem iguais; saiu o "Conferi outra vez: ..." seguido
  do mesmo texto.
- Núcleo comparativo puro em ComparativeBrain.java, testável fora do
  Android. Regressão nova ComparativeHarness 26/26 (fluxo exato dos
  prints, com palavrão, continuação e confirmação certa/errada);
  OfferHarness 23/23. Sem retreino; números sempre dos lançamentos.

## 1.0.0 (versionCode 19) — 2026-12-28
- Estreia do versionamento semântico (SemVer): a antiga 18.0 vira a
  base 1.0.0. Daqui em diante, recurso novo sobe o MINOR (1.1.0),
  correção sobe o PATCH (1.0.1) e mudança grande/incompatível sobe o
  MAJOR (2.0.0). O versionCode do Android continua subindo de 1 em 1.
- Valores grandes não quebram nem cortam: saldo atual cabe numa linha
  só com a fonte encolhendo (testado mentalmente até bilhões), e o
  encolhimento do fitMoney virou medida manual do texto — o autosize
  do Android não encolhia no aparelho e a projeção de milhões cortava
  o "R" do valor. Vale para saldo, entradas/gastos do mês, card por
  pessoa, extrato, estatísticas, contas, cartões, orçamentos,
  caixinhas e heróis de valor.
- Projeção legível com milhões: mês curto ("jan/27"), subtítulo curto
  ("sem parcelas" / "parcelas R$ ...") e coluna de valor mais larga.
- "gastou no mês" no card por pessoa não trunca mais.
- Sobre o app mostra a versão real do pacote em vez de texto fixo.

## v18.0 (versionCode 18) — 2026-12-28
- Zero neutro em todo o app (helpers signedMoney/signedColor): valor
  zero aparece "R$ 0,00" na cor de texto normal, sem sinal +/− e sem
  vermelho/verde — pessoa, extrato, painel de saldo, estatísticas,
  detalhes, recordes, contas/cartões (disponível), projeção.
- Rosca das estatísticas inteira: o raio descontava só 10dp mas o
  traço tem 30–39dp, cortando topo/base; agora desconta metade do
  traço mais grosso + respiro e a view tem 224dp.
- Toque na rosca/legenda: 1 toque destaca o segmento (animado, outros
  esmaecem, centro mostra categoria + valor + %, linha da legenda
  realçada); tocar de novo ou fora volta ao total; 2 toques abrem o
  detalhe completo. Subtítulo e descrição de acessibilidade explicam.
- Dinheiro nunca trunca (fitMoney: 1 linha sem reticências, fonte
  encolhe via autosize até caber): "entrou R$ 3.900,00" no card por
  pessoa (coluna 152dp), painel de saldo (sinal junto do valor numa
  linha), extrato, legenda da rosca, statLine, custo fixo, contas/
  cartões/orçamentos (compactRow/budgetRow). Custo fixo: "dia 2 • Casa
  toda" inteiro.
- Barras de progresso (barFrac): 0% é vazio de verdade (só a trilha),
  100% cheio sem passar; largura mínima só para valor > 0. Vale para
  pessoa, fixos x variáveis, meta, caixinhas, orçamentos, cartão e
  semanas. Rótulos fixos encurtados e sem reticências ("9
  lançamentos", "Fixos pagos", "Variáveis", "Total fixo do mês",
  "Média por dia"); rótulo do statLine encolhe a fonte em vez de cortar.
- Foto de perfil por usuário: em Perfil → pessoa → "Foto de perfil",
  seletor do sistema (ACTION_OPEN_DOCUMENT, sem permissão nova),
  imagem copiada para o armazenamento interno redimensionada
  (quadrada 256px JPEG, orientação EXIF aplicada), exibida em círculo
  onde o avatar aparece (home, por pessoa, estatísticas, formulário
  "lançando como", extrato, perfil, seletores). Trocar substitui,
  remover volta à inicial colorida; excluir perfil apaga o arquivo.
  Backup JSON inclui a foto em base64 pequeno (photo_b64) e a
  restauração grava de volta; backup antigo sem foto restaura normal.
- Bibo urso, dados/package/keystore/modelo preservados, sem retreino.
  OfferHarness 23/23.

## v17.0 (versionCode 17) — 2026-12-28
- Bibo redesenhado a pedido do Fernando: agora é só a cabeça de um urso,
  sem corpo — orelhas redondas com interior creme, focinho creme, nariz
  escuro, bochechas sutis, pelo verde-petróleo da marca nos dois temas e
  a moedinha lima da logo pendurada na orelha direita. Poucos detalhes;
  a expressão mora nos olhos, na boca e nas sobrancelhas grossas
  (neutro, feliz, comemorando, surpreso, sonolento, preocupado,
  pensando, óculos de sol). Patinhas só flutuando ao redor da cabeça em
  comemorar/pensar/preocupado, nunca braço ligado a corpo.
- Mesma vida da v16: piscar, olhar segue toque/rolagem, pulinho ao
  tocar, tema claro = óculos / escuro = sonolento, entrada e caixinha
  comemoram, assistente pensando, splash/home/estados vazios/PIN.
  Novo: cabecinha inclina pensando/sonolento/comemorando e orelhas
  mexem comemorando. Legível em avatar de 36dp (detalhes somem no
  tamanho pequeno). Folha de identidade regenerada em
  your_files/apk-exemplo/mascote-bolso.png (script em
  training/mascote_sheet.py). Nada mais mudou: sem recurso novo, sem
  retreino, dados/package/keystore preservados. OfferHarness 23/23.

## v16.0 (versionCode 16) — 2026-12-28
- Bibo, o mascote do bolso.: bolsinho petróleo desenhado em Canvas
  vetorial próprio (MascotView.java), moedinha lima da logo espiando por
  cima da aba, bolso frontal com pesponto, bochechas e pezinhos.
  Expressões: neutro, feliz, comemorando, surpreso, sonolento,
  preocupado, pensando e óculos de sol. Pisca, respira, olhar segue
  toque/rolagem, pulinho ao tocar; loop pausa fora de tela.
- Onde vive: splash, cabeçalho da home (toca e ele responde), avatar do
  assistente (pensando ao responder), estados vazios (sonolento), tela
  de PIN, celebração de caixinha. Reage a: trocar tema (óculos no claro,
  sonolento no escuro), lançar entrada (comemora) / gasto (feliz),
  guardar na caixinha (comemora), pagar custo fixo (feliz), ocultar
  saldo (sonolento). Folha de identidade em
  your_files/apk-exemplo/mascote-bolso.png.
- Custo fixo na home: coluna direita com largura explícita (118dp) e
  filhos MATCH_PARENT — valor R$ 900,00 e Pagar visíveis sem clicar
  (na v15 a coluna wrap-content sumia no aparelho). Mesmo padrão
  defensivo em extrato, contas/cartões (compactRow) e orçamentos.
- Card por pessoa (home e estatísticas): saiu/entrou empilhados à
  direita com largura explícita; "entrou R$ 3.900,00" não trunca mais.
- Estatísticas: polimento — abas de período com toque de 44dp, legenda
  da rosca com valor/% em colunas alinhadas, statLine tabular alinhado,
  subtítulos de toque nos gráficos. Sem redesenho.
- Chat (toque mínimo): "Sim" após a mensagem de capacidades entrega
  sugestão concreta (categoria que mais pesa + oferta de plano);
  confirmação genérica também vira oferta de plano. OfferHarness 23/23.

## v15.0 (versionCode 15) — 2026-12-28
- Bug custo fixo: causa raiz era o espaçador `addSpace` com largura
  MATCH_PARENT dentro da coluna wrap-content da direita da linha, que
  inflava a coluna, esmagava o meio (nome/vencimento invisíveis) e
  empurrava valor/ação para fora da borda. Espaçador agora tem largura 0.
- Linhas da home: nome/"entrou" por pessoa em 1 linha; caixinha com
  valores compactos para o percentual não truncar.
- Assistente: oferta pendente — confirmar ("Sim") executa a ação oferecida
  (plano de segurar até o fim do mês calculado, resumo, detalhe de fixos,
  onde foi o dinheiro, ritmo do plano, retomar planejamento), nunca
  encerra genérico. Regressão em training/OfferHarness.java (22/22).
