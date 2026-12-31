# Meu Bolso 1.5.0 — expansão de intenções do Bibo

- Intenções: 65 antigas + **205 novas** = **270 no total**.
- Espaço combinatório gerado e agregado por estatísticas suficientes: **114,831,360 exemplos**, cerca de **861,235,200 tokens**. Não é iteração frase a frase: para Naive Bayes, contar cada molde multiplicado pelo número exato de combinações de abertura/fecho/slot/ruído produz a mesma contagem de features. Iterar centenas de milhões em Python puro nesta VM (o treino de 1,2 milhão levou 1809s) não cabe na tarde nem na RAM livre.
- Validação real amostrada de moldes held-out distintos: **78,345/82,000 = 95.54%**; bateria manual **49/49 = 100.00%**.
- Modelo novo compacto: 476,744 bytes, 5,492 features, 184,500 pesos int8 podados. O classificador antigo e o generativo GRU continuam no app; este é um segundo cérebro de intenções.
- Números das respostas vêm dos dados/cálculo determinístico (BiboPowers), nunca do modelo.

## Famílias novas

- Análise determinística dos dados reais: médias, mediana, ticket, frequência, recorrência/assinaturas, gasto formiga, anomalia, tendências, projeções, cenários, orçamento, dívida, fatura, limite, Pix, taxas, rendimentos, duplicados, saúde financeira.
- Calculadoras com os números da pergunta: porcentagem, desconto, juros simples/compostos, parcela, divisão, salário dia/hora, meta, reserva, margem, equilíbrio.
- Educação financeira em primeira pessoa do Bibo.
- Ajuda/comandos do app, privacidade e offline.
- Social e personalidade do Bibo.
- Alertas, planos e memória expandidos.
