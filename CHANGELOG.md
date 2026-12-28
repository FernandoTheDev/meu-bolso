# Changelog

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
