# Meu Bolso v14 — modelo generativo (GRU neural local, em escala)

- Variante escolhida E: embedding 96 -> GRU hidden 192 -> vocabulário
  2.199; **801.975 parâmetros** (+61% vs v13), int8 no asset
  (830.147 bytes). Treino BPTT manual em NumPy (gradiente conferido,
  erro relativo ~1,6e-7), Adam, 2.000 passos, batch 32, seq até 32.
- Curva de escala completa (A 0,5M / B 1,18M / C 2,03M / D 3,35M /
  E 0,80M) em `SCALE_REPORT.md`: com passos iguais, vocabulário
  grande subtreinou e piorou a PPL real; E (vocab enxuto, hidden
  maior, mais passos) venceu.
- Corpus de treino: 298.126 sequências (180.000 respostas reais,
  90.000 frases de texto, 28.126 sintéticas de domínio),
  18.128.954 tokens (palavras). Bases reais em escala: 306.222
  conversas + 67.276 textos mantidos após filtro (33.053.734 tokens
  no total extraído; fontes/licenças em data/SOURCES.md).
- Held-out: 2.833 sequências; perplexidade geral **7,9**, só reais
  **10,9** (v13: 24,4), só sintéticas **1,7**.
- Geração desktop: 12 ms/frase; sweep de temperatura (aceitas/100):
  0,55=100 (97 únicas), 0,65=100 (97), 0,75=100 (98), 0,85=100 (97),
  0,95=100 (99). Temperatura final no app: **0,75, top-k 10**.
- Segurança: números viram `<num>`; geração com dígito/repetição é
  descartada no app; fatos vêm das ferramentas internas. Não é LLM
  de conhecimento geral: é um LM pequeno de domínio.

## Amostras geradas (temperatura 0,75)

- [social] Pensando bem, pode perguntar sem cerimônia, eu respondo com os seus dados reais isso muda o jogo no fim do mês.
- [motivacao] Então, reserva de emergência é liberdade de dizer não quando precisa.
- [financas] Na prática, caixinha é dinheiro separado com objetivo, fora do saldo do dia a dia quer montar um plano rápido?
- [explicacao] Olha, minha conta é simples: entradas menos gastos, separado por categoria e pessoa quer montar um plano rápido?
- [financas] Cartão de crédito não é renda extra, é o data de pagar.
