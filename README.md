# Meu Bolso

App Android para controlar gastos do dia a dia, pensado para ser usado
por duas pessoas no mesmo aparelho. Funciona offline, os dados ficam no
celular e não precisa de conta.

Versão atual: 1.4.0 (versionamento semântico; a antiga 18.0 é a base desta versão). Android 7.0 ou mais novo.

## O que dá para fazer

- Lançar entradas e gastos com categoria, conta, tags e quem lançou
- Usar perfis separados, cada um com foto, e ver quanto cada um gastou
- Ter mais de uma conta ou carteira e transferir entre elas
- Cadastrar cartão de crédito com limite, fatura e compras parceladas
- Anotar custos fixos do mês e marcar quando pagou
- Criar caixinhas para juntar dinheiro para um objetivo
- Definir orçamento por categoria e receber aviso ao passar do limite
- Ver estatísticas por categoria, pessoa, mês, semana e dia
- Buscar no extrato, exportar CSV e fazer backup em JSON
- Bloquear o app com PIN e, se quiser, biometria
- Receber o fechamento do Meu Caixa com um clique: o Bolso abre e lança
  sozinho, separado por loja e por forma de pagamento, sem copiar e colar.
  A ligação é feita uma única vez, na primeira importação; depois, em
  Perfil, Ferramentas, Integração com o Meu Caixa, dá para escolher
  perfil, conta, modo detalhado ou resumido e desligar quando quiser.
  Reenviar o mesmo fechamento atualiza os lançamentos, sem duplicar
- Conectar os bancos pelo Open Finance pessoal da Pluggy (Passport),
  um Passport para cada pessoa, somente leitura: o extrato entra como
  lançamento local, sem duplicar ao sincronizar de novo. Para atualizar,
  é só puxar a tela inicial para baixo
- Fatura e dívida com lógica própria: pagar fatura de cartão cujas
  compras já estão no app não conta o gasto de novo; fatura de cartão
  externo, renegociação, quitação e parcela de empréstimo contam como
  saída do mês em Dívidas e financiamentos, sem virar consumo. Nome de
  banco sozinho não classifica nada: quando é ambíguo, o app pergunta
  de forma discreta no extrato e aprende a resposta por contraparte
- Conferência do mês com auditoria por lançamento: cada entrada e
  gasto do mês mostra se entra nos indicadores, a categoria e o
  motivo. Resgate de cofrinho não é receita, rendimento conta uma
  vez e estorno abate o gasto. Em Perfil, Movimentações de dinheiro,
  dá para incluir transferências para contas próprias e saques nos
  indicadores, desligado por padrão
- Categorização inteligente e adaptativa, offline: estabelecimentos
  conhecidos são reconhecidos sozinhos, dúvida vira sugestão para
  confirmar e recategorizar um lançamento ensina o app a reconhecer
  aquele destinatário nas próximas vezes, tudo guardado só no aparelho
- Tema claro ou escuro

O mascote se chama Bibo. É um urso desenhado no próprio código, sem
imagem externa. Ele pisca, olha para onde a pessoa toca e muda de
expressão conforme o uso: óculos de sol no tema claro, sonolento no
escuro, comemorando quando entra dinheiro ou quando guarda na caixinha.

## Assistente

O app tem um assistente que responde perguntas sobre os lançamentos,
tipo "quanto gastei esse mês?" ou "onde gastei mais?". Ele roda no
aparelho, sem internet.

Vale deixar claro o tamanho dele: é um modelo pequeno, treinado para
esse assunto. Não é um assistente geral e não sabe responder qualquer
coisa. Os números das respostas vêm dos dados lançados no app, não do
modelo. Ele também guarda planos que a pessoa menciona na conversa
(uma viagem, por exemplo) e pode lembrar de acompanhar, se a pessoa
ativar os lembretes.

Na versão 1.5.0 o Bibo ganhou um segundo cérebro de intenções:
são 270 intenções no total (65 antigas e 205 novas de análise dos
dados, calculadoras, educação financeira, ajuda do app e conversa),
treinadas sobre um espaço combinatório de 114.831.360 exemplos
sintéticos próprios agregados por estatísticas suficientes, sem dado
externo novo. O relatório com método, métricas e limites honestos
está em `training/EXPANSION_REPORT.md`. Os números continuam vindo
dos dados e de cálculo determinístico, nunca do modelo.

Os scripts de treino e os relatórios ficam na pasta `training/`. As
fontes dos dados e as licenças de cada uma estão em
`training/data/SOURCES.md`.

## Privacidade

Os dados ficam no aparelho e não tem servidor nosso. A única conexão
com banco é opcional: o Open Finance pessoal via Pluggy Passport, que
cada pessoa configura com as próprias credenciais, somente leitura.
Nesse caso o app fala com a API da Pluggy na hora de sincronizar e
guarda o resultado localmente; o segredo fica criptografado no
aparelho e fora de backup e CSV. As permissões são internet (só para
essa sincronização), notificação, para os lembretes do assistente
quando a pessoa ativa, e biometria, para desbloquear com o dedo
quando a pessoa usa PIN.

## Como compilar

Não usa Gradle. O build chama `aapt2`, `javac`, `d8`, `zipalign` e
`apksigner` direto, por um script.

Num Linux, a partir de um clone limpo:

```bash
./tools/setup-toolchain.sh
./build.sh
```

O primeiro comando baixa o JDK 17 e as partes do Android SDK que o
build usa, e guarda tudo em `.cache/`. O segundo gera o APK em
`build/meu-bolso.apk`, assinado com uma chave de debug gerada na hora.

Se você já tem JDK 17 e Android SDK instalados, pode pular o primeiro
comando e apontar as variáveis:

```bash
export JAVA_HOME=/caminho/do/jdk17
export ANDROID_SDK_ROOT=/caminho/do/android-sdk
./build.sh
```

Pré-requisitos do script de setup: `curl`, `unzip`, `tar` e `python3`.
Ele foi feito para Linux x86_64. Em outro sistema, instale o JDK 17 e
o SDK (build-tools 34 e platform android-34) do jeito normal e use as
variáveis acima.

A fonte Sora, os pesos do modelo e os ícones do launcher são arquivos
binários. Eles estão no repositório codificados em base64, na pasta
`assets-encoded/`, porque o primeiro envio ao GitHub só aceitava
arquivos de texto. O build decodifica e confere o hash de cada um
antes de compilar. Não precisa fazer nada manual.

## Estrutura do código

- `src/br/com/fernandothedev/exemplo/` — o app em Java
  - `MainActivity.java` — telas principais, navegação e assistente
  - `BolsoFeatures.java` — contas, cartões, orçamentos, backup e PIN
  - `AssistantBrain.java` — classifica a pergunta e monta a resposta
  - `GenerativeBrain.java` — o modelinho que varia o texto das respostas
  - `MascotView.java` — o Bibo, desenhado em Canvas
  - `CheckinReceiver.java` — lembretes locais do assistente
- `res/` — ícones vetoriais e tema
- `assets-encoded/` — fonte, modelo e ícones do launcher em base64
- `training/` — treino do modelo, testes e relatórios
- `tools/` — scripts de setup e de assets
- `docs/` — auditoria do código e plano de commits

## Estado do projeto

É um projeto pessoal, em uso real e mudando com frequência. O
histórico de versões está no `CHANGELOG.md`. Contribuições são
bem-vindas; o `CONTRIBUTING.md` explica o básico, incluindo o padrão
de mensagens de commit.

## Licença

O código deste projeto está sob a Apache License 2.0. Veja o arquivo
`LICENSE`.

Duas coisas não são cobertas por essa licença porque não são do
projeto:

- A fonte Sora segue a licença dela, a SIL Open Font License 1.1,
  que está em `licenses/Sora-OFL.txt`.
- Os dados usados no treino do modelo vieram de bases públicas com
  licenças próprias (Apache 2.0 e CC-BY-SA, conforme a fonte). Os
  créditos e as condições estão em `training/data/SOURCES.md`. O que
  vai no app são só os pesos treinados, nenhum texto dessas bases.
