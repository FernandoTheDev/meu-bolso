# Baterias de fuzz reproduzíveis

Os geradores e as seeds das baterias executadas vivem em
`tests/FuzzBatteries.java`, para validação independente: qualquer
pessoa roda e obtém exatamente os mesmos casos.

## Como rodar

```bash
APP=.
SRC=$APP/src/br/com/fernandothedev/exemplo
javac -encoding UTF-8 -d build/tests \
  $SRC/Types.java $SRC/Money.java $SRC/FinanceTime.java \
  $SRC/FinanceProjection.java $SRC/InformalFinance.java \
  tests/FuzzBatteries.java

# bateria de regressão (a que entra no tests/run-tests.sh)
java -cp build/tests br.com.fernandothedev.exemplo.FuzzBatteries

# bateria ampliada: N casos em cada bateria aleatória
java -cp build/tests br.com.fernandothedev.exemplo.FuzzBatteries 100000
```

## O que cada bateria executa de verdade

Contagens de casos **efetivamente executados**, não espaço
combinatório teórico:

| Bateria | Seed | Regressão | Ampliada (argumento N) |
|---|---|---|---|
| Temporal combinatória (permutações de posição do marcador) | 20261231 | 648 exaustivos | 648 exaustivos |
| Informal aleatória (1–4 ações, conectores, abreviação, cortesia) | 424242 | 5.000 | N |
| Identidade semântica (exclusividade/negação por rótulo) | 777001 | 5.000 | N |
| Entidades numéricas (quantidade, horário, pessoas) | 13579 | 5.000 | N |

O esperado é conhecido por construção do gerador, nunca derivado
do parser. A bateria temporal valida o timestamp final de
`FinanceProjection.pendingEntry()`, não só a extração.

Histórico: na 1.8.2 foram executados 100.000 casos financeiros +
80.006 temporais/negação/numérico/ambíguos + 20.000 de validação
inédita com geradores descartáveis; a partir da 1.8.3 os
geradores acima são a fonte reproduzível dessas baterias, e a
rodada ampliada de 100.000 por bateria aleatória reproduz a
escala com seeds registradas.
