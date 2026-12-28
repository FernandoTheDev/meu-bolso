# Auditoria do código (preparação para o repositório)

Leitura feita ao preparar o projeto para ser público, com foco em quem
clona e precisa entender e compilar. Nada aqui mudou comportamento do
app; as correções foram de documentação, build e comentários.

## O que foi corrigido

- `build.sh` dependia de caminhos fixos da máquina do autor
  (`~/workspace/tools/...`) e da keystore pessoal. Agora ele resolve
  tudo a partir da pasta do projeto, aceita `JAVA_HOME`,
  `ANDROID_SDK_ROOT`, `KEYSTORE` e `OUT_APK` por variável de ambiente
  e gera uma keystore de debug local quando não há uma indicada.
- A versão do APK estava escrita em dois lugares (manifest e
  `build.sh`). Agora o build lê `versionCode`/`versionName` do
  manifest.
- Assets binários (fonte, modelo, ícones) não estavam no
  repositório, então um clone não compilava. Eles agora vão
  codificados em `assets-encoded/`, com hash conferido no build.
- Comentários de cabeçalho desatualizados: o `AssistantBrain` ainda
  falava dos números da v12 e o `GenerativeBrain` descrevia a
  arquitetura antiga do modelo. Atualizados para o que está embarcado.
- README reescrito sem frase de efeito, com o caminho de compilação
  testado num clone limpo.

## Dívidas conhecidas (não corrigidas agora)

- `MainActivity.java` tem mais de 9 mil linhas: telas, navegação,
  assistente e estatísticas no mesmo arquivo. Funciona e está
  organizado por seções, mas separar por tela facilitaria a leitura de
  quem chega. É refatoração grande; só vale com teste em aparelho a
  cada passo.
- A paleta de cores vive em campos estáticos trocados na troca de
  tema. Simples e funciona, mas pede cuidado: qualquer tela nova
  precisa reler as cores ao ser desenhada.
- Há vários `catch (Exception ignored)` em leitura de dado salvo e
  conversão de número. Na prática eles protegem contra dado antigo ou
  entrada inválida, mas escondem erro de verdade quando acontece.
  Vale revisar um a um e registrar ou tratar melhor.
- A persistência é `SharedPreferences` com JSON. Para o tamanho atual
  atende, mas backup, busca e migração ficariam mais simples com um
  banco local. Mudança desse tamanho só com plano de migração testado.
- Os scripts de treino em `training/` foram escritos para rodar na
  máquina do autor, com os dados baixados ao lado. Eles documentam
  como o modelo foi feito, mas retreinar do zero exige baixar as bases
  de novo (fontes em `training/data/SOURCES.md`) e leva horas. O app
  não depende disso para compilar: os pesos prontos estão no repo.
