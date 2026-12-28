# Meu Bolso v14 — escala de dados e pesos

## Dados reais (bases públicas licenciadas)

Detalhe completo e licenças em `data/SOURCES.md`.

- Linhas nos arquivos parquet baixados: **1.151.424**
  (Gigaverbo 2 shards 823.984; Aira 50.000; Wiki-Chat-PT 27.984;
  Orca 64.081; Wikipédia pt 1 shard 185.375).
- Mantido após filtro português/qualidade/PII/toxicidade e dedup SHA-1:
  **306.222 conversas únicas** (Gigaverbo 220.000, Aira 45.000,
  Wiki-Chat-PT 19.548, Orca 21.674) + **67.276 textos únicos**
  (Wikipédia pt) = **373.498 itens, 33.053.734 tokens (palavras)**.
  49.341 conversas casam com palavra-chave de finanças.
- Corpus do generativo: 298.126 sequências (180.000 respostas reais
  amostradas por stride, 90.000 frases de texto, 28.126 sintéticas de
  domínio), **18.128.954 tokens**; após corte de sequência (≤32),
  91.589 sequências de treino + 2.833 held-out (2.493 reais, 340 sintéticas).
- Corpus do classificador: **1.199.988 exemplos sintéticos**
  (377.930 frases normalizadas únicas), **65 intenções** (4 novas:
  cartao_fatura, orcamento_categoria, contas_saldo, fluxo_caixa).
  BPE 8.041 tokens/8.000 merges e embeddings dim 128 treinados também
  sobre 260.000 documentos reais amostrados (co-ocorrência de
  1.220.000 frases, 3.179.379 pares PPMI>0).
- Nenhum texto verbatim das bases vai no APK: só derivados
  (BPE, embeddings, pesos). OSCAR gated (401) e CulturaX sem licença:
  não usados. Nenhuma fonte CC-BY-NC.

## Classificador (vs v13)

- Held-out test (6.500 frases, famílias distintas): **86,55%**
  (v13: 86,23% com 61 intenções; v14 tem 65).
- Bateria manual (97 frases): **95,88%** (v13: 95,51% em 89).
- Regressão do print: "Onde gastei mais dinheiro?" →
  comparar_categorias (conf 0,995); "Eu gastei mais no mercado?" →
  comparar_categorias (0,578); "qual meu maior gasto?" → maior_gasto
  (0,999). No app, guardas determinísticas respondem direto com
  categoria top/valor/%/top-3, sem clarificação.
- Estresse ampliado: **3.574 casos rotulados (+48 fora do domínio,
  +7 ambíguos), 95,97%**. Não é comparável direto com os 99,26% da
  v13 (1.348 casos, sem as 4 intenções novas): as fraquezas são
  justamente saldo×contas_saldo, contas_saldo×caixinha e
  cartao_fatura×fixos_vencimento, cobertas no app pelas guardas de
  `BolsoFeatures.featureAnswer` (fatura/limite/orçamento/poupança/
  posso gastar com categoria orçada respondem pelas ferramentas).
- Asset do classificador: 3.044.186 bytes, 455.000 pesos int16
  (top-7.000/intenção), carga Java 510 ms desktop, 3,53 ms/frase.

## Curva de escala do generativo (GRU, mesmo corpus/held-out)

Experimento A–D com 1.000 passos, batch 32, Adam, BPTT NumPy com
gradiente conferido (erro relativo ~1,6e-7); int8 no asset. Leitura
honesta: com o mesmo número de passos, aumentar vocab/hidden piorou
a perplexidade real (modelo maior subtreinado; o gargalo é passo de
treino nesta CPU, não o celular). A variante E mantém o vocabulário
enxuto de A, sobe embedding 64→96 e hidden 128→192 (0,50M→0,80M
parâmetros, +61%) e treina 2.000 passos: foi a melhor em todas as
perplexidades e é a embarcada. Temperatura final 0,75/top-k 10
(sweep 0,55–0,95: 100/100 aceitas em todas, 98 únicas a 0,75).
RAM estimada dos modelos no aparelho: classificador ~15 MB +
generativo float ~3,2 MB (matrizes planas) — bem abaixo do teto de
64 MB. Geração estimada no A54: <150 ms/frase (desktop 12,1 ms em
CPU compartilhada; Java com buffers reutilizados, sem alocação no
loop quente).

| Variante | emb/hidden/vocab | Parâmetros | Asset int8 | PPL held | PPL real | PPL sint. | Geração desktop |
|---|---|---:|---:|---:|---:|---:|---:|
| A | 64/128/2.199 | 498.519 | 526.115 B | 10,04 | 13,81 | 2,32 | 5,9 ms/frase |
| B | 96/192/3.499 | 1.177.675 | 1.222.343 B | 11,31 | 16,61 | 1,95 | 13,5 ms/frase |
| C | 128/256/4.499 | 2.027.795 | 2.085.786 B | 11,67 | 17,72 | 1,83 | 20,3 ms/frase |
| D | 160/320/5.999 | 3.347.279 | 3.425.282 B | 12,47 | 18,99 | 1,77 | 35,3 ms/frase |
| E (escolhida, 2.000 passos) | 96/192/2.199 | 801.975 | 830.147 B | 7,91 | 10,89 | 1,70 | 12,1 ms/frase |

Referência v13 (0,5M, corpus 30.675 sequências): PPL geral 6,2 /
real 24,4 / sintética 1,6 — a PPL geral não é comparável (v14 tem
proporção muito maior de texto real no held-out); a PPL real caiu
de 24,4 para 13,81 já na variante A com os dados em escala.
