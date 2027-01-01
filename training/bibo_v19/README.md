# Bibo v19 — classificador unificado e arbitragem calibrada

Evolução arquitetural a partir de
`workspace/your_files/bibo-pesquisa-neural/bibo-evolucao-arquitetura-neural.md`.
Sem GPU dedicada: tudo treinado em CPU com numpy puro.

## O que mudou

- **Um espaço de decisão só**: as 65 intenções históricas e as 205 da
  expansão viram 269 nomes únicos (há uma duplicada, `ajuda_tema`, nos
  dois conjuntos) + classe fora de domínio. Acaba a competição entre
  dois cérebros disjuntos decidida por ordem de execução.
- **Modelo vencedor**: linear hasheado tipo fastText (palavra
  uni/bigrama + char 3–5 gramas, FNV-1a, 8.192 buckets, sem
  vocabulário fechado), temperatura de calibração. Pesos INT8 por
  linha no asset `assets/model/bibo_unified.bin` (2.250.748 bytes),
  formato próprio versionado BIBU v3, inferência Java pura com
  buffers reutilizados. Candidatos nos mesmos dados/dev:
  emb32 macro-F1 0,9239, emb64 0,9417, mlp64 0,8878,
  linear 0,9505 (CNN em `results/train-final.log`). O gargalo de
  embedding perdia para o linear direto; complexidade sem ganho
  não entrou.
- **Normalização leve** (`normalize.py` = `BiboNormalize.java`):
  preserva significado — sem colapso de sinônimos, sem stemming, sem
  verbo virando saudação. A normalização antiga ganhou representação
  dupla para conceitos que ela apagava (padaria+mercado etc.).
- **Arbitragem**: o unificado decide em probabilidade calibrada; o
  segundo cérebro só responde com concordância ou evidência forte
  (score/margem/cobertura/evidência positiva). `wideMargin` não aceita
  mais score negativo sem evidência positiva.
- **Frame semântico** (`BiboFrame.java`): modalidade
  pergunta/relato/comando/hipótese/desejo/correção/cancelamento,
  direção, negação e confiança necessária por risco da ação.
- **Verificador de fatos** (`BiboFactCheck.java`): trecho gerado com
  valor fora dos fatos autorizados é descartado.
- **Protótipos pessoais** (`BiboPrototypes.java`): aprendizado
  estruturado por perfil, só de correção confirmada, influência
  limitada, editável/reversível, sem backpropagation no aparelho.
- **GRU**: amostragem top-k com seleção parcial O(vocab×k) e buffers
  reutilizados, sem ordenar o vocabulário por token.

O modelo interpreta e propõe; cálculo, permissão, validação e
execução continuam determinísticos.

## Dados e honestidade experimental

- Treino: moldes TRAIN das 65 + núcleos das 205 com moldes
  gramaticais novos + fora de domínio genérico. Sem dado pessoal,
  sem texto externo.
- Dev: moldes HELDOUT das 65 + moldes disjuntos das 205. Vazamento
  zero por forma normalizada (verificado em `dataset.py`).
- `data/frozen.tsv`: bateria final gerada antes do treino, moldes e
  seed próprios, hash em `data/frozen.sha256`. Só executada no fim.
  Limite: moldes do mesmo autor do sistema, não de usuários reais —
  mede generalização de sintaxe/ruído, não português livre de rua.
- `data/manual.tsv`: paráfrases livres escritas à mão, só reporte.
- Números de espaço combinatório não são apresentados como exemplos
  treinados: treino real é o que está em `data/train.tsv`.

## Reproduzir

```bash
cd training/bibo_v19
python3 dataset.py          # train/dev + labels, seeds fixas
python3 frozen_eval.py      # bateria congelada + hash (antes do treino)
python3 train_unified.py --candidates emb32,emb64,mlp64,lin,cnn
python3 train_final.py   # vencedor linear + exportacao BIBU v3
```

Baseline 1.8.3 e avaliação final usam os harnesses Java
(`BaselineHarness.java`, `UnifiedHarness.java`) compilados com os
fontes do app; comandos exatos no relatório da versão.

## Preparação para GPU futura

O pipeline separa dados (`dataset.py`), normalização
(`normalize.py`, espelhada em Java) e exportação (BIBU v1). Um
encoder aluno maior (BiGRU/Transformer destilado) pode ser treinado
em GPU sobre os mesmos conjuntos e exportado para um formato BIBU v2
com o mesmo contrato de saída: intenção + probabilidade calibrada +
embedding do documento. A arbitragem, o frame, o verificador e os
protótipos não dependem da arquitetura interna do classificador.
