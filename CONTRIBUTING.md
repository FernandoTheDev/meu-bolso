# Como contribuir

Obrigado pelo interesse. O projeto é pequeno e direto, então o
processo também é.

## Antes de mexer

1. Clone o repositório.
2. Rode `./tools/setup-toolchain.sh` e `./build.sh` para confirmar que
   compila na sua máquina. Se já tem JDK 17 e Android SDK, exporte
   `JAVA_HOME` e `ANDROID_SDK_ROOT` e rode só o `./build.sh`.
3. Instale o APK gerado num aparelho ou emulador e use um pouco antes
   de mudar alguma coisa. Boa parte dos ajustes deste app veio de usar
   de verdade e notar detalhe.

## Commits

Usamos mensagens no padrão Conventional Commits, em português, um
assunto por commit:

- `feat:` recurso novo
- `fix:` correção de bug
- `refactor:` mudança interna sem mudar comportamento
- `docs:` só documentação
- `chore:` build, scripts, organização
- `test:` testes e harnesses

Exemplos:

```
feat: foto de perfil por pessoa
fix: barrinha de progresso não preenche com valor zero
docs: explica como compilar a partir de um clone limpo
```

A mensagem deve dizer o que mudou de um jeito que dê para entender
lendo só a lista de commits. Se a mudança precisa de explicação,
escreva o porquê no corpo do commit.

## Código

- Java simples, sem framework. A interface é desenhada no código,
  sem XML de layout. Mantenha esse caminho em vez de trazer uma
  biblioteca nova para resolver um problema pequeno.
- Comente onde o código não se explica sozinho: uma decisão, um
  cuidado com dado antigo, um número mágico. Não comente o óbvio.
- Nome de variável e método deve dizer o que a coisa é. Se precisou
  de comentário para explicar o nome, troque o nome.
- Nada de emoji na interface. Ícone é vetor desenhado no projeto.
- O app é offline. Mudança que pede internet, conta ou servidor
  precisa ser discutida antes, não só implementada.
- Dado de quem já usa o app não pode quebrar. Se mudar o formato de
  algo salvo, trate o formato antigo na leitura.

## Testando a mudança

- `./build.sh` precisa terminar sem erro.
- Se mexeu no assistente, rode os harnesses em `training/` que
  cobrem a parte alterada e confira o resultado antes e depois.
- Se mexeu em tela, olhe nos temas claro e escuro, e com valor zero,
  valor grande e texto longo. A maioria dos bugs visuais daqui foi
  número truncado ou espaço sobrando.
- Não existe emulador no fluxo atual de desenvolvimento, então diga
  no pull request o que você testou e onde.

## Assets binários

Fonte, modelo e ícones do launcher ficam codificados em
`assets-encoded/`. Se trocar algum deles, rode
`./tools/encode-assets.sh` e inclua os arquivos atualizados no mesmo
commit da mudança.

## Versionamento

A versão do app segue SemVer, no formato `X.Y.Z`:

- `X` (MAJOR) sobe em mudança incompatível ou mudança grande de
  produto, daquelas que mudam o que o app é.
- `Y` (MINOR) sobe quando entra recurso novo compatível com o que já
  existia.
- `Z` (PATCH) sobe em correção de bug e ajuste fino, sem recurso novo.

O `versionName` no manifest é essa versão. O `versionCode` do
Android é outra coisa: um número inteiro que sobe de 1 em 1 a cada
APK entregue, sem exceção, porque é ele que o aparelho usa para saber
que a atualização é mais nova.

Cada release aceita na `master` ganha uma tag no GitHub no formato
`vX.Y.Z`, apontando para o commit do merge.

A linha antiga de versões (até a 18.0) foi o desenvolvimento inicial.
A próxima entrega vira a base `1.0.0` e daí em diante vale a regra
acima.

## Branches e merge

A `master` é a branch estável: é o que está valendo. Ninguém faz push
direto nela.

A `dev` é a branch de integração, onde o trabalho se junta antes de
virar versão. Cada assunto nasce em branch própria e entra na `dev`:

- `feat/nome-curto` para recurso novo
- `fix/nome-curto` para correção

Quando a `dev` está pronta, abre o pull request da `dev` para a
`master`. Quem revisa e aceita o merge é o mantenedor do projeto. Se
ele pedir ajuste, o ajuste vai na branch do assunto (ou na `dev`, se
for ajuste de integração), e o merge só acontece depois do aceite.
