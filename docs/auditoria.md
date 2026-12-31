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

## Auditoria de 31/12/2026 (1.3.9)

Feita a pedido do Fernando, com as skills de revisão instaladas
(diagnóstico, segurança, verificação antes de concluir). Achados e
o que foi feito:

- **Médio, corrigido:** PIN com SHA-256 rápido e salt. PIN de 4 a 6
  dígitos cai em força bruta em segundos com as preferências na
  mão. Agora PBKDF2-HmacSHA256 com 120 mil iterações, migração
  automática do hash antigo no primeiro desbloqueio correto.
- **Médio, registrado:** `android:allowBackup="true"` deixa o
  backup automático do Android guardar as preferências financeiras
  (o segredo do Open Finance fica fora, criptografado no Keystore).
  Desligar muda a restauração em aparelho novo; decisão do dono,
  não corrigido no escuro.
- **Baixo, corrigido:** formatação de dinheiro duplicada em três
  lugares, duas com `NumberFormat` novo por chamada e divisão por
  `100.0` (double perde centavo em valor grande). Unificada em
  `Money.java`, inteira e testada.
- **Baixo, corrigido:** `MascotView` alocava RectF/Path novos a cada
  quadro animado. Agora reusa os objetos.
- **Baixo, corrigido:** imports mortos em quatro arquivos.
- **Estrutura:** modelos de dados e componentes da marca saíram da
  MainActivity (`Models.java`, `BolsoViews.java`); 10.877 para
  10.641 linhas. Separar as telas (home, extrato, estatísticas,
  assistente, perfil) continua sendo a dívida grande: cada tela
  compartilha estado, paleta e componentes com a casca, e separar
  sem teste em aparelho a cada passo arrisca o comportamento que
  hoje bate com o banco. Fica para uma refatoração por tela, com
  print de conferência a cada uma.
- `catch (Exception ignored)` seguem existindo (68 no total):
  a maioria protege leitura de dado salvo antigo e conversão de
  entrada. Revisar um a um com registro de erro é trabalho futuro;
  trocar todos de uma vez sem reproduzir cada caminho esconderia
  regressão.
