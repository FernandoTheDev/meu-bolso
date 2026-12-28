# Estresse do assistente — rodada 1
- Casos rotulados: **3574** (+48 fora do domínio, +7 ambíguos)
- Acurácia geral: **3430/3574 = 95.97%**
- Fora do domínio: confiança média 0.151, máxima 0.570 (ideal: baixa, para cair em clarificação/fallback)
- Ambíguos: confiança média 0.360

## Por tipo de perturbação
- abertura: 240/251 = 95.6%
- base: 1669/1724 = 96.8%
- fecho: 280/293 = 95.6%
- giria: 636/657 = 96.8%
- negacao: 3/4 = 75.0%
- typo: 602/645 = 93.3%

## Intenções mais fracas
- saldo: 86/120 = 71.7%
- orcamento_categoria: 90/120 = 75.0%
- contas_saldo: 91/120 = 75.8%
- cartao_fatura: 124/150 = 82.7%
- fixos_vencimento: 57/60 = 95.0%
- resumo: 58/60 = 96.7%
- agradecimento: 58/60 = 96.7%
- meta: 58/60 = 96.7%
- comparar_categorias: 350/360 = 97.2%
- acao_entrada: 88/90 = 97.8%
- conceito_caixinha: 59/60 = 98.3%
- acao_gasto: 89/90 = 98.9%

## Confusões principais
- esperado `saldo` → `contas_saldo` x29
- esperado `contas_saldo` → `caixinha_status` x27
- esperado `cartao_fatura` → `fixos_vencimento` x26
- esperado `orcamento_categoria` → `posso_gastar` x15
- esperado `orcamento_categoria` → `comparar_categorias` x7
- esperado `orcamento_categoria` → `gastos_categoria` x6
- esperado `comparar_categorias` → `semana_gasto` x6
- esperado `comparar_categorias` → `gastos_total` x4
- esperado `fixos_vencimento` → `economizar` x3
- esperado `resumo` → `comparar_categorias` x2
- esperado `agradecimento` → `elogio` x2
- esperado `saldo` → `cartao_fatura` x2
- esperado `acao_entrada` → `entradas` x2
- esperado `orcamento_categoria` → `comparar_meses` x2
- esperado `contas_saldo` → `acao_guardar` x2

## Amostra de erros
- "sobrou quanto na minha conta" esperado saldo, veio contas_saldo (0.55, 2ª saldo:0.105)
- "sobrou quanto na minha conta" esperado saldo, veio contas_saldo (0.55, 2ª saldo:0.105)
- "em que gastei mias" esperado comparar_categorias, veio gastos_total (0.15, 2ª comparar_categorias:0.121)
- "quanto ta na poupanca" esperado contas_saldo, veio caixinha_status (0.91, 2ª acao_guardar:0.438)
- "quando vence a fatura" esperado cartao_fatura, veio fixos_vencimento (0.64, 2ª cartao_fatura:0.385)
- "mano, quanto ta na poupanca" esperado contas_saldo, veio caixinha_status (0.74, 2ª acao_guardar:0.262)
- "posso gastar mais com mercado esse mes" esperado orcamento_categoria, veio posso_gastar (0.11, 2ª comparar_categorias:0.091)
- "mano, posso gastar mais com moradia esse mes" esperado orcamento_categoria, veio posso_gastar (0.17, 2ª comparar_categorias:0.085)
- "posso gasatr mais com transporte esse mes" esperado orcamento_categoria, veio comparar_categorias (0.04, 2ª comparar_meses:0.038)
- "posso gastar mais com lazer esse mes" esperado orcamento_categoria, veio gastos_categoria (0.13, 2ª posso_gastar:0.104)
- "posso gastar mais com contas esse mes" esperado orcamento_categoria, veio posso_gastar (0.17, 2ª comparar_meses:0.107)
- "quando vence a ftaura" esperado cartao_fatura, veio fixos_vencimento (0.87, 2ª cartao_fatura:0.141)
- "sobrou quanto na minha conta" esperado saldo, veio contas_saldo (0.55, 2ª saldo:0.105)
- "posso gastar mais com transporte eses mes" esperado orcamento_categoria, veio posso_gastar (0.16, 2ª comparar_categorias:0.118)
- "sobrou quanto na minha conta por favor" esperado saldo, veio contas_saldo (0.38, 2ª saldo:0.052)
- "posso gastar mais com lazer esse mes" esperado orcamento_categoria, veio gastos_categoria (0.13, 2ª posso_gastar:0.104)
- "coom anda meu dinheiro" esperado resumo, veio comparar_categorias (0.14, 2ª resumo:0.113)
- "mano, posso gastar mais com saude esse mes" esperado orcamento_categoria, veio posso_gastar (0.20, 2ª comparar_categorias:0.102)
- "posso gastar mais com lazer esse mes por favor" esperado orcamento_categoria, veio gastos_categoria (0.07, 2ª posso_gastar:0.048)
- "posso gastar mais com transporte esse mes por favor" esperado orcamento_categoria, veio comparar_categorias (0.05, 2ª comparar_meses:0.039)
- "vlaeu demais" esperado agradecimento, veio elogio (0.20, 2ª agradecimento:0.188)
- "posso gastar mais com moradia esse mes" esperado orcamento_categoria, veio posso_gastar (0.13, 2ª comparar_meses:0.092)
- "posso gastar mais com transporte esse mes" esperado orcamento_categoria, veio comparar_categorias (0.08, 2ª posso_gastar:0.081)
- "posso gastar mais com lazer esse mes" esperado orcamento_categoria, veio gastos_categoria (0.13, 2ª posso_gastar:0.104)
- "quanto ta na poupanca" esperado contas_saldo, veio caixinha_status (0.91, 2ª acao_guardar:0.438)
- "quanto ta na poupanca" esperado contas_saldo, veio caixinha_status (0.91, 2ª acao_guardar:0.438)
- "qual conta vnece primeiro" esperado fixos_vencimento, veio economizar (0.10, 2ª contas_saldo:0.038)
- "quando vence a fatura" esperado cartao_fatura, veio fixos_vencimento (0.64, 2ª cartao_fatura:0.385)
- "vaelu demais" esperado agradecimento, veio elogio (0.21, 2ª agradecimento:0.183)
- "sobrou quanto na minha conta" esperado saldo, veio contas_saldo (0.55, 2ª saldo:0.105)
