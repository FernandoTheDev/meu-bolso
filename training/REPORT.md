# Meu Bolso v14 — relatório do modelo do assistente (classificador)
- Corpus sintético próprio gerado: **1,199,988 exemplos** (377,930 frases normalizadas únicas), **65 intenções**, seed 20261227, só stdlib. Bases reais derivadas no BPE/embeddings: 306,222 conversas + 67,276 textos pt-BR com licença compatível (training/data/SOURCES.md); nenhum texto verbatim no APK.
- Vocabulário: 135,200 features brutas → 65,964 com df>=4 → **32,173** no asset (só as usadas). Pesos esparsos: 455,000 (top-7000/intenção, int16).
- Modelo: híbrido Complement NB (a=0.85) + centroide TF-IDF, features palavra uni/bigrama + subword BPE uni/bigrama; fine-tuning perceptron descartado (não melhorou o dev).

## Tokenizer BPE
- BPE próprio treinado nas palavras normalizadas de todo o corpus gerado (181,955 tipos de palavra): **vocabulário de 8,041 tokens, 8,000 merges**, salvos no asset. Tokens especiais: `<pad>`=0, `<unk>`=1, `<bos>`=2, `<eos>`=3; ids estáveis (especiais, símbolos iniciais ordenados, depois um id por merge na ordem aprendida). Fim de palavra é o símbolo `</w>`; caractere nunca visto vira `<unk>`.
- Exemplo concreto: `quero viajar pra Jamaica em dezembro` → normalizado `quero viaj para jamaica em dezembro` → tokens `['<bos>', 'quero</w>', 'viaj</w>', 'para</w>', 'j', 'ama', 'ica</w>', 'em</w>', 'dezembro</w>', '<eos>']` → ids `[2, 533, 1071, 80, 23, 2204, 138, 62, 1841, 3]`.
- Como entra no classificador: a inferência Java normaliza a mensagem, tokeniza cada palavra com os merges BPE (AssistantBrain.encode/tokenize) e monta features `w:` palavra uni/bigrama + `s:` subword BPE uni/bigrama dentro da palavra, mais char 3-4g de peso menor como robustez a palavra nunca vista; o vetor TF-IDF esparso resultante é multiplicado pelos pesos por intenção. Ablação no test held-out: completo 86.55%, removendo as features de subword na inferência 85.63%, removendo as de palavra 82.57%, removendo os char n-gramas 83.31% (ablações do modelo esparso, sem o ensemble de embeddings) — o BPE carrega parte mensurável da decisão e é o que tolera palavra fora do vocabulário e erro de digitação.

## Embeddings (mapa semântico)
- Método: co-ocorrência dos tokens BPE em janela 3 sobre 1,220,000 frases do corpus gerado → PPMI deslocado (shift 0.5, 3,179,379 pares positivos) → projeção aleatória gaussiana para **dimensão 128**. Escolha documentada: SGNS completo em Python puro sobre 500k+ frases seria lento demais e o script precisa rodar só com stdlib; a projeção preserva aproximadamente os cossenos do espaço PPMI. Vocabulário: os 8,041 tokens BPE; quantização int8 por token; **tamanho embutido dos embeddings + centroides: 1,086,074 bytes (1061 KB)**.
- Uso no pipeline: ensemble no classificador (score esparso + beta × cosseno com o centroide de embedding da intenção; beta=0.05 escolhido no dev) e recuperação semântica via `AssistantBrain.embed(texto)` (média ponderada por idf dos embeddings dos tokens BPE, normalizada) + `AssistantBrain.cosine(a, b)`. Comparação medida: com embeddings test 86.55% / manual 95.88%; sem embeddings (beta=0) test 85.78% / manual 95.88%.
- Vizinhos mais próximos medidos (palavras do corpus, cosseno):
  - `salario` (normalizado `salario`): pix (0.49), registra (0.49), freela (0.47), guard (0.47), moto (0.45), notebook (0.44)
  - `aluguel` (normalizado `moradia`): supermercado (0.55), padaria (0.55), mercado (0.55), feira (0.55), comida (0.55), cartao (0.55)
  - `viagem` (normalizado `viagem`): viaj (0.60), conhecer (0.57), apaga (0.55), falei (0.55), montar (0.54), reveillon (0.51)
  - `caixinha` (normalizado `caixinha`): reserva (1.00), objetivo (1.00), separei (0.53), deposita (0.52), registra (0.50), quebro (0.49)
  - `mercado` (normalizado `mercado`): supermercado (1.00), padaria (1.00), feira (1.00), comida (1.00), moradia (0.55), transporte (0.46)
  - `moto` (normalizado `moto`): notebook (0.67), quebro (0.60), deposita (0.56), freela (0.56), simula (0.55), chego (0.54)
- Analogias do domínio medidas (a − b + c, top-3):
  - `aluguel − moradia + contas` ≈ telefone (1.00), assinatura (1.00), agua (1.00)
  - `salario − freela + entrada` ≈ haviam (0.41), amplitude (0.32), fluam (0.32)
  - `viagem − praia + moto` ≈ reserva (0.45), objetivo (0.45), caixinha (0.45)
  - `caixinha − guardar + meta` ≈ reserva (0.56), objetivo (0.56), orcamento (0.37)
  - `mercado − comida + lazer` ≈ restaurante (1.00), jogo (1.00), cinema (1.00)
- Honestidade: é um corpus sintético de finanças pessoais, não texto geral — não espere rei−homem+mulher=rainha. O que sai é vizinhança de domínio (o que co-ocorre nos mesmos contextos de conversa sobre dinheiro) e analogias aproximadas dentro desse domínio, como medido acima.
- **Tamanho do asset: 3,044,186 bytes (2973 KB / 2.90 MB)**.
- Held-out (templates de famílias distintas do treino, colisões exatas descartadas): dev 6500 frases (seleção de hiperparâmetros), **test 6500 frases: acurácia 86.55%**.
- **Bateria manual: 97 frases escritas à mão, acurácia 95.88%** (36 já existiam no corpus gerado — sociais curtas já presentes no app, ex. "oi").

## Exemplos por intenção (treino)
- saldo: 19,512
- gastos_total: 19,512
- gastos_categoria: 19,512
- gastos_pessoa: 19,512
- entradas: 19,512
- maior_gasto: 19,512
- comparar_meses: 19,512
- comparar_pessoas: 19,512
- comparar_categorias: 19,512
- meta: 19,512
- caixinha_status: 19,512
- caixinha_simulacao: 19,512
- fixos_status: 19,512
- fixos_vencimento: 19,512
- posso_gastar: 19,512
- resumo: 19,512
- economizar: 19,512
- projecao: 19,512
- media: 19,512
- ultimos: 19,512
- ajuda: 19,512
- saudacao: 8,780
- despedida: 5,854
- agradecimento: 6,829
- como_esta: 7,805
- quem_e_voce: 19,512
- elogio: 9,756
- frustracao: 19,512
- motivacao: 19,512
- piada: 7,805
- perdido: 19,512
- confirmacao: 6,829
- negacao: 6,829
- conceito_fixo: 19,512
- conceito_caixinha: 19,512
- conceito_meta: 19,512
- ajuda_lancar: 19,512
- ajuda_perfil: 19,512
- ajuda_tema: 19,512
- acao_gasto: 19,512
- acao_entrada: 19,512
- acao_pagar_fixo: 19,512
- acao_guardar: 19,512
- dia_semana: 19,512
- mes_mais_caro: 19,512
- dias_sem_gastar: 19,512
- melhor_dia_compras: 19,512
- semana_gasto: 19,512
- correcao: 19,512
- plano_viagem: 24,390
- plano_compra: 23,415
- plano_evento: 21,463
- plano_sonho: 21,463
- memoria_salvar: 23,415
- memoria_listar: 19,512
- memoria_consultar: 22,439
- memoria_esquecer: 19,512
- memoria_editar: 21,463
- planejamento_retomar: 21,463
- lembrete_config: 21,463
- fato_pessoal: 21,463
- cartao_fatura: 19,512
- orcamento_categoria: 19,512
- contas_saldo: 19,512
- fluxo_caixa: 19,512

## Confusões principais (test held-out)
- esperado `entradas` → previsto `gastos_total`: 29
- esperado `conceito_meta` → previsto `conceito_caixinha`: 27
- esperado `como_esta` → previsto `saudacao`: 21
- esperado `comparar_categorias` → previsto `maior_gasto`: 19
- esperado `dia_semana` → previsto `semana_gasto`: 19
- esperado `economizar` → previsto `comparar_categorias`: 18
- esperado `ajuda_perfil` → previsto `gastos_pessoa`: 18
- esperado `meta` → previsto `conceito_meta`: 18
- esperado `dia_semana` → previsto `media`: 16
- esperado `ajuda` → previsto `memoria_listar`: 16
- esperado `contas_saldo` → previsto `caixinha_status`: 16
- esperado `orcamento_categoria` → previsto `gastos_categoria`: 16
- esperado `quem_e_voce` → previsto `comparar_pessoas`: 16
- esperado `ultimos` → previsto `fixos_vencimento`: 16
- esperado `comparar_pessoas` → previsto `comparar_meses`: 16

## Erros da bateria manual
- esperado `saudacao` → previsto `como_esta`: 1
- esperado `comparar_categorias` → previsto `gastos_categoria`: 1
- esperado `plano_sonho` → previsto `conceito_caixinha`: 1
- esperado `conceito_meta` → previsto `conceito_caixinha`: 1

## Trade-off de tamanho
O Fernando liberou o APK sair dos KB para alguns MB. O asset ficou em 2.90 MB: vocabulário amplo (palavra + subword BPE uni/bigramas, tokenizer BPE embutido, ) e pesos int16 pouco podados, em vez de int8 agressivo. K e o peso do híbrido foram escolhidos no dev preferindo o menor modelo em empate (≤0,1pp). Carregamento é leitura sequencial do binário + montagem do índice invertido em memória; classificação é produto esparso sobre as features da frase (ms). O tamanho final do APK é reportado pelo agente pai após o build (asset + fontes + código); o modelo sozinho é a parcela acima.

## Limites honestos
Corpus 100% sintético gerado por templates próprios: a acurácia held-out mede generalização para moldes novos dentro do mesmo domínio/vocabulário, não desempenho com usuários reais. Frases fora do domínio (assuntos que não são dinheiro/planejamento/memória) caem na intenção mais próxima com confiança baixa — o app trata confiança < 0,10 como fallback. Não é um LLM: não gera texto, só classifica intenção e extrai entidades.
