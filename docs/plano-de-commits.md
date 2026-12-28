# Plano de commits do envio inicial

O repositório começa vazio. Em vez de um commit gigante com tudo, o
envio inicial vai em commits separados por assunto, nesta ordem. Assim
a lista de commits conta como o projeto é montado.

1. `chore: estrutura inicial do projeto`
   Manifest, tema, ícones vetoriais, `.gitignore` e `LICENSE`.
2. `feat: telas principais, lançamentos e estatísticas`
   `MainActivity.java` e recursos de tela.
3. `feat: contas, cartões, orçamentos, backup e PIN`
   `BolsoFeatures.java`.
4. `feat: assistente local com memória e lembretes`
   `AssistantBrain.java`, `GenerativeBrain.java` e
   `CheckinReceiver.java`.
5. `feat: Bibo, o mascote do app`
   `MascotView.java`.
6. `chore: assets do app codificados para o repositório`
   `assets-encoded/` (fonte Sora, pesos do modelo, ícones do
   launcher) e a licença da fonte em `licenses/`.
7. `chore: build reproduzível a partir de um clone limpo`
   `build.sh` e scripts em `tools/`.
8. `docs: treino do modelo, fontes de dados e relatórios`
   Pasta `training/` (scripts, harnesses e relatórios; os dados
   brutos ficam fora, ver `.gitignore`).
9. `docs: README, guia de contribuição e changelog`
   `README.md`, `CONTRIBUTING.md`, `CHANGELOG.md` e `docs/`.

Depois disso, cada atualização entra com o prefixo certo (`feat:`,
`fix:`, `refactor:`, `docs:`, `chore:`, `test:`), um assunto por
commit, como está no `CONTRIBUTING.md`. A versão do app é SemVer
(`X.Y.Z`): MAJOR para mudança incompatível ou grande de produto,
MINOR para recurso novo compatível, PATCH para correção. O
`versionCode` sobe de 1 em 1 a cada APK entregue, e cada release
aceita na `master` ganha tag `vX.Y.Z`. A versão 18.0 do
desenvolvimento inicial vira a base `1.0.0` na próxima entrega.
Detalhe no `CONTRIBUTING.md`.

## Branches no envio inicial

A `master` é a branch estável e não recebe push direto, nem no
começo. O envio inicial sobe na branch `dev`, com os commits na ordem
acima, e abre um pull request da `dev` para a `master`. O Fernando
revisa e aceita o merge. Depois disso vale o fluxo normal: cada
assunto nasce em `feat/...` ou `fix/...`, entra na `dev`, e da `dev`
sai o pull request para a `master`, merge só com o aceite dele.
