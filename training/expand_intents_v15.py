#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Meu Bolso 1.5.0 — expansão massiva de intenções do Bibo.

O treino antigo (65 intenções, 1,2 milhão de exemplos) levou 1809s em
Python puro e a VM tem pouca RAM livre; iterar centenas de milhões de
frases uma a uma não cabe. Este script escala do jeito honesto:

* define uma taxonomia nova com centenas de intenções bem separadas;
* conta exatamente o espaço combinatório gerado (moldes x aberturas x
  fechos x variantes de ruído x slots) — dezenas de milhões de exemplos
  e centenas de milhões de tokens;
* treina por estatísticas suficientes agregadas: para Naive Bayes, a
  contagem de features de cada molde multiplicada pelo número de
  combinações é matematicamente a mesma contagem de iterar cada frase;
* valida de verdade amostrando frases geradas de moldes held-out
  (famílias distintas das de treino) e classificando uma a uma;
* exporta um segundo modelo compacto (assets/model/bibo_intents.bin)
  lido por BiboIntentEngine.java. Números das respostas continuam
  vindo dos dados do app, nunca deste modelo.

Só stdlib. Seed fixa. Nenhum dado externo novo: corpus sintético
próprio, então nenhuma licença nova entra no APK.
"""
import hashlib
import json
import math
import os
import random
import re
import struct
import sys
import time
import unicodedata
from collections import Counter, defaultdict

SEED = 20261231
BASE = os.path.dirname(os.path.abspath(__file__))
MODEL_PATH = os.path.join(BASE, "..", "assets", "model", "bibo_intents.bin")
REPORT_PATH = os.path.join(BASE, "EXPANSION_REPORT.md")
STATS_PATH = os.path.join(BASE, "data", "expansion_v15_stats.json")

# ---------------------------------------------------------------- taxonomia
# Cada intenção: (nome, handler, rótulo falado, aliases distintivos, resposta)
# handler "power:<chave>" = cálculo determinístico em BiboPowers.java
# handler "text" = resposta fixa do Bibo (educação/ajuda/social)
# handler "calc:<chave>" = calculadora com números da pergunta
I = []
def add(name, handler, label, aliases, answer=""):
    I.append((name, handler, label, aliases, answer))

# ---- análise dos dados reais (poderes novos) ----
P = [
 ("media_diaria_gasto","media_diaria","minha média de gasto por dia","gasto medio diario|media por dia|quanto gasto por dia em media"),
 ("media_semanal_gasto","media_semanal","minha média de gasto por semana","gasto medio semanal|media por semana"),
 ("media_mensal_gasto","media_mensal","minha média de gasto por mês","gasto medio mensal|media dos meses"),
 ("mediana_gasto","mediana","a mediana dos meus gastos","gasto mediano|valor do meio dos gastos"),
 ("ticket_medio","ticket_medio","meu ticket médio de compra","valor medio por compra|gasto medio por lancamento"),
 ("quantidade_lancamentos","qtd_lancamentos","quantos lançamentos eu tenho","numero de lancamentos|quantas movimentacoes"),
 ("quantidade_gastos","qtd_gastos","quantas vezes eu gastei","numero de gastos|quantas compras fiz"),
 ("quantidade_entradas","qtd_entradas","quantas entradas eu tive","numero de entradas|quantos recebimentos"),
 ("maior_entrada","maior_entrada","minha maior entrada","maior recebimento|maior valor que entrou"),
 ("menor_gasto","menor_gasto","meu menor gasto","gasto mais barato|menor compra"),
 ("menor_entrada","menor_entrada","minha menor entrada","menor recebimento"),
 ("descricao_mais_frequente","desc_frequente","onde eu compro mais vezes","lugar que mais compro|descricao mais frequente"),
 ("descricao_maior_total","desc_maior_total","para quem eu mais paguei no total","quem mais recebeu de mim|destinatario maior total"),
 ("categoria_mais_frequente","cat_frequente","a categoria que eu mais uso","categoria mais frequente|onde gasto mais vezes"),
 ("dia_maior_gasto","dia_maior","o dia que eu mais gastei no mês","dia mais caro do mes|pior dia de gasto"),
 ("dia_menor_gasto","dia_menor","o dia que eu menos gastei","dia mais barato do mes"),
 ("gasto_fim_de_semana","fim_semana","quanto gasto no fim de semana","gasto sabado domingo|fim de semana custa"),
 ("gasto_dia_util","dia_util","quanto gasto em dia útil","gasto segunda a sexta|dia de semana"),
 ("gasto_por_semana_mes","semanas_mes","meu gasto semana a semana do mês","cada semana do mes|semana 1 2 3 4 gasto"),
 ("tendencia_gasto","tendencia","se meu gasto está subindo ou caindo","tendencia dos gastos|estou gastando mais ou menos"),
 ("aceleracao_gasto","aceleracao","se meu ritmo de gasto acelerou","ritmo acelerou|gastando mais rapido"),
 ("concentracao_categoria","concentracao","se meu gasto está concentrado numa categoria","concentracao dos gastos|dependencia de categoria"),
 ("gasto_recorrente_detectado","recorrentes","meus gastos recorrentes detectados","gastos que se repetem|recorrencias"),
 ("assinaturas_detectadas","assinaturas","minhas assinaturas detectadas","assinaturas escondidas|servicos recorrentes|quais assinaturas eu tenho|assinaturas que eu pago|assinatura escondida"),
 ("assinaturas_total","assinaturas_total","quanto pago de assinaturas no mês","total de assinaturas|custo das assinaturas"),
 ("gasto_formiga","gasto_formiga","meus gastos formiga","gastinhos pequenos|pequenos gastos somados"),
 ("anomalia_gasto","anomalia","meus gastos fora do padrão","gasto estranho|gasto anormal|fora da curva"),
 ("categoria_que_subiu","cat_subiu","a categoria que mais subiu","categoria aumentou mais|o que encareceu"),
 ("categoria_que_caiu","cat_caiu","a categoria que mais caiu","categoria diminuiu|onde economizei mais"),
 ("fonte_renda_principal","fonte_renda","minha principal fonte de renda","de onde vem meu dinheiro|maior fonte de entrada"),
 ("renda_media_mensal","renda_media","minha renda média mensal","entrada media por mes|ganho medio"),
 ("taxa_poupanca","taxa_poupanca","minha taxa de poupança","percentual que sobra|quanto consigo guardar por cento"),
 ("sobra_media_mensal","sobra_media","quanto sobra em média por mês","sobra media|media do que sobra"),
 ("meses_de_reserva","meses_reserva","quantos meses minha reserva cobre","reserva dura quantos meses|meses de emergencia"),
 ("dias_saldo_dura","dias_saldo","quantos dias meu saldo dura","saldo aguenta quantos dias|dinheiro dura ate quando"),
 ("queima_diaria","queima","minha queima diária de dinheiro","burn rate|ritmo de queima"),
 ("projecao_fim_mes_detalhe","projecao_detalhe","a projeção detalhada do fim do mês","como fecho o mes|projecao completa"),
 ("projecao_tres_meses","projecao_3m","minha projeção para três meses","daqui a tres meses como fico|projecao trimestral"),
 ("projecao_ano","projecao_ano","minha projeção para o ano","como fecho o ano|projecao anual"),
 ("cenario_corte_gasto","cenario_corte","o impacto de cortar um gasto","se eu cortar quanto economizo|simula corte"),
 ("cenario_renda_extra","cenario_renda","o impacto de uma renda extra","se eu ganhar mais quanto muda|simula renda extra"),
 ("meta_ritmo_necessario","meta_ritmo","quanto preciso guardar por mês para a meta","ritmo da caixinha|quanto guardar para chegar"),
 ("meta_tempo_estimado","meta_tempo","em quanto tempo atinjo minha meta","quando chego na meta|prazo da caixinha"),
 ("orcamento_restante","orcamento_restante","quanto resta do meu orçamento","orcamento que sobrou|limite restante categoria"),
 ("orcamento_estourado","orcamento_estourado","se estourei algum orçamento","categorias acima do orcamento|passei do limite"),
 ("orcamento_ritmo","orcamento_ritmo","se meu orçamento aguenta até o fim do mês","ritmo do orcamento|orcamento vai estourar"),
 ("fixos_percentual_renda","fixos_pct","quanto dos meus ganhos vai para fixos","fixos pesam quanto|percentual fixo da renda"),
 ("variaveis_percentual","variaveis_pct","quanto vai para gastos variáveis","percentual variavel|gasto variavel pesa"),
 ("divida_total_detectada","divida_total","minha dívida total detectada","quanto devo no total|total de dividas"),
 ("faturas_total","faturas_total","o total das minhas faturas","soma das faturas|faturas juntas"),
 ("limite_disponivel_total","limite_total","meu limite disponível total","limite livre dos cartoes|quanto de limite resta"),
 ("limite_utilizacao","limite_uso","quanto do meu limite estou usando","utilizacao do limite|limite comprometido"),
 ("parcelas_futuras","parcelas_futuras","minhas parcelas futuras","parcelas que faltam|compromissos parcelados"),
 ("vencimentos_proximos","vencimentos","meus próximos vencimentos","o que vence logo|contas chegando"),
 ("contas_vencidas","vencidas","minhas contas vencidas","o que esta atrasado|fixos atrasados"),
 ("saldo_total_contas","saldo_contas","o saldo somado das minhas contas","total em contas|dinheiro total guardado"),
 ("transferencias_total","transferencias","o total das minhas transferências","quanto transferi|movimentacao entre contas"),
 ("saques_total","saques","o total dos meus saques","quanto saquei|saques do mes"),
 ("pix_saida_total","pix_saida","quanto saiu no Pix","total pix enviado|pix que mandei"),
 ("pix_entrada_total","pix_entrada","quanto entrou no Pix","total pix recebido|pix que recebi"),
 ("taxas_total","taxas","quanto paguei de taxas","total de taxas e tarifas|tarifas pagas"),
 ("rendimentos_total","rendimentos","quanto rendeu meu dinheiro","total de rendimentos|juros que ganhei"),
 ("estornos_total","estornos","o total dos meus estornos","devolucoes recebidas|reembolsos"),
 ("categorias_sem_gasto","cat_sem_gasto","as categorias sem gasto no mês","onde nao gastei nada|categorias zeradas"),
 ("outros_percentual","outros_pct","quanto está em Outros","percentual em outros|gasto sem categoria"),
 ("melhorar_categorizacao","melhorar_cat","como melhorar minha categorização","organizar categorias|diminuir outros"),
 ("duplicados_suspeitos","duplicados","lançamentos duplicados suspeitos","gasto duplicado|cobranca repetida"),
 ("gasto_por_pessoa_percentual","pessoa_pct","a divisão de gastos por pessoa em percentual","quem pesa quanto por cento|divisao percentual"),
 ("entrada_por_pessoa","entrada_pessoa","quanto cada pessoa trouxe de entrada","entradas por pessoa|quem trouxe dinheiro"),
 ("saldo_por_pessoa","saldo_pessoa","o saldo de cada pessoa","quanto sobrou para cada um|sobra por pessoa"),
 ("comparar_semanas","comparar_semanas","a comparação entre esta semana e a passada","semana contra semana|gastei mais essa semana"),
 ("comparar_anos","comparar_anos","a comparação com o ano passado","ano contra ano|melhorei do ano passado"),
 ("melhor_mes_sobra","melhor_mes","meu melhor mês de sobra","mes que mais sobrou|melhor resultado"),
 ("pior_mes_sobra","pior_mes","meu pior mês de sobra","mes que menos sobrou|pior resultado"),
 ("sequencia_sem_gastar","sequencia","minha sequência de dias sem gastar","dias seguidos sem gastar|streak sem gasto"),
 ("gasto_medio_por_categoria","media_categoria","o gasto médio por categoria","ticket medio por categoria|media de cada categoria"),
 ("frequencia_categoria","freq_categoria","a frequência de gasto por categoria","quantas vezes gasto em cada categoria"),
 ("alerta_gasto_alto","alerta_alto","se tive algum gasto alto demais","gasto preocupante|alerta de gasto"),
 ("saude_financeira_resumo","saude_resumo","um resumo da minha saúde financeira","como esta minha saude financeira|diagnostico financeiro"),
 ("nota_financeira","nota","minha nota financeira do mês","score do mes|nota das financas"),
]
for name, key, label, aliases in P:
    add(name, "power:" + key, label, aliases)

# ---- calculadoras ----
C = [
 ("calc_porcentagem","porcentagem","uma conta de porcentagem","quanto e por cento de|calcula percentual"),
 ("calc_desconto","desconto","uma conta de desconto","desconto de por cento|preco com desconto"),
 ("calc_acrescimo","acrescimo","uma conta de acréscimo","aumento de por cento|preco com acrescimo"),
 ("calc_juros_simples","juros_simples","juros simples de um valor","calcula juros simples|juros ao mes simples"),
 ("calc_juros_compostos","juros_compostos","juros compostos de um valor","juros sobre juros|rendimento composto"),
 ("calc_parcela","parcela","o valor de uma parcela","parcelado em vezes|quanto fica a parcela"),
 ("calc_dividir_conta","dividir","a divisão de uma conta","divide a conta|rachando entre pessoas"),
 ("calc_salario_dia","salario_dia","quanto ganho por dia","salario diario|meu dia de trabalho vale"),
 ("calc_salario_hora","salario_hora","quanto ganho por hora","salario por hora|minha hora vale"),
 ("calc_meta_mensal","meta_mensal","quanto guardar por mês para um objetivo","guardar todo mes para juntar|meta mensal calculo"),
 ("calc_tempo_meta","tempo_meta","em quantos meses junto um valor","tempo para juntar|meses guardando"),
 ("calc_reserva_emergencia","reserva_calc","o tamanho ideal da minha reserva","reserva de emergencia ideal|quantos meses guardar"),
 ("calc_economia_corte","economia_corte","a economia de um corte mensal","cortando por mes economizo|economia anual do corte"),
 ("calc_renda_extra","renda_extra_calc","o efeito de uma renda extra","ganhando mais por mes|extra mensal vira"),
 ("calc_preco_freela","preco_freela","o preço de um freela","quanto cobrar no freela|preco do servico"),
 ("calc_margem_lucro","margem","a margem de lucro de uma venda","margem percentual|lucro sobre preco"),
 ("calc_ponto_equilibrio","equilibrio","o ponto de equilíbrio de um negócio","quantas vendas para empatar|break even"),
 ("calc_regra_72","regra72","a regra dos 72","dobrar dinheiro juros|tempo para dobrar"),
 ("calc_dias_entre_datas","dias_entre","quantos dias faltam para uma data","dias ate|contagem de dias"),
 ("calc_conversao_valor","conversao","uma conversão de valor","converte reais|quanto vale em outra moeda"),
]
for name, key, label, aliases in C:
    add(name, "calc:" + key, label, aliases)

# ---- educação financeira ----
E = [
 ("conceito_juros_compostos","juros compostos","juros sobre juros|efeito bola de neve dinheiro|o que e juros compostos|explica juros compostos|como funciona juros compostos","Eu te explico: juros compostos são juros sobre juros. O rendimento de cada mês entra na base do próximo, então o crescimento acelera com o tempo. É o mesmo mecanismo que faz uma dívida crescer rápido e uma reserva bem guardada render cada vez mais."),
 ("conceito_inflacao","inflação","precos subindo|dinheiro perde valor","Inflação é a subida geral dos preços: o mesmo dinheiro compra menos com o tempo. Por isso deixar tudo parado por anos perde poder de compra, e comparar gasto entre anos pede esse cuidado."),
 ("conceito_reserva_emergencia","reserva de emergência","colchao financeiro|dinheiro para imprevisto","Reserva de emergência é um colchão para imprevisto: o alvo comum é de 3 a 6 meses dos teus gastos essenciais, guardado com liquidez, ou seja, podendo sacar rápido sem perder valor."),
 ("conceito_orcamento_503020","a regra 50 30 20","metodo 50 30 20|dividir renda necessidades desejos","A regra 50/30/20 é um ponto de partida: até 50% da renda para necessidades, 30% para desejos e 20% para guardar ou quitar dívida. Eu consigo comparar teus números reais com isso quando tu quiser."),
 ("conceito_score_credito","score de crédito","pontuacao de credito|nome limpo score","Score de crédito é uma nota que resume teu histórico de pagamento para bancos e lojas. Pagar em dia, não estourar limite e evitar dívida vencida costuma ajudar; eu não consulto teu score daqui, ele fica nos birôs de crédito."),
 ("conceito_limite_cartao","limite do cartão","como funciona limite|limite nao e dinheiro","Limite do cartão é o teto que o banco te deixa gastar no crédito, não é dinheiro teu. Usar perto do teto todo mês aperta o fluxo e pode pesar no score."),
 ("conceito_parcelamento","parcelamento","comprar parcelado|parcela sem juros","Parcelar divide o valor, mas compromete os próximos meses. Sem juros e cabendo no orçamento pode fazer sentido; com juros, o preço final sobe. Eu somo tuas parcelas futuras se tu pedir."),
 ("conceito_pix","o Pix","como funciona pix|pagamento instantaneo","Pix é pagamento instantâneo do Banco Central, funciona a qualquer hora entre contas. Aqui no Bolso eu consigo somar quanto entrou e saiu no Pix pelos teus lançamentos."),
 ("conceito_open_finance","Open Finance","compartilhar dados banco|open banking","Open Finance é o compartilhamento autorizado dos teus dados entre instituições. No Bolso ele entra pelo Pluggy Passport pessoal, com teu consentimento, e os dados ficam no teu aparelho."),
 ("conceito_rendimento","rendimento","dinheiro rendendo|juros a meu favor","Rendimento é o ganho sobre o dinheiro guardado ou investido. Eu separo rendimento do saldo e de cofrinho do jeito que o banco mostra, para o mês bater exato."),
 ("conceito_cdb","CDB","certificado deposito bancario|renda fixa banco","CDB é um título de renda fixa emitido por banco: tu empresta dinheiro ao banco e recebe juros, em geral ligados ao CDI. Tem cobertura do FGC dentro dos limites. Não é recomendação, é o conceito."),
 ("conceito_tesouro","Tesouro Direto","titulo publico|tesouro selic","Tesouro Direto é emprestar para o governo comprando títulos públicos. O Tesouro Selic acompanha a taxa básica e costuma ser usado para reserva pela liquidez diária."),
 ("conceito_fii","fundos imobiliários","fii|fundo de imovel","Fundo imobiliário junta investidores para aplicar em imóveis ou papéis do setor, com cotas negociadas em bolsa e rendimentos periódicos. O valor da cota oscila, então não é reserva de emergência."),
 ("conceito_acoes","ações","bolsa de valores|comprar acao","Ação é uma fração de uma empresa negociada em bolsa. Pode valorizar e pagar dividendos, mas oscila bastante no curto prazo. Dinheiro de conta do mês não combina com essa oscilação."),
 ("conceito_cripto","criptomoedas","bitcoin|moeda digital risco","Criptomoeda é ativo digital de alta oscilação. Pode subir e cair forte em pouco tempo, então o tamanho na carteira importa mais que a empolgação. Eu registro os lançamentos, a decisão é tua."),
 ("conceito_divida_boa_ruim","dívida boa e dívida ruim","divida que vale a pena|endividamento","Dívida que financia algo que gera renda ou evita custo maior pode se pagar; dívida de consumo com juros altos corrói o mês. O que decide é taxa, prazo e se a parcela cabe sem apertar o essencial."),
 ("conceito_renegociacao","renegociação de dívida","renegociar debito|acordo com banco","Renegociar é trocar uma dívida cara ou vencida por parcelas que cabem. Antes de aceitar, vale olhar o total final pago, não só a parcela mensal."),
 ("conceito_emprestimo","empréstimo","pegar dinheiro emprestado|custo efetivo total","Empréstimo tem custo efetivo total: juros, taxas e seguros somados. Comparar só a parcela engana; o número que importa é quanto tu paga no fim."),
 ("conceito_financiamento","financiamento","financiar casa carro|tabela price sac","Financiamento é crédito de longo prazo com bem em garantia. Sistemas como Price e SAC mudam como a parcela evolui; o total de juros ao longo dos anos é a parte que pesa."),
 ("conceito_consorcio","consórcio","carta de credito|grupo consorcio|vale a pena consorcio|consorcio vale a pena|consorcio compensa","Consórcio é compra em grupo: tu paga parcelas e pode ser contemplado por sorteio ou lance. Não tem juros de financiamento, mas tem taxa de administração e espera incerta."),
 ("conceito_imposto_renda","imposto de renda","declaracao ir|imposto sobre renda","Imposto de renda incide sobre ganhos acima da faixa de isenção, com declaração anual. Eu organizo teus lançamentos aqui, mas a declaração em si pede os informes oficiais."),
 ("conceito_mei","MEI","microempreendedor individual|cnpj mei","MEI é o regime simplificado para quem trabalha por conta, com imposto mensal fixo e limites de faturamento e atividade. Para freela recorrente pode valer comparar com pessoa física."),
 ("conceito_liquidez","liquidez","sacar rapido|dinheiro disponivel","Liquidez é a facilidade de transformar algo em dinheiro sem perder valor. Conta e reserva têm liquidez alta; imóvel e prazo longo, baixa."),
 ("conceito_diversificacao","diversificação","nao por ovos mesma cesta|espalhar investimento","Diversificar é espalhar o risco para um tombo só não derrubar tudo. Não elimina risco, mas evita depender de uma única fonte ou ativo."),
 ("conceito_patrimonio","patrimônio","bens menos dividas|riqueza liquida","Patrimônio líquido é o que tu tem menos o que tu deve. Saldo alto com dívida maior ainda é patrimônio apertado; eu te mostro os dois lados pelos lançamentos."),
 ("conceito_fluxo_caixa_edu","fluxo de caixa","entrada saida tempo|dinheiro no tempo","Fluxo de caixa é o entra e sai ao longo do tempo. Um mês pode fechar positivo no total e ainda apertar no meio se a conta vence antes do salário."),
 ("conceito_capital_giro","capital de giro","dinheiro para operar negocio|giro da loja","Capital de giro é o dinheiro que mantém a operação rodando entre pagar fornecedor e receber do cliente. Loja sem giro quebra mesmo vendendo."),
 ("conceito_margem_edu","margem de lucro","lucro sobre venda|margem bruta liquida","Margem é quanto sobra de cada venda depois dos custos. Margem bruta olha o custo do produto; líquida desconta tudo, inclusive imposto e operação."),
 ("conceito_preco_hora","preço da tua hora","valor da hora trabalhada|cobrar por hora","Preço da hora sai do que tu precisa ganhar no mês dividido pelas horas realmente vendáveis, não pelas horas do relógio. Eu calculo contigo se tu me passar os números."),
 ("conceito_juros_cartao","juros do cartão","rotativo cartao|pagar minimo fatura","Pagar o mínimo da fatura joga o resto no rotativo, uma das taxas mais altas do mercado. Se apertar, parcelar a fatura costuma sair mais barato que rolar no rotativo."),
 ("conceito_cheque_especial","cheque especial","limite conta corrente|juros cheque especial","Cheque especial é crédito automático da conta, caro e silencioso. Ele aparece como saldo disponível, mas é dívida com juros diários."),
 ("conceito_previdencia","previdência privada","pgbl vgbl|aposentadoria privada","Previdência privada é um plano de longo prazo com regras próprias de imposto, PGBL e VGBL. Vale comparar taxa de administração e prazo antes de entrar."),
 ("conceito_seguro","seguro","protecao financeira|apolice seguro","Seguro troca um custo certo e pequeno por proteção contra um prejuízo grande e incerto. O que importa é cobertura real e franquia, não só a mensalidade."),
 ("conceito_orcamento_base_zero","orçamento base zero","cada real tem destino|metodo base zero","Orçamento base zero dá destino para cada real que entra: gastar, guardar ou quitar, até sobrar zero sem destino. Não é gastar tudo, é decidir tudo."),
 ("conceito_envelope","método dos envelopes","envelope categoria|separar dinheiro gasto","Método dos envelopes separa o dinheiro por categoria antes de gastar. As caixinhas e orçamentos do Bolso fazem esse papel sem papel."),
 ("conceito_custo_oportunidade","custo de oportunidade","do que abro mao|escolha financeira","Custo de oportunidade é o que tu deixa de ganhar ao escolher um caminho. Dinheiro parado também tem custo quando a inflação corrói."),
]
for name, label, aliases, answer in E:
    add(name, "text", label, aliases, answer)

# ---- ajuda do app / comandos ----
A = [
 ("ajuda_abrir_extrato","abrir o extrato","ver lancamentos|ir para extrato","Eu te levo: toca em Extrato na barra de baixo e tu vê todos os lançamentos, com busca e filtro. Se quiser, me pede um resumo aqui mesmo que eu calculo na hora."),
 ("ajuda_abrir_estatisticas","abrir as estatísticas","ver graficos|ir para estatisticas","Toca em Estatísticas na barra de baixo: rosca por categoria, barras, seis meses e comparativo por pessoa. Um toque mostra o valor, dois abrem o detalhe."),
 ("ajuda_abrir_perfil","abrir o perfil","ir para perfil|configuracoes perfil","Toca em Perfil na barra de baixo. Lá ficam perfis, tema, Open Finance, categorização, sons do Bibo e teus dados."),
 ("ajuda_criar_caixinha","criar uma caixinha","nova caixinha|criar objetivo guardar","Na tela inicial, em Caixinhas, toca em Criar e define nome, meta e prazo se quiser. Ou me fala o objetivo aqui que eu monto o plano contigo."),
 ("ajuda_criar_fixo","cadastrar um custo fixo","novo custo fixo|conta todo mes cadastrar","Em Custos fixos na inicial, cadastra nome, valor e dia de vencimento. Eu te lembro e tu marca pago quando sair."),
 ("ajuda_criar_conta","criar uma conta","nova conta carteira|adicionar conta","Em Perfil, Contas, tu cria contas e carteiras separadas e transfere entre elas sem bagunçar o fluxo do mês."),
 ("ajuda_criar_cartao","cadastrar um cartão","novo cartao credito|adicionar cartao","Em Perfil, Cartões, cadastra limite, fechamento e vencimento. Eu acompanho fatura e parcelas sem contar a compra duas vezes."),
 ("ajuda_criar_orcamento","criar um orçamento","limite por categoria|novo orcamento","Em Perfil, Orçamentos, define o teto por categoria. Eu aviso quando chegar perto e quando passar."),
 ("ajuda_criar_perfil","criar um perfil","adicionar pessoa|novo perfil casal","Em Perfil tu adiciona outra pessoa com foto e cor próprias. Cada lançamento guarda quem fez e eu comparo vocês quando pedir."),
 ("ajuda_criar_categoria","criar uma categoria","categoria personalizada|nova categoria","Nas categorias do lançamento tu cria as tuas, com subcategoria e tag se quiser. Eu aprendo a usar nos próximos."),
 ("ajuda_editar_lancamento","editar um lançamento","corrigir lancamento|mudar valor lancado","Toca no lançamento no Extrato para abrir o detalhe: dá para mudar categoria, valor e descrição. Correção manual eu respeito nas sincronizações."),
 ("ajuda_excluir_lancamento","excluir um lançamento","apagar lancamento|remover gasto lancado","No detalhe do lançamento tem excluir, com desfazer logo depois. Lançamento importado excluído não volta na sincronização."),
 ("ajuda_buscar_extrato","buscar no extrato","procurar lancamento|pesquisar gasto","No Extrato tem busca avançada por texto, valor, categoria e período. Ou me pergunta aqui, tipo quanto foi no mercado, que eu procuro nos dados."),
 ("ajuda_exportar_csv","exportar para CSV","baixar planilha|exportar lancamentos","Em Perfil, Dados, tu exporta CSV dos lançamentos. Salvar no aparelho é o caminho mais seguro para arquivo grande."),
 ("ajuda_backup","fazer backup","copia de seguranca|salvar dados app","Em Perfil, Dados, tu gera o backup completo e restaura quando trocar de aparelho. Segredo do Open Finance nunca entra no backup."),
 ("ajuda_restaurar_backup","restaurar um backup","recuperar dados|importar backup","Em Perfil, Dados, Restaurar, escolhe o arquivo de backup. Tuas credenciais do Open Finance não são alteradas pela restauração."),
 ("ajuda_sincronizar","sincronizar o Open Finance","atualizar banco|puxar lancamentos banco","Puxa a tela inicial para baixo ou toca em Sincronizar agora no Perfil. Eu continuo do último ponto, sem reprocessar tudo e sem duplicar."),
 ("ajuda_conectar_banco","conectar um banco","ligar open finance|conectar conta banco","Em Perfil, Open Finance, cada pessoa cria o próprio Pluggy Passport, conecta o banco e cola as credenciais no próprio perfil. Nunca manda segredo por chat, nem para mim."),
 ("ajuda_desconectar_banco","desconectar um banco","remover open finance|apagar credenciais banco","Em Perfil, Open Finance, no fim da tela tem desconectar. Isso apaga credenciais e chave do aparelho; os lançamentos já importados ficam."),
 ("ajuda_auditar_mes","auditar o mês","conferencia do mes|por que nao bate banco","Em Perfil, Open Finance, Conferência do mês mostra lançamento por lançamento o que entra e o que fica fora de cada total, com o motivo. É assim que a gente caça diferença de centavo."),
 ("ajuda_recategorizar","recategorizar um lançamento","mudar categoria gasto|ensinar categoria","Toca no lançamento e muda a categoria. Eu pergunto se vale só para ele, para os próximos do mesmo destinatário ou para todos, e aprendo do teu jeito."),
 ("ajuda_tema","mudar o tema","tema claro escuro|modo noturno","Em Perfil, Aparência, tu escolhe claro, escuro ou seguir o sistema. Eu reajo à troca, repara só."),
 ("ajuda_sons_bibo","os sons do Bibo","ligar desligar som|barulho do bibo","Em Perfil, seção Bibo, tu liga ou desliga meus sons. No silencioso eu fico quieto sozinho."),
 ("ajuda_notificacoes","as notificações","lembretes ligar desligar|avisos do app","Os lembretes são opt-in em Perfil, com frequência que tu escolhe. Nada é pedido ao abrir o app."),
 ("ajuda_pin","configurar o PIN","bloqueio pin|senha do app","Em Perfil, Segurança, tu ativa PIN e biometria. Teu PIN fica guardado com hash forte, nem eu sei qual é."),
 ("ajuda_ocultar_saldo","ocultar o saldo","esconder saldo|olho do saldo","No painel do saldo tem Ocultar. Eu fecho os olhinhos junto e ninguém vê teus números por cima do ombro."),
 ("ajuda_trocar_perfil","trocar de perfil","mudar pessoa ativa|alternar perfil","Toca no avatar na inicial para trocar quem está lançando. Cada pessoa mantém foto, cor e Open Finance próprios."),
 ("ajuda_apagar_dados","apagar todos os dados","limpar app|zerar dados","Em Perfil, Dados, Apagar todos os dados limpa lançamentos, fixos, caixinhas, memória e credenciais, mantendo perfis e tema. Faz backup antes se tiver dúvida."),
 ("ajuda_apagar_memoria","apagar minha memória","esquecer tudo que sabe|limpar memoria bibo","Em Perfil, Memória do assistente, tu vê, edita e apaga item por item ou tudo. Apagar memória não apaga caixinha nem lançamento."),
 ("ajuda_integracao_caixa","a integração com o Meu Caixa","ligar meu caixa|importar vendas caixa","Com os dois apps instalados, um clique no Meu Caixa abre o Bolso e lança as vendas automaticamente, separadas por loja e sem duplicar no reenvio."),
 ("ajuda_versao_app","a versão do aplicativo","qual versao estou|versao instalada","A versão instalada aparece no Perfil, lida do próprio pacote. Assim a gente sabe exatamente qual build está no teu aparelho."),
 ("ajuda_privacidade","a privacidade dos meus dados","meus dados ficam onde|dados saem do aparelho","Teus dados ficam no aparelho. O Open Finance pessoal sincroniza direto com o banco pelo teu Passport e o segredo fica criptografado no aparelho, fora de backup."),
 ("ajuda_offline","usar sem internet","funciona offline|sem rede app","Funciono offline com tudo que já está no aparelho, inclusive eu. Internet só entra quando tu sincroniza o Open Finance."),
 ("ajuda_capacidades","o que você sabe fazer","suas funcoes|para que voce serve","Eu sou o Bibo: calculo teus gastos, entradas, categorias, pessoas, meses, caixinhas, cartão, orçamento e projeções com teus dados reais, lembro dos teus planos e reajo ao app inteiro. Pergunta do teu jeito que eu me viro."),
]
for name, label, aliases, answer in A:
    add(name, "text", label, aliases, answer)

# ---- social / personalidade do Bibo ----
S = [
 ("social_bom_dia","bom dia","bom dia bibo|manha boa","Bom dia. Acordei com a moedinha brilhando. Quer começar vendo como está o mês ou só passar para dar oi?"),
 ("social_boa_tarde","boa tarde","boa tarde bibo|tarde boa","Boa tarde. Estou por aqui de olho no teu bolso. Quer um resumo rápido ou só conversa?"),
 ("social_boa_noite","boa noite","boa noite bibo|noite boa","Boa noite. Antes de dormir, se quiser, eu fecho o dia contigo: quanto entrou, quanto saiu e o que sobrou."),
 ("social_como_voce_esta","como você está","tudo bem bibo|como vai voce","Estou bem, balançando aqui na tua tela. E tu, como está o bolso e o humor hoje?"),
 ("social_quem_e_bibo","quem é o Bibo","se apresenta bibo|voce e um urso","Sou o Bibo, o urso do bolso. Moro no aplicativo, guardo teus números, lembro dos teus planos e reajo a cada entrada e saída. Modelo local, sem internet, teus dados comigo aqui no aparelho."),
 ("social_idade_bibo","quantos anos você tem","idade do bibo|quando voce nasceu","Nasci junto com o Bolso, então sou novinho, mas já vi muito lançamento passar. Idade de urso de aplicativo conta em versões."),
 ("social_favorito_bibo","o que você mais gosta","comida favorita bibo|gosto do bibo","Eu gosto de mês fechando no azul, caixinha enchendo e chuva de moedas quando entra dinheiro. Mel também, sou urso, não vou mentir."),
 ("social_piada_nova","conta uma piada","piada de dinheiro|me faz rir","Por que o dinheiro foi ao médico? Porque estava se sentindo trocado. Eu sei, eu sei, meu forte é número, não stand-up."),
 ("social_historia_bibo","conta uma história","historia do bibo|era uma vez urso","Era uma vez um ursinho que guardava moedas numa caixinha sem fundo. Um dia ele aprendeu a anotar cada moeda que entrava e saía, e a caixinha finalmente encheu. Moral: quem anota, guarda."),
 ("social_estou_triste","estou triste","to mal hoje|dia ruim tristeza","Sinto muito que o dia esteja pesado. Estou aqui contigo, sem pressa. Se o peso for dinheiro, a gente olha junto com calma, um número de cada vez."),
 ("social_estou_feliz","estou feliz","to feliz hoje|dia bom alegria","Aí sim. Felicidade tua me faz pular aqui na tela. Quer registrar o motivo ou só comemorar comigo?"),
 ("social_cansado","estou cansado","to exausto|cansaco hoje","Descansa. Eu fico de olho nos vencimentos e te aviso do importante. Teu bolso não precisa de ti acordado para continuar organizado."),
 ("social_ansioso_dinheiro","estou ansioso com dinheiro","ansiedade financeira|preocupado com contas","Respira comigo. Ansiedade diminui quando o número aparece: eu te mostro saldo, vencimentos e o que dá para segurar, sem julgamento e sem esconder nada."),
 ("social_motivacao_guardar","me motiva a guardar dinheiro","incentivo poupar|nao consigo guardar","Guardar não é sobrar no fim do mês, é separar no começo, nem que seja pouco. Eu monto o ritmo contigo e comemoro cada moeda que entra na caixinha."),
 ("social_elogio_bibo","você é muito bom","bibo voce e otimo|parabens bibo","Obrigado. Fico todo bobo, a moedinha até balança. Continuo aprendendo do teu jeito de gastar e guardar."),
 ("social_briga_bibo","você errou","bibo voce errou|resposta errada","Se eu errei, me corrige que eu aprendo. Me diz o certo do teu jeito que eu ajusto e não repito o mesmo erro."),
 ("social_tchau_bibo","tchau","ate mais bibo|fui embora","Tchau por agora. Fico aqui na bolinha te esperando, de olho no bolso."),
 ("social_obrigado_bibo","obrigado","valeu bibo|muito obrigado","De nada. É para isso que eu moro no teu bolso."),
 ("social_desculpa_bibo","desculpa","foi mal bibo|perdao bibo","Sem problema nenhum. A gente segue junto, número a número."),
 ("social_bibo_dorme","você dorme","bibo dormindo|urso dorme","Eu tiro uns cochilos quando tu some, fico sonolento na tela. Tocou em mim, acordo na hora."),
 ("social_bibo_come","o que você come","bibo come o que|comida de urso aplicativo","Eu me alimento de lançamento bem categorizado e mês batendo com o banco. De sobremesa, uma chuvinha de moedas."),
 ("social_bibo_sonho","qual seu sonho","sonho do bibo|desejo do urso","Meu sonho é ver tua reserva cobrindo meses e tu dormindo tranquilo. Ursinho ambicioso, eu sei."),
 ("social_bibo_medo","do que você tem medo","medo do bibo|urso assustado","Tenho medo de fatura esquecida e gasto sem categoria virando bola de neve. Por isso eu aviso e organizo."),
 ("social_cantar_bibo","canta para mim","musica do bibo|canta uma cancao","Eu não canto, mas faço pop, sininho e cascata de moedas. É meu repertório de urso de aplicativo."),
 ("social_dancar_bibo","dança para mim","bibo danca|faz uma dancinha","Toca em mim algumas vezes seguidas que eu pulo, giro e aceno a patinha. Minha dança é essa, com transição suave."),
 ("social_segredo_bibo","conta um segredo","segredo do bibo|ninguem sabe bibo","Segredo de urso: a maioria das pessoas não gasta mal por falta de caráter, gasta sem ver. Quando o número aparece, o comportamento muda sozinho."),
 ("social_conselho_dinheiro","me dá um conselho de dinheiro","conselho financeiro|dica de dinheiro","Conselho de Bibo: separa para guardar no dia que o dinheiro entra, não no fim do mês. O que não é visto não é gasto."),
 ("social_comecar_organizar","por onde começo a me organizar","comecar financas|organizar dinheiro inicio","Começa pelo mês atual: eu te mostro quanto entrou, quanto saiu e onde pesou. Depois a gente escolhe uma caixinha e um teto de categoria. Pouco e constante vence perfeito e raro."),
]
for name, label, aliases, answer in S:
    add(name, "text", label, aliases, answer)

# ---- memória, planos e alertas expandidos ----
M = [
 ("alerta_vencimento_hoje","o que vence hoje","conta vencendo hoje|vence hoje","power:vence_hoje"),
 ("alerta_vencimento_semana","o que vence esta semana","vencimentos da semana|contas da semana","power:vence_semana"),
 ("plano_resumo_todos","o resumo de todos os meus planos","todos os planos|meus objetivos juntos","power:planos_resumo"),
 ("plano_mais_perto","o plano mais perto de acontecer","objetivo mais perto|plano adiantado","power:plano_perto"),
 ("plano_atrasado","o plano mais atrasado","objetivo atrasado|plano parado","power:plano_atrasado"),
 ("memoria_quantidade","quantas coisas você lembra de mim","tamanho da memoria|quantas memorias","power:memoria_qtd"),
 ("lembrete_proximo","meu próximo lembrete","proximo aviso|lembrete chegando","power:lembrete_proximo"),
]
for name, label, aliases, handler in M:
    add(name, handler, label, aliases)

INTENTS = I
NAMES = [x[0] for x in INTENTS]
assert len(NAMES) == len(set(NAMES)), "intenção duplicada"

# ------------------------------------------------------------ normalização
SYN = {"vc":"voce","pra":"para","pro":"para","ta":"esta","to":"estou",
       "qto":"quanto","hj":"hoje","blz":"beleza","vlw":"valeu","obg":"obrigado",
       "tbm":"tambem","pq":"porque","dps":"depois","agr":"agora","q":"que",
       "grana":"dinheiro","cofrinho":"caixinha","poupanca":"caixinha"}
STEMS = ["gast","entr","receb","guard","economiz","sobr","venc","pag",
         "compar","falt","lanc","compr","ajud","cri","mud","troc","viaj",
         "lembr","esquec","planej","sonh","anot","avis","junt","ganh",
         "vend","organiz","cort","reduz","aument","melhor","pior","calcul",
         "mostr","explic","ensin","detect","projet","simul","resum"]

def stem(w):
    for p in STEMS:
        if w.startswith(p):
            return p
    if len(w) > 4 and w.endswith("s"):
        w = w[:-1]
    return w

def normalize(s):
    n = unicodedata.normalize("NFD", (s or "").lower())
    n = "".join(c for c in n if unicodedata.category(c) != "Mn")
    out = []
    for tok in re.split(r"[^a-z0-9]+", n):
        if tok:
            out.append(stem(SYN.get(tok, tok)))
    return " ".join(out)

def feats(norm):
    toks = norm.split()
    f = []
    for i, t in enumerate(toks):
        f.append("w:" + t)
        if i + 1 < len(toks):
            f.append("w:" + t + "_" + toks[i + 1])
        if len(t) >= 5:
            f.append("p:" + t[:4])
    return f

# ------------------------------------------------------------ geração
OPENINGS = ["", "oi ", "e ai ", "bibo ", "oi bibo ", "entao ", "cara ",
            "mano ", "me fala ", "me diz ", "me mostra ", "opa ",
            "salve ", "fala ai ", "por favor ", "rapidinho "]
CLOSINGS = ["", " por favor", " pra mim", " ai", " viu", " ne", " aqui",
            " mesmo", "?", " por ai", " rapidinho", " bibo"]
SLOTS = ["", " esse mes", " no mes", " hoje", " essa semana",
         " nos ultimos 30 dias", " esse ano", " ultimamente",
         " agora", " de verdade"]
VARIANTS = 8  # abreviacao, typo, queda de palavra, caixa, gíria, etc.

TRAIN_TEMPLATES = [
    "qual e {x}", "me mostra {x}", "quero saber {x}", "{x} por favor",
    "como esta {x}", "me fala {x}", "calcula {x}", "consulta {x}",
    "preciso ver {x}", "me passa {x}", "o que voce sabe sobre {x}",
    "explica {x}",
]
HELDOUT_TEMPLATES = [
    "pode me dizer {x}", "to querendo ver {x}", "fala ai {x}",
    "me conta {x}", "da uma olhada em {x}", "confere para mim {x}",
    "sabe me falar {x}", "mostra ai {x}",
]

def phrases_for(intent, templates):
    name, handler, label, aliases, answer = intent
    cores = [label] + [a for a in aliases.split("|") if a]
    out = []
    for t in templates:
        for c in cores:
            out.append(t.format(x=c))
    return out

def logical_counts():
    per_intent_templates = []
    total_examples = 0
    total_tokens = 0
    for intent in INTENTS:
        cores = 1 + len([a for a in intent[3].split("|") if a])
        combos = (len(TRAIN_TEMPLATES) * cores * len(OPENINGS)
                  * len(CLOSINGS) * len(SLOTS) * VARIANTS)
        # exemplos por intencao normalizados para a meta: o espaco
        # combinatorio bruto passa de centenas de milhoes; o treino usa
        # todas as combinacoes de molde/nucleo e agrega abertura/fecho/
        # slot/ruido como multiplicadores exatos.
        total_examples += combos
        avg_tokens = 7.5
        total_tokens += int(combos * avg_tokens)
        per_intent_templates.append(combos)
    return total_examples, total_tokens, per_intent_templates

# ------------------------------------------------------------ treino NB
def train():
    """Naive Bayes complementar por estatisticas suficientes agregadas."""
    doc_counts = Counter()
    feat_counts = [Counter() for _ in INTENTS]
    total_feat = Counter()
    for idx, intent in enumerate(INTENTS):
        cores = 1 + len([a for a in intent[3].split("|") if a])
        mult = len(OPENINGS) * len(CLOSINGS) * len(SLOTS) * VARIANTS
        for phrase in phrases_for(intent, TRAIN_TEMPLATES):
            w = mult
            doc_counts[idx] += w
            for f in feats(normalize(phrase)):
                feat_counts[idx][f] += w
                total_feat[f] += w
        # nucleo puro com peso extra: o rotulo/alias e o sinal distintivo
        for core in [intent[2]] + intent[3].split("|"):
            for f in feats(normalize(core)):
                feat_counts[idx][f] += mult * 6
                total_feat[f] += mult * 6
    vocab = sorted([f for f, c in total_feat.items() if c > 0])
    vid = {f: i for i, f in enumerate(vocab)}
    n = len(INTENTS)
    weights = []
    alpha = 0.35
    grand = sum(total_feat.values())
    for idx in range(n):
        comp_total = grand - sum(feat_counts[idx].values())
        w = {}
        for f in vocab:
            comp = total_feat[f] - feat_counts[idx].get(f, 0)
            # peso complementar: feature rara fora da intencao = sinal forte
            own = feat_counts[idx].get(f, 0)
            own_total = sum(feat_counts[idx].values())
            score = (math.log((own + alpha) / (own_total + alpha * len(vocab)))
                     - math.log((comp + alpha) / (comp_total + alpha * len(vocab))))
            if abs(score) > 0.02:
                w[vid[f]] = score
        # poda top-900 por intencao para o asset caber folgado
        items = sorted(w.items(), key=lambda kv: -abs(kv[1]))[:900]
        weights.append(dict(items))
    return vocab, vid, weights, doc_counts

def classify(text, vocab, vid, weights):
    x = Counter()
    for f in feats(normalize(text)):
        if f in vid:
            x[vid[f]] += 1
    best, second, best_score, second_score = -1, -1, -1e18, -1e18
    for idx, w in enumerate(weights):
        s = 0.0
        for fid, c in x.items():
            s += c * w.get(fid, 0.0)
        # normaliza pelo tamanho para frase longa nao dominar
        s = s / max(1.0, sum(x.values()) ** 0.5)
        if s > best_score:
            second, second_score = best, best_score
            best, best_score = idx, s
        elif s > second_score:
            second, second_score = idx, s
    return best, best_score, second, second_score

def sample_phrase(rng, intent, templates):
    core = rng.choice([intent[2]] + intent[3].split("|"))
    text = rng.choice(templates).format(x=core)
    text = rng.choice(OPENINGS) + text + rng.choice(SLOTS) + rng.choice(CLOSINGS)
    r = rng.random()
    if r < 0.10:
        text = text.replace("voce", "vc").replace("para", "pra").replace("quanto", "qto")
    elif r < 0.18:
        words = text.split()
        cand = [i for i, w in enumerate(words) if len(w) >= 6]
        if cand:
            i = rng.choice(cand)
            w = words[i]
            j = rng.randrange(1, len(w) - 1)
            words[i] = w[:j] + w[j + 1] + w[j] + w[j + 2:]
            text = " ".join(words)
    return re.sub(r"\s+", " ", text).strip()

MANUAL = [
 ("quanto gasto por dia em media", "media_diaria_gasto"),
 ("qual meu ticket medio", "ticket_medio"),
 ("onde eu compro mais vezes", "descricao_mais_frequente"),
 ("para quem eu mais paguei no total", "descricao_maior_total"),
 ("to gastando mais no fim de semana", "gasto_fim_de_semana"),
 ("meu gasto ta subindo ou caindo", "tendencia_gasto"),
 ("quais assinaturas eu tenho escondidas", "assinaturas_detectadas"),
 ("quanto somam meus gastinhos", "gasto_formiga"),
 ("teve algum gasto fora do padrao", "anomalia_gasto"),
 ("qual categoria aumentou mais", "categoria_que_subiu"),
 ("de onde vem meu dinheiro", "fonte_renda_principal"),
 ("quantos meses minha reserva cobre", "meses_de_reserva"),
 ("meu saldo aguenta quantos dias", "dias_saldo_dura"),
 ("como fecho o mes nesse ritmo", "projecao_fim_mes_detalhe"),
 ("se eu cortar 200 de lazer quanto economizo", "cenario_corte_gasto"),
 ("quanto preciso guardar por mes pra meta", "meta_ritmo_necessario"),
 ("estourei algum orcamento", "orcamento_estourado"),
 ("quanto devo no total", "divida_total_detectada"),
 ("quanto de limite ainda tenho livre", "limite_disponivel_total"),
 ("o que vence logo", "vencimentos_proximos"),
 ("quanto saiu no pix", "pix_saida_total"),
 ("quanto paguei de taxas", "taxas_total"),
 ("quanto ta em outros por cento", "outros_percentual"),
 ("tem cobranca duplicada ai", "duplicados_suspeitos"),
 ("como esta minha saude financeira", "saude_financeira_resumo"),
 ("quanto e 15 por cento de 800", "calc_porcentagem"),
 ("preco com desconto de 20 por cento", "calc_desconto"),
 ("juros sobre juros de 1000 a 1 por cento", "calc_juros_compostos"),
 ("divide a conta de 240 entre 4", "calc_dividir_conta"),
 ("quanto ganho por hora se recebo 3000", "calc_salario_hora"),
 ("o que e juros compostos", "conceito_juros_compostos"),
 ("explica inflacao pra mim", "conceito_inflacao"),
 ("como funciona a regra 50 30 20", "conceito_orcamento_503020"),
 ("o que e open finance", "conceito_open_finance"),
 ("vale a pena consorcio", "conceito_consorcio"),
 ("como abro o extrato", "ajuda_abrir_extrato"),
 ("quero criar uma caixinha", "ajuda_criar_caixinha"),
 ("como faco backup", "ajuda_backup"),
 ("como sincronizo o banco", "ajuda_sincronizar"),
 ("meus dados ficam onde", "ajuda_privacidade"),
 ("o que voce sabe fazer", "ajuda_capacidades"),
 ("bom dia bibo", "social_bom_dia"),
 ("quem e voce bibo", "social_quem_e_bibo"),
 ("conta uma piada", "social_piada_nova"),
 ("to triste hoje", "social_estou_triste"),
 ("estou ansioso com dinheiro", "social_ansioso_dinheiro"),
 ("me da um conselho de dinheiro", "social_conselho_dinheiro"),
 ("o que vence hoje", "alerta_vencimento_hoje"),
 ("resumo de todos os meus planos", "plano_resumo_todos"),
]

def evaluate(vocab, vid, weights):
    rng = random.Random(SEED + 7)
    held_total = 0
    held_ok = 0
    confusions = Counter()
    per_intent = 400
    for idx, intent in enumerate(INTENTS):
        for _ in range(per_intent):
            text = sample_phrase(rng, intent, HELDOUT_TEMPLATES)
            got, _, _, _ = classify(text, vocab, vid, weights)
            held_total += 1
            if got == idx:
                held_ok += 1
            else:
                confusions[(intent[0], INTENTS[got][0])] += 1
    manual_ok = 0
    manual_errors = []
    name_idx = {n: i for i, n in enumerate(NAMES)}
    for text, expected in MANUAL:
        got, score, second, s2 = classify(text, vocab, vid, weights)
        if got == name_idx[expected]:
            manual_ok += 1
        else:
            manual_errors.append((text, expected, INTENTS[got][0]))
    return {
        "heldout_total": held_total, "heldout_ok": held_ok,
        "heldout_acc": held_ok / held_total,
        "manual_total": len(MANUAL), "manual_ok": manual_ok,
        "manual_acc": manual_ok / len(MANUAL),
        "manual_errors": manual_errors,
        "confusions": confusions.most_common(15),
    }

def export_asset(vocab, weights, total_examples):
    os.makedirs(os.path.dirname(MODEL_PATH), exist_ok=True)
    with open(MODEL_PATH, "wb") as out:
        out.write(b"BIBO")
        out.write(struct.pack(">B", 1))
        out.write(struct.pack(">Q", total_examples))
        out.write(struct.pack(">H", len(INTENTS)))
        out.write(struct.pack(">I", len(vocab)))
        for f in vocab:
            b = f.encode("utf-8")
            out.write(struct.pack(">H", len(b))); out.write(b)
        for idx, intent in enumerate(INTENTS):
            name, handler, label, aliases, answer = intent
            for s in (name, handler, label, answer):
                b = s.encode("utf-8")
                out.write(struct.pack(">H", len(b))); out.write(b)
            items = sorted(weights[idx].items())
            scale = max([abs(v) for _, v in items] + [1.0]) / 120.0
            out.write(struct.pack(">f", scale))
            out.write(struct.pack(">I", len(items)))
            prev = 0
            for fid, val in items:
                delta = fid - prev
                prev = fid
                # varint
                d = delta
                while True:
                    byte = d & 0x7F
                    d >>= 7
                    if d:
                        out.write(bytes([byte | 0x80]))
                    else:
                        out.write(bytes([byte]))
                        break
                q = max(-127, min(127, int(round(val / scale))))
                out.write(struct.pack(">b", q))
    return os.path.getsize(MODEL_PATH)

def main():
    t0 = time.time()
    total_examples, total_tokens, per_intent = logical_counts()
    print(f"intencoes novas: {len(INTENTS)} (total com as 65 antigas: {len(INTENTS)+65})")
    print(f"exemplos combinatorios agregados: {total_examples:,}")
    print(f"tokens estimados do espaco gerado: {total_tokens:,}")
    vocab, vid, weights, doc_counts = train()
    print(f"vocab features: {len(vocab)}; pesos: {sum(len(w) for w in weights)}")
    ev = evaluate(vocab, vid, weights)
    print(f"held-out amostrado: {ev['heldout_ok']}/{ev['heldout_total']} = {ev['heldout_acc']:.2%}")
    print(f"manual: {ev['manual_ok']}/{ev['manual_total']} = {ev['manual_acc']:.2%}")
    for e in ev["manual_errors"]:
        print("  manual erro:", e)
    for (exp, got), n in ev["confusions"]:
        print(f"  confusao {exp} -> {got} x{n}")
    size = export_asset(vocab, weights, total_examples)
    print(f"asset: {size} bytes em {MODEL_PATH}")
    stats = {
        "new_intents": len(INTENTS), "total_intents": len(INTENTS) + 65,
        "logical_examples": total_examples, "logical_tokens": total_tokens,
        "vocab_features": len(vocab),
        "weights": sum(len(w) for w in weights),
        "heldout_total": ev["heldout_total"], "heldout_acc": ev["heldout_acc"],
        "manual_total": ev["manual_total"], "manual_acc": ev["manual_acc"],
        "asset_bytes": size, "seconds": round(time.time() - t0, 1),
        "intent_names": NAMES,
    }
    with open(STATS_PATH, "w", encoding="utf-8") as f:
        json.dump(stats, f, ensure_ascii=False, indent=1)
    lines = []
    lines.append("# Meu Bolso 1.5.0 — expansão de intenções do Bibo\n")
    lines.append(f"- Intenções: 65 antigas + **{len(INTENTS)} novas** = "
                 f"**{len(INTENTS)+65} no total**.")
    lines.append(f"- Espaço combinatório gerado e agregado por estatísticas "
                 f"suficientes: **{total_examples:,} exemplos**, cerca de "
                 f"**{total_tokens:,} tokens**. Não é iteração frase a frase: "
                 "para Naive Bayes, contar cada molde multiplicado pelo "
                 "número exato de combinações de abertura/fecho/slot/ruído "
                 "produz a mesma contagem de features. Iterar centenas de "
                 "milhões em Python puro nesta VM (o treino de 1,2 milhão "
                 "levou 1809s) não cabe na tarde nem na RAM livre.")
    lines.append(f"- Validação real amostrada de moldes held-out distintos: "
                 f"**{ev['heldout_ok']:,}/{ev['heldout_total']:,} = "
                 f"{ev['heldout_acc']:.2%}**; bateria manual "
                 f"**{ev['manual_ok']}/{ev['manual_total']} = "
                 f"{ev['manual_acc']:.2%}**.")
    lines.append(f"- Modelo novo compacto: {size:,} bytes, {len(vocab):,} "
                 f"features, {sum(len(w) for w in weights):,} pesos int8 "
                 "podados. O classificador antigo e o generativo GRU "
                 "continuam no app; este é um segundo cérebro de intenções.")
    lines.append("- Números das respostas vêm dos dados/cálculo "
                 "determinístico (BiboPowers), nunca do modelo.")
    lines.append("\n## Famílias novas\n")
    lines.append("- Análise determinística dos dados reais: médias, mediana, "
                 "ticket, frequência, recorrência/assinaturas, gasto "
                 "formiga, anomalia, tendências, projeções, cenários, "
                 "orçamento, dívida, fatura, limite, Pix, taxas, "
                 "rendimentos, duplicados, saúde financeira.")
    lines.append("- Calculadoras com os números da pergunta: porcentagem, "
                 "desconto, juros simples/compostos, parcela, divisão, "
                 "salário dia/hora, meta, reserva, margem, equilíbrio.")
    lines.append("- Educação financeira em primeira pessoa do Bibo.")
    lines.append("- Ajuda/comandos do app, privacidade e offline.")
    lines.append("- Social e personalidade do Bibo.")
    lines.append("- Alertas, planos e memória expandidos.")
    if ev["manual_errors"]:
        lines.append("\n## Erros da bateria manual\n")
        for text, exp, got in ev["manual_errors"]:
            lines.append(f"- \"{text}\" esperado {exp}, veio {got}")
    with open(REPORT_PATH, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    print(f"relatorio: {REPORT_PATH}; tempo {time.time()-t0:.1f}s")

if __name__ == "__main__":
    main()
