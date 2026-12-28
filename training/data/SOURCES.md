# Fontes reais em português — Meu Bolso v13

Amostras baixadas em 27–28/12/2026 via API pública do Hugging Face
(`https://huggingface.co/api/datasets/<ds>` para licença e
`https://datasets-server.huggingface.co/rows?...` para as linhas, em blocos
de 100 com offsets aleatórios espalhados pelo split). Nenhum pacote foi
instalado (sem pyarrow no ambiente; a rows API em JSON bastou).
Licenças abaixo foram reverificadas na API na data do download.

## Arquivos gerados

- `real_conversations.jsonl` — 21.743 pares `{"source", "license", "user", "assistant"}` (~15 MB)
- `real_texts.jsonl` — 6.846 textos `{"source", "license", "text"}` (~3,3 MB)

Total: 28.589 itens. Cerca de 8.468 conversas e 2.053 textos casam com
palavras-chave de finanças pessoais/cotidiano (dinheiro, gasto, orçamento,
boleto, Pix, mercado, aluguel etc.) — a seleção priorizou esses itens
dentro de cada fonte, mantendo o restante variado.

## Filtros aplicados

- Português por heurística de stopwords (pt ≥ en e pelo menos 2 stopwords pt).
- Conversa: usuário de 8–400 caracteres; assistente de 20–600 caracteres
  (respostas de 600–900+ truncadas na última frase completa até 600;
  na segunda passada, respostas longas em prosa do Gigaverbo/Wiki-Chat-PT
  também foram truncadas assim, mas listas/código longos foram descartados).
- Textos: parágrafos de 120–1.200 caracteres (truncados em frase quando maiores).
- Removidos itens com URL, e-mail, CPF, padrão de telefone, bloco de código,
  markdown pesado (títulos/tabelas/negrito repetido), densidade alta de
  símbolos, toxicidade óbvia (lista curta de palavrões/termos de ódio) e
  duplicatas por hash SHA-1 do texto normalizado.
- Markdown leve (negrito, links, crases) foi limpo do texto mantido.
- Validação final: 0 duplicatas, 0 ocorrências de URL/e-mail/CPF/código
  nos arquivos entregues.

## Por fonte

### Polygl0t/gigaverbo-v2-sft (config `general`, split `train`)
- URL: https://huggingface.co/datasets/Polygl0t/gigaverbo-v2-sft
- Licença verificada na API: **Apache-2.0**
- Baixado: 22.000 linhas (~62,1 MB de JSON da rows API), de um total de 1.235.976
- Mantido: **9.965 pares** em `real_conversations.jsonl`
- Derivado previsto: frases de conversa/instrução em pt para intenções e
  vocabulário do assistente offline.
- Atribuição: manter aviso de licença Apache-2.0 nos créditos/licenças do app.

### nicholasKluge/instruct-aira-dataset-v3 (split `portuguese`)
- URL: https://huggingface.co/datasets/nicholasKluge/instruct-aira-dataset-v3
- Licença verificada na API: **Apache-2.0**
- Baixado: 9.000 linhas (~64,4 MB de JSON), de um total de 50.000
  (conversas multiturno geram vários pares por linha)
- Mantido: **5.000 pares** (teto aplicado; havia 8.022 candidatos após filtro)
- Derivado previsto: idem Gigaverbo, com viés de cotidiano/finanças na seleção.
- Atribuição: aviso Apache-2.0 nos créditos/licenças do app.

### Antonio23AI/Wiki-Chat-PT (split `train`)
- URL: https://huggingface.co/datasets/Antonio23AI/Wiki-Chat-PT
- Licença verificada na API: **CC-BY-SA-4.0**
- Baixado: 15.000 linhas (~25,7 MB de JSON), de um total de 27.984
- Mantido: **4.336 pares** (respostas factuais longas truncadas em frase até 600 caracteres)
- Derivado previsto: perguntas/respostas factuais curtas em pt-BR.
- Atribuição necessária: creditar "Antonio23AI/Wiki-Chat-PT (CC-BY-SA-4.0)"
  e indicar alterações (truncamento/filtro). Material derivado de conteúdo
  CC-BY-SA deve ser compartilhado sob a mesma licença — se o APK embutir
  texto derivado verbatim, incluir a atribuição e a licença nos créditos;
  estatísticas agregadas (TF-IDF/ngramas) são o uso mais seguro.

### rhaymison/orca-math-portuguese-64k (split `train`)
- URL: https://huggingface.co/datasets/rhaymison/orca-math-portuguese-64k
- Licença verificada na API: **Apache-2.0**
- Baixado: 5.500 linhas (~6,3 MB de JSON), de um total de 64.081
- Mantido: **2.442 pares** (amostra menor, como pedido)
- Derivado previsto: raciocínio aritmético curto em português (útil para
  perguntas de conta/orçamento).
- Atribuição: aviso Apache-2.0 nos créditos/licenças do app.

### wikimedia/wikipedia (config `20231101.pt`, split `train`)
- URL: https://huggingface.co/datasets/wikimedia/wikipedia
- Licença verificada na API: **CC-BY-SA-3.0 / GFDL**
- Baixado: 3.800 artigos (~9,0 MB de JSON), de um total de 1.112.246
- Mantido: **6.846 parágrafos** em `real_texts.jsonl` (120–1.200 caracteres;
  seções "Ver também/Referências/Ligações externas/Bibliografia" removidas)
- Derivado previsto: texto corrido em português para vocabulário, ngramas
  e estatísticas de linguagem do modelo local.
- Atribuição necessária: creditar "Wikipédia em português, via
  wikimedia/wikipedia (CC-BY-SA-3.0/GFDL)" e indicar alterações
  (seleção de parágrafos/truncamento). Mesma observação share-alike acima.

## Não utilizadas

- **oscar-corpus/OSCAR-2301** (CC0-1.0 na API): acesso **gated manual** —
  a datasets-server respondeu HTTP 401 sem aceite/autenticação. Não baixado.
- **CulturaX**: licença não declarada na API — não utilizado, como instruído.
- Nenhuma fonte CC-BY-NC entrou nos arquivos entregues.

## Limitações e observações de qualidade

- Parte do Gigaverbo/Aira é tradução automática: há frases ocasionalmente
  estranhas ("nonusage de transições") e respostas em formato de lista;
  o filtro removeu código/markdown pesado, mas não revisa fluência.
- A heurística de português é por stopwords — pode deixar passar algum
  espanhol/português europeu (a Wikipédia pt mistura pt-BR e pt-PT).
- Truncamento em 600 caracteres pode cortar o raciocínio final de algumas
  respostas; o corte é sempre em fim de frase.
- A detecção de PII/toxicidade é por regex/lista curta: boa para o óbvio,
  não é garantia absoluta. Recomenda-se uma passada de revisão antes de
  embutir qualquer texto verbatim no APK; para estatísticas agregadas o
  risco é bem menor.
- Os bytes "baixados" são o JSON da rows API (com overhead de metadados),
  não o tamanho dos parquets originais.

---

# v14 — escala (milhões de tokens)

Baixado em 28/12/2026 via parquet público do Hugging Face
(`refs/convert/parquet`), lido com pyarrow em streaming por
`extract_v14.py` (mesmos filtros de português/qualidade/PII/toxicidade/
dedup SHA-1 da v13; assistente truncado em frase até 600 caracteres).
Arquivos brutos em `data/raw_v14/` (não vão para o APK).

## Linhas nos arquivos baixados

| Arquivo | Fonte | Linhas no arquivo |
|---|---|---:|
| gigaverbo.parquet (shard 0000) | Polygl0t/gigaverbo-v2-sft general (Apache-2.0) | 411.992 |
| gigaverbo2.parquet (shard 0002) | Polygl0t/gigaverbo-v2-sft general (Apache-2.0) | 411.992 |
| aira.parquet | nicholasKluge/instruct-aira-dataset-v3 portuguese (Apache-2.0) | 50.000 |
| wikichat.parquet | Antonio23AI/Wiki-Chat-PT (CC-BY-SA-4.0) | 27.984 |
| orca.parquet | rhaymison/orca-math-portuguese-64k (Apache-2.0) | 64.081 |
| wikipedia1.parquet (shard 0001) | wikimedia/wikipedia 20231101.pt (CC-BY-SA-3.0/GFDL) | 185.375 |
| **Total** | | **1.151.424** |

Amostragem: Gigaverbo stride 2 + `instruct_score >= 3.0`; Aira e
Wiki-Chat-PT integrais; Orca stride 2; Wikipédia stride 2 com
1 parágrafo por artigo (diversidade > volume). Tetos por fonte para
não deixar uma fonte dominar: Gigaverbo 220 mil, Aira 45 mil,
Wiki-Chat-PT até 30 mil, Orca até 25 mil pares.

## Mantido após filtro/dedup (`extract_v14_stats.json`)

- Conversas: **306.222 pares únicos** — Gigaverbo 220.000,
  Aira 45.000, Wiki-Chat-PT 19.548, Orca 21.674.
  Tokens (palavras): **30.103.532**. Com palavra-chave de finanças:
  49.341 conversas.
- Textos: **67.276 parágrafos únicos** da Wikipédia pt.
  Tokens (palavras): **2.950.202**.
- **Total mantido: 373.498 itens, 33.053.734 tokens (palavras)**,
  todos únicos após dedup por hash do texto normalizado.
- Arquivos: `real_conversations_v14.jsonl`, `real_texts_v14.jsonl`.

Uso: só derivados no APK (BPE, embeddings, pesos do classificador e
do GRU generativo). Nenhum texto verbatim das bases é embutido.
Atribuições/licenças como na seção v13 acima e em
Perfil → Sobre o modelo no app. OSCAR segue gated (401) e CulturaX
sem licença declarada: não utilizados. Nenhuma fonte CC-BY-NC.

Nota: os parquets brutos (~1,5 GB) foram removidos após a extração
para não inflar o workspace; a extração é reproduzível baixando os
mesmos shards das URLs acima e rodando `extract_v14.py`. Os
`.jsonl` filtrados e `extract_v14_stats.json` ficam.
