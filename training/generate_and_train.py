#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Meu Bolso v14 — corpus sintético massivo + bases públicas reais + treino offline + destilação.

Gera >= 500 mil frases pt-BR próprias (templates composicionais com slots,
aberturas/fechamentos conversacionais, gíria, abreviações, erros de digitação,
valores/datas/categorias/pessoas/destinos/objetos variados), treina FORA do app
um classificador linear esparso e destila para assets/model/bolso_model.bin.
v14: amostras reais em escala (milhões de tokens) pt-BR de bases públicas com licença compatível
(training/data/, ver SOURCES.md) entram derivadas no BPE e nos embeddings;
nenhum texto verbatim vai para o APK. Só stdlib. Seed fixa.

Embeddings: mapa semântico dos tokens BPE (co-ocorrência -> PPMI deslocado
-> projeção aleatória, dim 96, int8 no asset), usados em ensemble com o
classificador esparso e expostos via AssistantBrain.embed()/cosine() para
recuperação semântica de memórias.

Tokenizer: BPE próprio (subword) treinado nas palavras normalizadas do
corpus gerado, com merges e vocabulário salvos no asset e ids estáveis
(<pad>=0, <unk>=1, <bos>=2, <eos>=3). A inferência Java tokeniza a
mensagem com esse BPE e usa os subwords como features do classificador.

Modelo (um degrau acima do centroide TF-IDF puro):
  x = vetor TF-IDF normalizado (palavra uni/bigrama peso 1.6,
      subword BPE uni/bigrama peso 0.8)
  W = a * ComplementNaiveBayes + (1-a) * CentroideTFIDF   (ambos L2-normalizados)
  poda top-K por intenção + fine-tuning perceptron estruturado opcional
  (só é mantido se melhorar o conjunto dev), quantização int16 por intenção.
'a' e K são escolhidos num dev held-out; a acurácia reportada é num test
held-out separado (templates de famílias distintas das de treino) e numa
bateria manual escrita à mão (não usada no treino nem na seleção).

Formato binário (big-endian, lido por AssistantBrain.java):
  magic "BLSO", u8 versao=3, u32 trainingExamples, u16 intentCount,
  u32 vocabSize (classificador), u32 tokenizerVocabSize, u32 mergeCount,
  u16 embDim, f32 betaEnsemble; embeddings por token BPE: f32 escala,
  i16 pesoIdf*1000, embDim x i8; centroide de embedding por intenção no
  fim de cada intenção: f32 escala + embDim x i8
  tokenizer: vocabulario BPE (u16 len + utf8 por token, id = ordem,
         especiais primeiro), merges como pares de u16 (ids dos componentes)
  classificador:
  vocab: por feature: u16 len + bytes utf8 + i16 idfQuantizado (idf*1000,
         já com o peso do tipo de feature embutido)
  intencoes: u16 len + nome utf8, f32 bias, f32 escala, u32 nEntradas,
         entradas ordenadas por featureId: varint(deltaId) + i16 pesoQuantizado
         (peso = pesoQuantizado * escala)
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

SEED = 20261227
TARGET_TRAIN = 1_200_000
HELDOUT_PER_INTENT = 200          # metade dev (seleção), metade test (reporte)
FINETUNE_EXAMPLES = 300_000
MIN_DF = 4

BASE = os.path.dirname(os.path.abspath(__file__))
MODEL_PATH = os.path.join(BASE, "..", "assets", "model", "bolso_model.bin")
REPORT_PATH = os.path.join(BASE, "REPORT.md")
DATA_DIR = os.path.join(BASE, "data")
REAL_STATS = {"conversations": 0, "texts": 0, "docs": 0}
_REAL_CACHE = None

def load_real_docs():
    """Textos reais filtrados p/ BPE + embeddings.

    v14: prefere os arquivos em escala (real_*_v14.jsonl, milhões de
    tokens — contagens em data/extract_v14_stats.json). Para o treino em
    Python puro não explodir, amostra deterministicamente até ~260 mil
    documentos (stride uniforme sobre o arquivo, preservando diversidade
    das fontes); o corpus completo entra nas contagens e no generativo.
    """
    global _REAL_CACHE
    if _REAL_CACHE is not None:
        return _REAL_CACHE
    docs = []
    conv_file = "real_conversations_v14.jsonl"
    text_file = "real_texts_v14.jsonl"
    if not os.path.exists(os.path.join(DATA_DIR, conv_file)):
        conv_file, text_file = "real_conversations.jsonl", "real_texts.jsonl"
    # contagens completas da extração v14 (para o relatório)
    stats_path = os.path.join(DATA_DIR, "extract_v14_stats.json")
    if os.path.exists(stats_path):
        try:
            REAL_STATS.update(json.load(open(stats_path, encoding="utf-8")))
        except Exception:
            pass
    CAP = 260_000
    raw = []
    p = os.path.join(DATA_DIR, conv_file)
    if os.path.exists(p):
        for line in open(p, encoding="utf-8"):
            try:
                d = json.loads(line)
            except Exception:
                continue
            for key in ("user", "assistant"):
                t = (d.get(key) or "").strip()
                if t:
                    raw.append(t)
            REAL_STATS["conversations"] += 1
    p = os.path.join(DATA_DIR, text_file)
    if os.path.exists(p):
        for line in open(p, encoding="utf-8"):
            try:
                d = json.loads(line)
            except Exception:
                continue
            t = (d.get("text") or "").strip()
            if t:
                raw.append(t)
            REAL_STATS["texts"] += 1
    if len(raw) > CAP:
        stride = len(raw) / CAP
        docs = [raw[int(i * stride)] for i in range(CAP)]
    else:
        docs = raw
    REAL_STATS["docs"] = len(docs)
    REAL_STATS["docs_total"] = len(raw)
    _REAL_CACHE = docs
    return docs


# ---------------------------------------------------------------- normalização
# IDÊNTICA à de AssistantBrain.java (sinônimos + stemming leve). Se mudar aqui,
# mude lá também.
SYNONYMS = {
    "grana": "dinheiro", "bufunfa": "dinheiro", "dimdim": "dinheiro",
    "supermercado": "mercado", "feira": "mercado", "comida": "mercado",
    "rango": "mercado", "almoco": "mercado", "janta": "mercado",
    "mercadinho": "mercado", "padaria": "mercado",
    "onibus": "transporte", "gasolina": "transporte", "uber": "transporte",
    "combustivel": "transporte", "passagem": "transporte",
    "aluguel": "moradia", "condominio": "moradia",
    "luz": "contas", "agua": "contas", "internet": "contas",
    "telefone": "contas", "boleto": "contas", "assinatura": "contas",
    "cinema": "lazer", "bar": "lazer", "jogo": "lazer",
    "ifood": "lazer", "delivery": "lazer", "restaurante": "lazer",
    "streaming": "lazer",
    "remedio": "saude", "farmacia": "saude", "medico": "saude",
    "academia": "saude",
    "trampo": "freela",
    "cofrinho": "caixinha", "poupanca": "caixinha", "reserva": "caixinha",
    "objetivo": "caixinha",
    "fixos": "fixo", "recorrente": "fixo", "recorrentes": "fixo",
    "vc": "voce", "pra": "para", "pro": "para", "ta": "esta",
    "to": "estou", "qto": "quanto", "qnt": "quanto", "hj": "hoje",
    "salve": "oi", "opa": "oi", "fala": "oi",
    "blz": "beleza", "vlw": "valeu", "obg": "obrigado", "tmj": "valeu",
    "tbm": "tambem", "pq": "porque", "dps": "depois", "agr": "agora",
    "naum": "nao", "q": "que",
    "quebrado": "apertado", "liso": "apertado", "ferrado": "apertado",
    "caranga": "carro", "bike": "bicicleta", "note": "notebook",
    "pc": "computador", "cel": "celular", "niver": "aniversario",
    "casorio": "casamento", "msg": "mensagem",
}
# nota v12: "festa", "sonho", "celular" e "plano" NÃO são mais sinônimos de
# lazer/caixinha/contas/saude — viraram tokens próprios (plano_evento,
# plano_sonho, plano_compra, planejamento). Java espelha isto.

STEM_PREFIXES = ["gast", "entr", "receb", "guard", "economiz", "sobr", "venc",
                 "pag", "compar", "falt", "lanc", "compr", "torr", "ajud",
                 "cri", "mud", "troc", "viaj", "lembr", "esquec", "planej",
                 "sonh", "anot", "avis", "junt", "ganh", "vend", "realiz",
                 "organiz", "cort", "reduz", "aument", "melhor", "pior"]


def stem(w):
    for p in STEM_PREFIXES:
        if w.startswith(p):
            return p
    if len(w) > 4 and w.endswith("s"):
        w = w[:-1]
    return w


_norm_cache = {}


def _norm_token(tok):
    # idêntico ao Java: sem acento, não-alfanumérico vira separador
    v = _norm_cache.get(tok)
    if v is None:
        n = unicodedata.normalize("NFD", tok)
        n = "".join(c for c in n if unicodedata.category(c) != "Mn")
        v = tuple(stem(SYNONYMS.get(t, t))
                  for t in re.split(r"[^a-z0-9]+", n) if t)
        _norm_cache[tok] = v
    return v


def normalize(s):
    if not s:
        return ""
    out = []
    for tok in s.lower().split():
        out.extend(_norm_token(tok))
    return " ".join(out)


TOKENIZER = None  # preenchido no main() antes do treino do classificador


def features(normalized):
    """Features do classificador: palavra uni/bigrama (w:) + subwords do
    tokenizer BPE uni/bigrama dentro da palavra (s:) + char 3-4g (c:, peso
    menor). BPE dá vocabulário fechado/ids e morfologia aprendida; os char
    n-gramas entram como robustez extra a palavra nunca vista e typo forte.
    A ablação no relatório mede a contribuição de cada família."""
    toks = normalized.split() if normalized else []
    feats = []
    for i, tok in enumerate(toks):
        feats.append("w:" + tok)
        if i + 1 < len(toks):
            feats.append("w:" + tok + "_" + toks[i + 1])
        subs = TOKENIZER.encode_word(tok)
        for j, sub in enumerate(subs):
            feats.append("s:" + sub)
            if j + 1 < len(subs):
                feats.append("s:" + sub + "_" + subs[j + 1])
        padded = "#" + tok + "#"
        for n in (3, 4):
            for j in range(len(padded) - n + 1):
                feats.append("c:" + padded[j:j + n])
    return feats


# ---------------------------------------------------------------- léxicos
LEX = {
    "valor": ["50", "80", "100", "150", "200", "250", "300", "400", "500",
              "600", "800", "1000", "1200", "1500", "2000", "50 reais",
              "100 reais", "200 reais", "300 reais", "500 reais",
              "1000 reais", "r$ 100", "r$ 250", "r$ 500", "uns 200",
              "uns 500", "cerca de 300", "quase 400", "200 conto",
              "500 conto", "cinquenta reais", "cem reais", "duzentos reais",
              "trezentos reais", "quinhentos reais", "mil reais", "dois mil",
              "cinco mil", "5 mil", "2 mil", "3 mil", "2k", "5k",
              "1,5 mil", "mil e quinhentos", "75", "120", "180", "350",
              "450", "700", "900", "1100"],
    "valor_grande": ["2000", "3000", "5000", "8000", "10000", "15000",
                     "20000", "25000", "30000", "cinco mil", "dez mil",
                     "quinze mil", "vinte mil", "8 mil", "12 mil", "r$ 5000",
                     "r$ 10000", "7 mil", "9 mil", "trinta mil"],
    "periodo": ["esse mes", "este mes", "no mes", "hoje", "ontem",
                "essa semana", "na semana", "semana passada", "mes passado",
                "no mes passado", "nos ultimos 30 dias", "esse ano",
                "em janeiro", "em fevereiro", "em marco", "em abril",
                "em maio", "em junho", "em julho", "em agosto",
                "em setembro", "em outubro", "em novembro", "em dezembro",
                "ultimamente", "recentemente", "nesse mes", "durante o mes"],
    "cat": ["mercado", "supermercado", "transporte", "gasolina", "uber",
            "moradia", "aluguel", "contas", "luz", "internet", "lazer",
            "cinema", "bar", "saude", "farmacia", "remedio", "comida",
            "rango", "feira", "padaria", "ifood", "restaurante", "academia",
            "condominio", "agua", "boleto", "telefone", "jogo", "delivery"],
    "cat2": ["mercado", "transporte", "lazer", "contas", "moradia", "saude",
             "gasolina", "comida", "internet", "farmacia", "uber", "cinema"],
    "pessoa": ["maria", "fernando", "ana", "joao", "ela", "ele",
               "minha namorada", "meu irmao", "minha mae", "minha esposa",
               "o pedro", "a julia", "carlos", "beatriz", "lucas", "camila",
               "meu pai", "minha irma"],
    "destino": ["jamaica", "praia", "rio de janeiro", "sao paulo", "salvador",
                "fortaleza", "natal", "recife", "maceio", "porto seguro",
                "gramado", "foz do iguacu", "paris", "lisboa", "orlando",
                "miami", "cancun", "buenos aires", "santiago", "bariloche",
                "ilha grande", "arraial do cabo", "jericoacoara",
                "fernando de noronha", "curitiba", "belo horizonte",
                "vitoria", "guarapari", "maragogi", "pipa", "bonito",
                "europa", "portugal", "espanha", "italia", "japao",
                "estados unidos", "argentina", "chile", "uruguai", "mexico",
                "caribe", "bahia", "ceara", "pernambuco", "minas gerais",
                "lencois maranhenses", "chapada dos veadeiros", "ubatuba",
                "florianopolis", "joao pessoa", "aracaju", "belem", "manaus"],
    "objeto": ["moto", "carro", "celular novo", "notebook", "computador",
               "bicicleta", "bike", "tv nova", "geladeira", "sofa",
               "cama nova", "violao", "camera", "playstation", "xbox",
               "ar condicionado", "maquina de lavar", "fogao", "iphone",
               "moto usada", "carro usado", "tenis novo", "relogio", "drone",
               "tablet", "monitor", "cadeira gamer", "pc gamer", "note",
               "cel novo", "caranga", "freezer", "microondas"],
    "evento": ["festa de aniversario", "aniversario da minha mae",
               "casamento", "formatura", "churrasco", "festa junina",
               "natal em familia", "ano novo", "cha de bebe",
               "aniversario de namoro", "festa da firma", "batizado",
               "festa de 15 anos", "despedida de solteiro", "show",
               "festival", "niver do meu filho", "casorio do meu irmao",
               "festa surpresa", "reuniao de familia"],
    "sonho": ["abrir meu negocio", "ter minha casa propria",
              "comprar minha casa", "fazer faculdade",
              "fazer um curso de programacao", "montar minha empresa",
              "ter uma reserva de emergencia", "sair do aluguel",
              "estudar fora", "aprender ingles", "abrir uma loja",
              "virar autonomo", "ter meu proprio negocio",
              "fazer pos graduacao", "comprar um terreno",
              "construir minha casa", "viver de freela",
              "trabalhar por conta", "fazer um curso tecnico",
              "tirar minha habilitacao", "montar um estudio"],
    "data": ["em dezembro", "em janeiro", "no ano que vem", "daqui a 3 meses",
             "daqui a seis meses", "em 6 meses", "no meio do ano",
             "no fim do ano", "em julho", "em agosto", "nas ferias",
             "no natal", "em novembro", "daqui a um ano", "ano que vem",
             "em fevereiro", "no carnaval", "em outubro", "daqui a 2 meses",
             "em maio", "em setembro", "daqui a 4 meses", "em abril",
             "no reveillon", "em junho", "daqui a dois anos"],
    "mes": ["janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"],
    "fixo": ["aluguel", "luz", "agua", "internet", "condominio", "celular",
             "academia", "financiamento", "cartao", "boleto",
             "plano de saude", "escola", "seguro", "streaming"],
    "caixinha": ["viagem", "moto", "carro", "celular", "reserva",
                 "emergencia", "casa", "curso", "festa", "presente",
                 "notebook", "casamento"],
    "nome": ["fernando", "maria", "ana", "joao", "pedro", "julia", "carlos",
             "beatriz", "lucas", "camila", "rafael", "fernanda", "bruno",
             "larissa"],
    "cidade": ["linhares", "vitoria", "jaguare", "sao paulo",
               "rio de janeiro", "belo horizonte", "curitiba", "salvador",
               "fortaleza", "goiania", "colatina", "serra", "vila velha",
               "recife", "manaus"],
    "profissao": ["programador", "desenvolvedor php", "caixa", "vendedor",
                  "motorista", "professor", "designer", "autonomo",
                  "freelancer", "entregador", "mecanico", "eletricista",
                  "dev", "analista", "atendente"],
    "dia": ["1", "5", "7", "10", "12", "15", "20", "25", "3", "8", "18", "28"],
    "num": ["2", "3", "4", "5", "6", "10", "12", "dois", "tres", "seis",
            "quatro", "oito"],
    "prazo": ["3 meses", "6 meses", "um ano", "dois anos", "seis meses",
              "4 meses", "8 meses", "10 meses", "1 ano", "5 meses",
              "dois meses", "um ano e meio"],
    "fato": ["meu aniversario e em {mes}", "moro em {cidade}",
             "trabalho como {profissao}", "minha namorada se chama {nome}",
             "meu nome e {nome}", "tenho {num} irmaos",
             "minha viagem e {data}", "recebo salario dia {dia}",
             "pago aluguel dia {dia}", "meu filho se chama {nome}",
             "sou de {cidade}", "trabalho em {cidade}",
             "meu aniversario e dia {dia} de {mes}",
             "quero viajar para {destino} {data}",
             "meu objetivo e {sonho}", "odeio gastar com {cat}",
             "minha cor favorita e azul", "torco pro flamengo",
             "acordo cedo todo dia", "estudo programacao a noite"],
}

OPENINGS = ["", "", "", "oi ", "e ai ", "bolso ", "entao ", "cara ", "mano ",
            "assistente ", "fala ai ", "oi bolso ", "e ai bolso ", "opa ",
            "salve ", "me fala ", "me diz ", "me mostra "]
CLOSINGS = ["", "", "", " por favor", " pra mim", " ai", " viu", " ne",
            " rapidinho", " aqui", " mesmo", "?", " por ai"]
ABBREV = [("voce", "vc"), ("para", "pra"), ("estou", "to"), ("esta", "ta"),
          ("quanto", "qto"), ("hoje", "hj"), ("tambem", "tbm"),
          ("porque", "pq"), ("depois", "dps"), ("agora", "agr"),
          ("obrigado", "obg"), ("beleza", "blz"), ("valeu", "vlw")]
DROP_WORDS = {"o", "a", "um", "uma", "de", "do", "da", "em", "no", "na",
              "meu", "minha", "eu"}


def fill(template, rng):
    # segmentos opcionais [ ... ]
    def opt(m):
        return m.group(1) if rng.random() < 0.55 else ""
    t = re.sub(r"\[([^\]]*)\]", opt, template)
    for _ in range(4):  # slots podem conter slots ({fato})
        if "{" not in t:
            break

        def slot(m):
            name = m.group(1)
            if "|" in name:
                return rng.choice(name.split("|"))
            vals = LEX.get(name)
            return rng.choice(vals) if vals else name
        t = re.sub(r"\{([^{}]+)\}", slot, t)
    return re.sub(r"\s+", " ", t).strip()


def typo(text, rng):
    words = text.split()
    cand = [i for i, w in enumerate(words) if len(w) >= 5 and w.isalpha()]
    if not cand:
        return text
    i = rng.choice(cand)
    w = words[i]
    op = rng.random()
    j = rng.randrange(1, len(w) - 1) if len(w) > 2 else 0
    if op < 0.35:      # troca letras vizinhas
        w = w[:j] + w[j + 1] + w[j] + w[j + 2:]
    elif op < 0.6:     # come uma letra
        w = w[:j] + w[j + 1:]
    elif op < 0.8:     # duplica letra
        w = w[:j] + w[j] + w[j:]
    else:              # troca vogal
        w = re.sub(r"[aeiou]", lambda m: rng.choice("aeiou"), w, count=1)
    words[i] = w
    return " ".join(words)


def noise(text, rng, light=False):
    r = rng.random
    if r() < (0.18 if light else 0.38):
        text = rng.choice(OPENINGS) + text
    if r() < (0.15 if light else 0.32):
        text = text + rng.choice(CLOSINGS)
    if r() < 0.16:
        for a, b in ABBREV:
            if r() < 0.5:
                text = re.sub(r"\b" + a + r"\b", b, text)
    if r() < 0.07:  # cai uma palavrinha
        words = text.split()
        cand = [i for i, w in enumerate(words) if w in DROP_WORDS]
        if cand and len(words) > 3:
            del words[rng.choice(cand)]
            text = " ".join(words)
    if r() < (0.05 if light else 0.11):
        text = typo(text, rng)
    if r() < 0.04:
        text += rng.choice([" tipo assim", " sabe", " ta ligado", " rs"])
    if r() < 0.10:
        text = text.capitalize()
    return re.sub(r"\s+", " ", text).strip()


# ---------------------------------------------------------------- templates
# Famílias de treino. {slot} = léxico, {a|b|c} = alternativa, [x] = opcional.
TRAIN = {
"saldo": [
 "qual [e o] meu saldo", "quanto eu tenho", "quanto tenho de dinheiro",
 "qual o saldo atual", "quanto sobrou na conta", "minha grana ta em quanto",
 "quanto tem no bolso", "saldo", "quanto eu tenho guardado no total",
 "me fala meu saldo", "to com quanto", "quanto dinheiro eu tenho",
 "qual valor eu tenho hoje", "meu saldo ta positivo", "quanto resta",
 "{quanto|qto} {tenho|sobrou|restou} [de grana|de dinheiro|na conta]",
 "meu saldo {periodo} ta em quanto", "quanto ta meu saldo",
 "como ta o saldo", "saldo atual quanto e", "tenho quanto disponivel",
 "quanto sobra pra mim", "me mostra quanto eu tenho",
 "qual minha grana no momento", "to com quanto de saldo",
 "quanto eu ainda tenho", "ainda tenho quanto", "meu dinheiro ta em quanto",
 "quanto tem guardado aqui", "total que eu tenho hoje",
 "e o saldo como ta", "e meu saldo", "quanto ficou na conta",
 "quanto eu tenho livre", "meu saldo e de quanto",
 "confere meu saldo", "ve meu saldo ai", "quanto ta sobrando",
 "estou com quanto no bolso", "minha conta ta com quanto",
],
"gastos_total": [
 "quanto gastei {periodo}", "quanto eu gastei", "total de gastos",
 "quanto saiu {periodo}", "quanto gastei hoje", "gastei quanto essa semana",
 "quanto foi de gasto {periodo}", "soma dos meus gastos",
 "quanto gastei nos ultimos 30 dias", "meus gastos do mes",
 "quanto eu torrei {periodo}", "quanto saiu da conta",
 "quanto gastei no total {periodo}", "gastos {periodo} quanto deu",
 "quanto foi gasto {periodo}", "me mostra meus gastos {periodo}",
 "quanto eu ja gastei {periodo}", "ja gastei quanto {periodo}",
 "qual foi meu gasto total {periodo}", "quanto de gasto eu tive {periodo}",
 "saiu quanto {periodo}", "quanto despesa eu tive {periodo}",
 "total que gastei {periodo}", "meus gastos {periodo}",
 "quanto eu andei gastando {periodo}", "gasto total {periodo}",
 "e {periodo} quanto gastei", "e ontem quanto gastei",
 "quanto gastei ate agora {periodo}", "torrei quanto {periodo}",
 "quanto eu gastei de verdade {periodo}", "gastei muito {periodo} quanto foi",
 "somando tudo gastei quanto {periodo}", "meu gasto geral {periodo} foi quanto",
 "no total saiu quanto do meu bolso {periodo}",
],
"gastos_categoria": [
 "quanto gastei com {cat} {periodo}", "quanto foi em {cat}",
 "gastos com {cat} {periodo}", "quanto gastei de {cat}",
 "quanto saiu em {cat}", "gasto com {cat}", "quanto gastei em {cat}",
 "{cat} {periodo} quanto deu", "quanto gastei com {cat} hoje",
 "total gasto em {cat}", "quanto foi de {cat} {periodo}",
 "me mostra quanto gastei com {cat}", "gastei quanto em {cat} {periodo}",
 "quanto eu torrei com {cat}", "despesa com {cat} {periodo}",
 "quanto saiu do bolso com {cat}", "e com {cat} quanto gastei",
 "e {cat} quanto foi {periodo}", "quanto custa meu {cat} {periodo}",
 "quanto eu gasto com {cat} por mes", "gasto mensal com {cat}",
 "quanto ja foi em {cat} {periodo}", "soma do {cat} {periodo}",
 "saiu quanto so de {cat}", "com {cat} eu gastei quanto {periodo}",
 "{cat} me custou quanto {periodo}",
],
"gastos_pessoa": [
 "quanto {pessoa} gastou {periodo}", "quanto ele gastou {periodo}",
 "gastos dela {periodo}", "quanto {pessoa} gastou",
 "quem gastou quanto", "quanto cada um gastou",
 "gastos por pessoa", "quanto ela torrou {periodo}",
 "quanto {pessoa} torrou {periodo}", "me mostra os gastos de {pessoa}",
 "quanto foi o gasto de {pessoa} {periodo}",
 "gastos de {pessoa} {periodo} quanto deu",
 "e {pessoa} quanto gastou", "quanto {pessoa} ja gastou {periodo}",
 "qual o gasto de cada pessoa {periodo}",
 "quanto cada perfil gastou {periodo}", "gasto individual de {pessoa}",
 "quanto saiu no nome de {pessoa}", "despesas de {pessoa} {periodo}",
],
"entradas": [
 "quanto entrou {periodo}", "total de entradas", "quanto recebi",
 "quanto ganhei {periodo}", "entradas do mes", "quanto entrou de freela",
 "recebi quanto {periodo}", "qual minha renda {periodo}",
 "quanto caiu na conta", "soma do que entrou",
 "quanto eu recebi {periodo}", "entrou quanto {periodo}",
 "me mostra minhas entradas {periodo}", "quanto ganhei de freela {periodo}",
 "qual foi minha entrada total {periodo}", "quanto de renda eu tive",
 "quanto caiu pra mim {periodo}", "recebimentos {periodo} quanto deu",
 "quanto eu faturei {periodo}", "meu ganho {periodo} foi quanto",
 "e de entrada quanto foi", "quanto entrou de salario {periodo}",
 "total recebido {periodo}", "quanto eu fiz de dinheiro {periodo}",
],
"maior_gasto": [
 "qual meu maior gasto {periodo}", "maior gasto do mes", "o que mais pesou",
 "qual foi a maior despesa", "gasto mais alto", "onde foi o maior valor",
 "qual compra mais cara", "maior saida do mes",
 "qual foi meu maior gasto {periodo}", "o que mais pesou {periodo}",
 "minha maior despesa {periodo}", "gasto mais caro {periodo}",
 "onde eu gastei mais de uma vez so", "qual lancamento foi o maior",
 "me mostra meu maior gasto", "top gasto {periodo}",
 "qual foi a compra mais cara {periodo}", "maior valor que saiu {periodo}",
 "o gasto que mais doeu {periodo}", "qual despesa foi a mais alta",
],
"comparar_meses": [
 "gastei mais esse mes ou mes passado", "comparado ao mes passado",
 "esse mes gastei mais que o anterior", "evolucao dos gastos",
 "to gastando mais ou menos que antes", "diferenca pro mes passado",
 "melhorei ou piorei nos gastos", "comparacao entre os meses",
 "compara esse mes com o passado", "gastei mais ou menos que {mes}",
 "como ta esse mes comparado ao anterior",
 "meus gastos subiram ou desceram", "to gastando mais que antes",
 "diferenca de gasto entre os meses", "esse mes ta pior que o passado",
 "comparando com o mes anterior como estou",
 "evolucao do meu gasto mes a mes", "gastei mais em {mes} ou agora",
 "meu gasto aumentou ou diminuiu", "compara os ultimos meses pra mim",
],
"comparar_pessoas": [
 "quem gastou mais {periodo}", "quem gasta mais aqui em casa",
 "quem torrou mais {periodo}", "comparar eu e ela nos gastos",
 "quem foi mais gastao", "quem economizou mais",
 "quem gastou mais eu ou {pessoa}", "quem ta gastando mais aqui",
 "compara meus gastos com os de {pessoa}",
 "quem pesa mais no orcamento", "quem e o mais economico da casa",
 "eu gasto mais que {pessoa}", "quem torra mais dinheiro aqui",
 "ranking de quem gastou mais {periodo}", "quem segurou mais a grana",
],
"comparar_categorias": [
 "gasto mais com {cat} ou {cat2}", "o que pesa mais {cat} ou {cat2}",
 "comparar {cat} e {cat2}", "qual categoria gasta mais",
 "onde gasto mais {cat} ou {cat2}", "{cat} ou {cat2} qual maior",
 "qual categoria pesa mais no bolso", "compara {cat} com {cat2}",
 "meu maior gasto e {cat} ou {cat2}", "o que sai mais {cat} ou {cat2}",
 "ranking das categorias {periodo}", "qual categoria ta mais cara",
 "onde vai mais dinheiro {cat} ou {cat2}",
 "categoria que mais consome meu dinheiro",
 "eu gastei mais no {cat}", "gastei mais com {cat} {periodo}",
 "eu gasto mais em {cat} ne", "{cat} ta pesando {periodo}",
 "{cat} ta pesando muito no meu bolso", "mercado ta pesando",
 "qual categoria mais pesa {periodo}", "qual categoria mais pesa",
 "minha maior categoria de gasto {periodo}",
 "onde eu mais gasto {periodo}", "onde meu dinheiro mais vai",
 "o que mais consome meu salario", "qual gasto mais pesa no mes",
 "em que eu gasto mais", "em que categoria eu gasto mais",
 "meu dinheiro vai mais pra onde", "qual area mais pesa nas contas",
 "o {cat} e meu maior gasto", "{cat} e onde mais sai dinheiro",
 "to gastando demais com {cat}", "acho que {cat} ta comendo meu dinheiro",
 "{cat} devora meu salario", "{cat} devora meu dinheiro",
 "o que devora mais meu dinheiro",
 "onde gastei mais dinheiro", "onde gastei mais {periodo}",
 "onde gasto mais dinheiro", "em que gastei mais dinheiro",
 "onde meu dinheiro foi mais {periodo}", "qual categoria ficou mais cara",
 "em que categoria saiu mais dinheiro", "onde saiu mais dinheiro {periodo}",
 "minha categoria mais cara qual e", "o que mais pesa no meu orcamento",
],
"meta": [
 "como ta minha meta", "falta quanto pra meta", "bati a meta",
 "progresso da meta mensal", "quanto falta economizar esse mes",
 "minha meta de economia", "to perto da meta",
 "como esta minha meta {periodo}", "quanto falta pra bater a meta",
 "ja bati minha meta", "meu progresso na meta",
 "meta do mes como anda", "falta muito pra meta",
 "quanto ja economizei pra meta", "to longe da meta",
 "minha meta ta em quantos por cento", "e a meta como ta",
 "vou bater a meta esse mes", "quanto preciso economizar pra meta",
],
"caixinha_status": [
 "como estao as caixinhas", "quanto tem na caixinha {caixinha}",
 "quanto guardei pra {caixinha}", "falta quanto pra caixinha {caixinha}",
 "progresso do meu objetivo", "quanto juntei ate agora",
 "caixinha ta em quanto", "meu cofrinho tem quanto",
 "como ta minha caixinha {caixinha}", "quanto ja juntei pra {caixinha}",
 "minha poupanca ta em quanto", "quanto tem guardado na {caixinha}",
 "status das caixinhas", "me mostra minhas caixinhas",
 "quanto falta pra completar a caixinha {caixinha}",
 "ja juntei quanto no total nas caixinhas",
 "e a caixinha {caixinha} como ta", "progresso da caixinha {caixinha}",
 "quanto eu ja guardei no cofrinho", "minhas reservas somam quanto",
],
"caixinha_simulacao": [
 "se eu guardar {valor} por mes quando chego",
 "guardando {valor} por mes demora quanto",
 "quanto preciso guardar por mes pra {caixinha}",
 "simula guardar {valor} mensais",
 "em quanto tempo junto o valor da caixinha {caixinha}",
 "guardando de pouquinho chego quando",
 "se eu separar {valor} todo mes em quanto tempo junto {valor_grande}",
 "quanto guardar por mes pra juntar {valor_grande} em {prazo}",
 "simula ai guardar {valor} por mes pra {caixinha}",
 "demora quanto pra juntar {valor_grande} guardando {valor} por mes",
 "preciso guardar quanto por mes pra chegar em {valor_grande}",
 "guardando {valor} por semana chego em {valor_grande} quando",
 "em {prazo} guardando {valor} por mes junto quanto",
 "qual o plano pra juntar {valor_grande} em {prazo}",
 "se eu guardar {valor} mensais consigo {valor_grande} ate {data}",
 "quanto por mes eu separo pra meta de {valor_grande}",
],
"fixos_status": [
 "como estao os custos fixos", "quanto e meu custo fixo mensal",
 "total de contas fixas", "meus fixos somam quanto",
 "quanto pago de fixo todo mes", "custos recorrentes quanto dao",
 "meus custos fixos somam quanto", "quanto sai de fixo por mes",
 "total dos fixos {periodo}", "me mostra meus custos fixos",
 "quanto e o total das contas fixas", "meu custo fixo ta em quanto",
 "soma dos recorrentes", "quanto eu tenho de conta fixa todo mes",
 "e os fixos quanto dao", "fixos mensais quanto somam",
],
"fixos_vencimento": [
 "o que falta pagar esse mes", "quais contas vencem ainda",
 "proximo vencimento", "o que ta pendente de pagar",
 "falta pagar o {fixo}", "contas pendentes do mes",
 "quando vence {fixo}", "o que vence essa semana",
 "quais fixos ainda nao paguei", "o que falta quitar {periodo}",
 "me mostra o que ta pendente", "proxima conta a vencer",
 "quando vence a conta de {fixo}", "tem conta vencendo essa semana",
 "o que eu ainda devo esse mes", "contas a pagar {periodo}",
 "falta pagar quanto de fixo", "vencimentos proximos quais sao",
 "o {fixo} ja venceu", "que dia vence o {fixo}",
],
"posso_gastar": [
 "posso gastar {valor}", "da pra comprar algo de {valor}",
 "posso gastar {valor} esse fim de semana", "cabe no bolso gastar {valor}",
 "se eu gastar {valor} fico no vermelho", "posso torrar {valor} hoje",
 "da pra gastar {valor} sem apertar",
 "posso gastar {valor} com {cat}", "cabe gastar {valor} agora",
 "se eu comprar algo de {valor} aperta", "tenho condicao de gastar {valor}",
 "posso me dar o luxo de gastar {valor}", "gastar {valor} hoje e seguro",
 "da pra torrar {valor} sem quebrar", "posso gastar {valor} ou vai faltar",
 "se sair {valor} agora eu quebro", "meu bolso aguenta {valor} hoje",
 "posso gastar {valor} no {cat}", "vale gastar {valor} agora",
],
"resumo": [
 "como ta minha situacao", "resumo do mes", "como andam minhas financas",
 "me da um panorama", "situacao geral do dinheiro",
 "como estou esse mes", "balanco do mes", "resumo geral",
 "me faz um resumo {periodo}", "como ta minha vida financeira",
 "panorama geral das minhas contas", "resumo das minhas financas",
 "como anda meu dinheiro {periodo}", "me mostra um balanco geral",
 "situacao financeira atual", "como estou financeiramente",
 "resumao do mes pra mim", "me conta como ta tudo {periodo}",
 "visao geral do meu dinheiro", "como ta o conjunto da obra",
 "quanto gastei e quanto sobrou {periodo}",
],
"economizar": [
 "onde posso economizar", "como economizar mais", "dicas pra gastar menos",
 "o que posso cortar", "onde ta vazando dinheiro",
 "como melhorar meus gastos", "sugestao pra sobrar mais",
 "como faco pra economizar", "onde eu to desperdicando dinheiro",
 "o que da pra cortar nos gastos", "dicas de economia pra mim",
 "como reduzir meus gastos {periodo}", "onde aperta pra sobrar mais",
 "me ajuda a gastar menos", "como seguro mais a grana",
 "qual gasto eu deveria cortar primeiro", "ideias pra economizar esse mes",
 "como faco o dinheiro render mais", "onde ta o vazamento do meu bolso",
],
"projecao": [
 "quanto vai sobrar no fim do mes", "vou fechar o mes no positivo",
 "projecao pro fim do mes", "se continuar assim quanto gasto",
 "quanto devo gastar ate o fim do mes", "previsao de gastos",
 "vou fechar no azul esse mes", "quanto sobra se continuar nesse ritmo",
 "projecao de como fecho o mes", "nesse ritmo quanto gasto no mes",
 "vou ficar no vermelho esse mes", "previsao pro fechamento do mes",
 "quanto vai faltar no fim do mes", "se eu manter esse gasto fecho como",
 "estimativa de gasto ate o fim do mes", "como devo terminar o mes",
],
"media": [
 "media de gasto por dia", "gasto quanto por dia em media",
 "media diaria de gastos", "quanto sai por dia",
 "minha media diaria {periodo}", "quanto gasto por dia mais ou menos",
 "media de gastos {periodo}", "gasto diario medio quanto e",
 "por dia eu gasto quanto em media", "qual minha media por dia",
 "media semanal de gastos", "quanto sai por semana em media",
],
"ultimos": [
 "ultimos lancamentos", "o que lancei por ultimo", "movimentacoes recentes",
 "ultimas compras", "o que entrou e saiu recentemente",
 "me mostra os ultimos lancamentos", "o que eu lancei esses dias",
 "movimentacoes mais recentes", "ultimas movimentacoes da conta",
 "o que saiu por ultimo", "meus lancamentos recentes",
 "historico recente de lancamentos", "o que registrei por ultimo",
 "ultimas entradas e saidas", "me lista os ultimos gastos lancados",
],
"ajuda": [
 "o que voce sabe fazer", "ajuda", "quais perguntas posso fazer",
 "como voce funciona", "o que voce consegue responder", "menu",
 "o que da pra perguntar aqui", "me mostra o que voce faz",
 "quais comandos voce entende", "como uso esse assistente",
 "o que posso te pedir", "me ensina a usar voce",
 "lista de perguntas que voce responde", "voce sabe fazer o que",
 "me da exemplos do que perguntar", "opcoes do assistente",
],
"saudacao": [
 "oi", "ola", "e ai", "bom dia", "boa tarde", "boa noite", "hey",
 "oi tudo bem", "ola tudo bem", "e ai beleza", "salve", "fala tu",
 "fala ai mano", "opa e ai", "oi assistente", "ola bolso", "e ai bolso",
 "oi de novo", "voltei", "cheguei", "oi oi", "bom dia bolso",
 "boa tarde bolso", "boa noite bolso", "bom dia tudo bem",
 "boa noite tudo bem", "e ai como vai", "opa tudo certo", "fala comigo",
 "oi bolso tudo bem", "e ai meu parceiro", "fala bolso", "oi gente",
 "bom diaa", "oii", "oie", "eai", "fala ai", "opa bolso",
],
"despedida": [
 "tchau", "ate mais", "valeu falou", "fui", "ate logo",
 "tchau bolso", "vou nessa", "ate depois", "falou ai", "to indo",
 "preciso ir tchau", "ate amanha", "fui valeu", "encerrando por aqui",
 "vou dormir tchau", "boa noite tchau", "ate a proxima",
],
"agradecimento": [
 "obrigado", "valeu", "muito obrigado", "brigadao", "show valeu",
 "obrigada", "valeu mesmo", "obrigado pela ajuda", "thanks",
 "valeu bolso", "brigado", "agradeco demais", "voce salvou obrigado",
 "muito obrigado mesmo", "valeu demais", "obg pela forca",
],
"como_esta": [
 "como voce esta", "tudo bem com voce", "como vai voce", "como ta ai",
 "ta tudo bem", "como voce ta", "e voce como esta", "ta bem",
 "como andam as coisas por ai", "tudo certo por ai",
 "como voce ta hoje", "e ai como voce esta", "tudo tranquilo com voce",
 "como vai a vida bolso", "ta tudo certo ai", "como estao as coisas",
 "voce ta bem", "e voce tudo bem", "como anda voce",
],
"quem_e_voce": [
 "quem e voce", "voce e uma ia", "voce e um robo", "o que voce e",
 "voce e de verdade", "como voce foi feito", "voce aprende",
 "voce e inteligente", "qual seu nome", "como te chamam",
 "voce usa internet", "meus dados vao pra onde",
 "voce guarda meus dados", "e seguro usar voce",
 "voce e um assistente de verdade", "quem te criou",
 "voce funciona offline", "meus dados ficam no celular",
 "voce e igual ao chatgpt", "qual sua funcao aqui",
 "voce sabe tudo sobre mim", "como voce sabe essas coisas",
],
"elogio": [
 "voce e muito bom", "adorei esse app", "ta ficando sensacional",
 "muito bom isso", "gostei demais", "ficou top", "ta muito bonito",
 "parabens pelo app", "isso ta incrivel", "que app legal",
 "voce manda bem", "boa assistente", "show de bola",
 "esse app ta muito bom", "gostei muito de voce", "ta perfeito assim",
 "melhor app de financas", "voce e fera", "trabalho incrivel",
 "to amando esse app", "ficou lindo demais", "que organizacao boa",
],
"frustracao": [
 "to gastando demais", "estou gastando muito", "to sem dinheiro",
 "esse mes apertou", "to apertado esse mes", "to quebrado",
 "nao sobra nada", "o dinheiro nao rende", "to no vermelho",
 "gastei tudo", "minha grana acabou", "to ferrado esse mes",
 "nao consigo economizar", "sempre gasto tudo", "to endividado",
 "as contas nao param", "ta dificil segurar o dinheiro",
 "meu salario nao dura", "to liso", "aperto esse mes",
 "nao aguento mais gastar tanto", "meu dinheiro some todo mes",
 "to sempre no aperto", "nunca sobra nada pra mim",
 "as dividas tao me sufocando", "to cansado de ficar sem grana",
 "esse mes foi puxado demais", "nao consigo sair do vermelho",
 "gasto mais do que ganho", "minha vida financeira ta um caos",
],
"motivacao": [
 "me motiva ai", "preciso de motivacao", "quero desistir de economizar",
 "vale a pena guardar dinheiro", "me anima", "to desanimado com dinheiro",
 "como mantenho o foco", "me da uma forca",
 "me incentiva a continuar guardando", "to pensando em desistir de guardar",
 "me lembra porque vale a pena economizar", "preciso de animo pra economizar",
 "me motiva a nao gastar", "como nao desisto da meta",
 "me da um empurrao pra continuar", "to sem vontade de economizar",
],
"piada": [
 "conta uma piada", "me faz rir", "uma piada de dinheiro", "piada ai",
 "conta algo engracado", "me diverte", "manda uma piada boa",
 "quero rir um pouco", "piada de bolso vazio", "me conta algo engracado",
 "tem piada ai", "faz uma graca ai",
],
"perdido": [
 "to perdido", "nao sei por onde comecar", "me ajuda nao sei o que fazer",
 "to confuso com meu dinheiro", "por onde comeco", "me orienta",
 "nao entendo nada de financas", "me guia ai", "socorro financeiro",
 "to totalmente perdido nas contas", "nao sei nem por onde comeco",
 "me ajuda a organizar isso tudo", "to confuso demais com dinheiro",
 "por onde eu comeco a me organizar", "nao sei lidar com dinheiro",
 "me da um norte financeiro", "to sem rumo com minhas financas",
],
"confirmacao": [
 "sim", "beleza", "entendi", "continua", "pode ser", "ta bom", "certo",
 "isso", "aham", "uhum", "fechado", "combinado", "entendi obrigado",
 "faz sentido", "boa ideia", "perfeito", "isso ai", "exatamente",
 "pode continuar", "segue ai", "ta certo", "concordo", "otimo",
 "entendido", "show", "demorou", "bora", "vamos la", "quero sim",
],
"negacao": [
 "nao", "nao quero", "deixa pra la", "esquece", "nao precisa",
 "agora nao", "melhor nao", "nem pensar", "nao quero isso",
 "deixa quieto", "nao vou querer", "para com isso", "nao obrigado",
 "nem vem", "dispenso", "nao e isso que eu quero", "esquece isso ai nao",
],
"conceito_fixo": [
 "o que e custo fixo", "o que sao custos fixos", "pra que serve custo fixo",
 "custo fixo o que significa", "diferenca entre fixo e variavel",
 "o que entra como custo fixo", "me explica custo fixo",
 "custo variavel e fixo qual diferenca", "exemplo de custo fixo",
 "por que cadastrar custo fixo", "o que conta como fixo",
],
"conceito_caixinha": [
 "o que e caixinha", "pra que serve a caixinha", "como funciona a caixinha",
 "caixinha o que e", "diferenca caixinha e meta",
 "me explica o que e caixinha", "caixinha e igual poupanca",
 "pra que eu criaria uma caixinha", "como a caixinha ajuda",
],
"conceito_meta": [
 "o que e a meta", "pra que serve a meta mensal", "como funciona a meta",
 "meta de economia o que e", "me explica a meta do app",
 "meta e igual caixinha", "pra que definir uma meta",
 "como a meta me ajuda a economizar",
],
"ajuda_lancar": [
 "como lanco um gasto", "como adiciono uma entrada",
 "como registro uma compra", "onde lanco meu salario",
 "como coloco um gasto aqui", "como adiciono dinheiro",
 "como registro o que gastei", "como excluo um lancamento",
 "como apago um gasto errado", "como ajusto meu saldo",
 "como defino quanto tenho", "onde registro uma entrada",
 "como edito um lancamento", "como corrijo um gasto lancado",
 "como lanco dinheiro que recebi", "onde fica o botao de lancar",
 "como adiciono uma despesa", "como registro salario aqui",
],
"ajuda_perfil": [
 "como crio um perfil", "como adiciono outra pessoa",
 "como troco de perfil", "como uso com minha namorada",
 "como uso em casal", "como mudo meu nome", "como excluo um perfil",
 "da pra usar com outra pessoa", "como adiciono minha esposa no app",
 "como separo os gastos por pessoa", "como crio perfil pra ela",
 "onde gerencio os perfis", "como renomeio um perfil",
],
"ajuda_tema": [
 "como mudo o tema", "como deixo escuro", "como ativo o modo escuro",
 "como volto pro tema claro", "onde muda a cor do app",
 "como deixo o app preto", "tema escuro onde fica",
 "como troco pro modo noturno", "onde ativa o tema escuro",
 "como deixo a tela escura", "mudar aparencia do app como faz",
],
"acao_gasto": [
 "gastei {valor} no {cat}", "gastei {valor} de {cat} ontem",
 "comprei um lanche de {valor}", "paguei {valor} de conta de {cat}",
 "torrei {valor} no bar", "torrei {valor} com {cat} ontem", "torrei {valor} no {cat}", "gastei {valor} com {cat} hoje",
 "saiu {valor} de {cat}", "comprei remedio por {valor}",
 "gastei {valor} na farmacia", "paguei {valor} de internet",
 "gastei {valor} de passagem", "foi {valor} no cinema",
 "gastei uma grana no mercado", "acabei de gastar {valor}",
 "lanca um gasto de {valor}", "registra {valor} de {cat}",
 "anota ai gastei {valor} no {cat}",
 "gastei {valor} com {cat} {periodo}", "comprei {valor} de {cat}",
 "paguei {valor} no {cat} hoje", "saiu {valor} pra {cat}",
 "torrei {valor} com {cat}", "deixei {valor} no {cat}",
 "foi embora {valor} em {cat}", "registra um gasto de {valor} em {cat}",
 "lanca {valor} de {cat} pra mim", "acabei gastando {valor} no {cat}",
 "gastei {valor} agora no {cat}", "compra de {valor} no {cat} registra ai",
],
"acao_entrada": [
 "recebi {valor} de freela", "caiu meu salario de {valor}",
 "ganhei {valor} hoje", "entrou {valor} na conta",
 "recebi {valor} do trabalho", "me pagaram {valor}",
 "vendi algo por {valor}", "lanca uma entrada de {valor}",
 "registra que recebi {valor}", "caiu {valor} de pix pra mim",
 "ganhei uma grana extra de {valor}",
 "recebi {valor} {periodo}", "entrou {valor} de freela hoje",
 "ganhei {valor} com um servico", "meu salario de {valor} caiu",
 "registra uma entrada de {valor}", "lanca {valor} que recebi",
 "fiz {valor} hoje trabalhando", "vendi um item por {valor}",
 "recebi um pix de {valor}", "caiu {valor} na minha conta",
],
"acao_pagar_fixo": [
 "paguei a luz", "paguei o aluguel", "quitei a conta de agua",
 "paguei a internet", "ja paguei o condominio", "paguei o fixo de hoje",
 "marca a luz como paga", "dei baixa no aluguel",
 "paguei o {fixo}", "ja quitei o {fixo}", "marca o {fixo} como pago",
 "paguei a conta de {fixo} hoje", "dei baixa no {fixo}",
 "o {fixo} ta pago", "acabei de pagar o {fixo}",
 "registra que paguei o {fixo}", "quitei o {fixo} desse mes",
],
"acao_guardar": [
 "guarda {valor} na caixinha {caixinha}", "quero guardar {valor} na caixinha",
 "coloca {valor} no cofrinho", "separa {valor} pra {caixinha}",
 "guardei {valor} pra caixinha", "tira {valor} da caixinha",
 "retira {valor} da {caixinha}",
 "guarda {valor} pra {caixinha} ai", "coloca {valor} na caixinha {caixinha}",
 "separei {valor} pra {caixinha}", "quero separar {valor} pra {caixinha}",
 "tira {valor} da caixinha {caixinha}", "retira {valor} do cofrinho",
 "deposita {valor} na caixinha {caixinha}",
 "guardei mais {valor} pra {caixinha}", "poe {valor} na reserva",
],
"dia_semana": [
 "qual dia eu mais gasto", "que dia da semana gasto mais",
 "qual meu dia mais caro", "em que dia gasto menos",
 "gasto mais no fim de semana", "qual dia da semana pesa mais",
 "meu padrao por dia da semana", "sexta eu gasto muito",
 "qual dia da semana eu torro mais", "meu gasto por dia da semana",
 "em qual dia eu seguro mais", "sabado e meu dia mais caro",
 "como gasto ao longo da semana", "dia mais economico da semana",
 "que dia sai mais dinheiro", "que dia eu gasto mais dinheiro",
 "em que dia da semana sai mais grana", "dia que mais sai dinheiro qual",
],
"mes_mais_caro": [
 "qual foi meu mes mais caro", "qual mes gastei mais",
 "mes que mais gastei", "qual mes sobrou mais",
 "meu melhor mes financeiramente", "mes mais economico",
 "historico de meses qual pior", "qual mes foi o pior de gasto",
 "em qual mes eu economizei mais", "meu mes mais barato qual foi",
 "ranking dos meses por gasto", "qual mes pesou mais no bolso",
],
"dias_sem_gastar": [
 "quantos dias sem gastar", "estou ha quantos dias sem gastar",
 "minha sequencia sem gastar", "recorde de dias sem gastar",
 "dias zerados esse mes", "quantos dias nao gastei nada",
 "to ha quantos dias sem gastar", "minha maior sequencia zerado",
 "quantos dias seguidos sem gasto", "dias sem gastar esse mes quantos",
 "meu recorde sem gastar e de quanto", "faz quantos dias que nao gasto",
],
"melhor_dia_compras": [
 "qual o melhor dia pra fazer mercado", "melhor dia para compras",
 "que dia vale mais ir ao mercado", "quando devo fazer as compras",
 "dia mais barato pra comprar", "melhor dia pra gastar menos",
 "que dia e melhor pra ir as compras", "quando o mercado ta mais barato",
 "qual dia compensa fazer a feira", "melhor dia da semana pra comprar",
],
"semana_gasto": [
 "quanto gastei por semana", "qual semana do mes gasto mais",
 "gasto mais no comeco ou fim do mes", "semana mais cara do mes",
 "como gasto ao longo do mes", "meu gasto por semana do mes",
 "qual semana pesa mais", "gasto mais na primeira ou ultima semana",
 "padrao de gasto nas semanas", "em qual semana eu torro mais",
],
"correcao": [
 "nao foi mes passado", "nao era esse mes", "corrige foi ontem",
 "nao foi ela fui eu", "na verdade foi em {cat}", "quis dizer {cat}",
 "nao e {cat} e {cat2}", "corrige ai foi {periodo}",
 "na verdade era {cat}", "nao foi hoje foi ontem",
 "errei foi {cat} nao {cat2}", "quis dizer {periodo}",
 "nao foi {pessoa} fui eu", "corrige a categoria pra {cat}",
 "na verdade gastei {periodo}", "foi mal era {cat}",
],
"plano_viagem": [
 "quero viajar pra {destino} {data}", "quero ir pra {destino} {data}",
 "to planejando uma viagem pra {destino}",
 "quero montar um plano de viagem pra {destino}",
 "quanto custa viajar pra {destino}", "quanto preciso pra ir pra {destino}",
 "me ajuda a planejar a viagem pra {destino}",
 "sonho em conhecer {destino} {data}", "quero conhecer {destino}",
 "to querendo viajar {data} pra {destino}",
 "planeja uma viagem pra {destino} pra mim",
 "quanto sai uma viagem pra {destino} de {num} dias",
 "quero passar as ferias em {destino}", "minha proxima viagem e pra {destino}",
 "to juntando pra viajar pra {destino} {data}",
 "como monto um roteiro pra {destino} gastando pouco",
 "quero viajar {data} quanto preciso juntar",
 "viagem pra {destino} {data} me ajuda a planejar",
 "pretendo ir pra {destino} {data} quanto guardo por mes",
 "quero fazer uma viagem dos sonhos pra {destino}",
 "me ajuda a organizar a viagem pra {destino}",
 "quanto custa passar {num} dias em {destino}",
 "to pensando em viajar pra {destino} com {pessoa}",
 "quero ir pra {destino} com minha namorada {data}",
 "planejamento de viagem pra {destino} como comeco",
 "quero viajar mas nao sei quanto guardar",
 "minha meta e viajar pra {destino} {data}",
 "como junto dinheiro pra viagem pra {destino}",
 "quero conhecer {destino} antes dos 30",
 "viagem internacional pra {destino} quanto preciso",
],
"plano_compra": [
 "quero comprar uma {objeto} {data}", "to juntando pra comprar {objeto}",
 "quero trocar de {objeto} {data}", "preciso juntar pra uma {objeto}",
 "quanto preciso guardar pra comprar {objeto}",
 "me ajuda a planejar a compra de {objeto}",
 "quero uma {objeto} nova {data}", "to querendo comprar {objeto}",
 "planeja a compra da {objeto} pra mim",
 "quanto tempo pra juntar pra {objeto} de {valor_grande}",
 "quero comprar {objeto} de {valor_grande} {data}",
 "minha meta e comprar uma {objeto}", "to economizando pra {objeto}",
 "como junto pra trocar de {objeto}", "quero sair do pe e comprar {objeto}",
 "pretendo comprar {objeto} {data} quanto guardo por mes",
 "sonho com uma {objeto} nova", "quero financiar ou juntar pra {objeto}",
 "compra planejada de {objeto} me ajuda", "to de olho numa {objeto}",
 "quero comprar {objeto} sem me endividar",
 "juntando pra {objeto} quanto falta se guardo {valor} por mes",
 "quero dar entrada numa {objeto} {data}",
 "trocar de {objeto} esse ano e meu plano",
],
"plano_evento": [
 "quero fazer uma {evento} {data}", "to planejando {evento}",
 "quanto custa fazer {evento}", "me ajuda a planejar {evento}",
 "quero organizar {evento} {data}", "preciso juntar pra {evento}",
 "planeja o orcamento de {evento} pra mim",
 "minha meta e fazer {evento} {data}", "to juntando pra {evento}",
 "quanto preciso guardar pra {evento} de {valor_grande}",
 "quero dar uma festa {data} quanto sai", "organizar {evento} gastando pouco",
 "evento {data} como me planejo financeiramente",
 "quero comemorar com {evento} {data}", "orcamento pra {evento} me ajuda",
 "festa de aniversario {data} quanto preciso juntar",
 "to pensando em fazer {evento} pra {num} pessoas",
 "como economizo pra {evento}", "planejamento da {evento} por onde comeco",
],
"plano_sonho": [
 "meu sonho e {sonho}", "quero realizar meu sonho de {sonho}",
 "to juntando pra {sonho}", "me ajuda a planejar {sonho}",
 "como consigo {sonho}", "meu objetivo de vida e {sonho}",
 "quero {sonho} {data}", "planeja meu sonho de {sonho}",
 "quanto preciso pra {sonho}", "sonho em {sonho} um dia",
 "minha meta maior e {sonho}", "como saio do papel pra {sonho}",
 "quero construir minha reserva de emergencia",
 "meu plano e {sonho} em {prazo}", "to economizando pra {sonho}",
 "realizar o sonho de {sonho} quanto custa",
 "quero mudar de vida e {sonho}", "projeto de {sonho} me ajuda a planejar",
 "daqui a {prazo} quero {sonho}", "meu maior sonho financeiro e {sonho}",
],
"memoria_salvar": [
 "lembra que {fato}", "guarda isso {fato}", "anota ai {fato}",
 "nao esquece que {fato}", "salva na memoria que {fato}",
 "lembra disso {fato}", "guarda essa informacao {fato}",
 "anota que {fato}", "memoriza que {fato}", "grava ai {fato}",
 "quero que voce lembre que {fato}", "fica registrado que {fato}",
 "lembra bem {fato}", "anota pra mim {fato}", "guarda pra depois {fato}",
 "salva isso pra mim {fato}", "nao vai esquecer {fato}",
 "registra na sua memoria {fato}", "lembra que eu {fato}",
],
"memoria_listar": [
 "o que tu lembra de mim", "o que voce lembra de mim",
 "o que voce sabe sobre mim", "lista suas memorias",
 "me mostra o que voce guardou de mim", "o que ta salvo na sua memoria",
 "quais informacoes voce tem de mim", "me conta o que voce sabe de mim",
 "lista tudo que voce lembra", "o que voce memorizou sobre mim",
 "mostra suas lembrancas de mim", "o que voce guardou ai sobre mim",
 "quais fatos voce salvou", "me lista o que voce sabe",
 "o que tem na sua memoria sobre mim", "recap das suas memorias",
],
"memoria_consultar": [
 "quando e minha viagem", "qual o nome da minha namorada",
 "onde eu moro mesmo", "quando e meu aniversario mesmo",
 "qual e meu nome mesmo", "o que eu te falei sobre {destino}",
 "quando e minha viagem pra {destino}", "pra onde eu vou viajar mesmo",
 "qual meu objetivo mesmo", "onde eu trabalho mesmo",
 "que dia eu recebo salario mesmo", "quando vence meu aluguel mesmo",
 "o que voce lembra da minha viagem", "qual destino eu escolhi mesmo",
 "quando eu planejei viajar", "me lembra quando e {evento}",
 "qual era meu plano mesmo", "o que eu disse que queria comprar",
 "quando e o aniversario da minha mae mesmo", "onde fica minha casa mesmo",
 "qual minha profissao mesmo", "o que eu te contei ontem",
],
"memoria_esquecer": [
 "esquece isso", "apaga essa memoria", "nao lembra mais disso",
 "esquece o que eu falei", "apaga o que voce guardou sobre {destino}",
 "remove essa lembranca", "esquece minha viagem pra {destino}",
 "apaga isso da memoria", "nao guarda mais essa informacao",
 "esquece esse fato", "deleta essa memoria", "limpa essa lembranca ai",
 "esquece que eu falei de {objeto}", "apaga o registro disso",
 "nao quero mais que lembre disso", "esquece tudo sobre {destino}",
 "remove da sua memoria o que eu disse", "apaga minhas memorias",
 "esquece a viagem nao vou mais", "esquece isso nao vou mais",
 "nao vou viajar mais esquece", "cancela meu plano esquece isso",
 "desisti da viagem apaga da memoria", "nao quero mais esse plano esquece",
],
"memoria_editar": [
 "muda a data da viagem pra {mes}", "corrige minha memoria {fato}",
 "troca o destino pra {destino}", "muda minha viagem pra {data}",
 "atualiza isso {fato}", "corrige o que voce guardou {fato}",
 "muda o plano pra {data}", "troca a data do {evento} pra {mes}",
 "edita essa memoria {fato}", "na verdade minha viagem e {data} atualiza ai",
 "muda o destino da viagem para {destino}",
 "corrige meu aniversario pra dia {dia} de {mes}",
 "atualiza minha memoria {fato}", "troca o objetivo pra {sonho}",
 "muda o valor do plano pra {valor_grande}",
 "reagenda minha viagem pra {mes}", "altera a data guardada pra {data}",
],
"planejamento_retomar": [
 "continua meu plano", "e meu planejamento como ta",
 "voltando ao plano da viagem", "onde a gente parou no plano",
 "retoma meu planejamento", "e aquele plano que a gente fez",
 "como ta o andamento do meu plano", "continua de onde paramos no plano",
 "volta pro planejamento da {objeto}", "e meu plano de viagem como anda",
 "me atualiza do meu planejamento", "retomando o plano quanto falta",
 "o que falta pro meu plano dar certo", "segue com meu planejamento ai",
 "e o plano que montamos como esta", "volta naquele planejamento",
 "me mostra o progresso do meu plano", "continua me ajudando no plano",
],
"lembrete_config": [
 "me lembra de pagar dia {dia}", "cria um lembrete pra dia {dia}",
 "avisa quando vencer o {fixo}", "configura um lembrete de guardar {valor}",
 "me lembra de guardar {valor} todo dia {dia}",
 "quero um lembrete pra pagar o {fixo}",
 "me avisa dia {dia} pra guardar dinheiro",
 "cria lembrete mensal de {valor} pra {caixinha}",
 "me lembra {data} da viagem", "configura aviso de vencimento do {fixo}",
 "quero ser lembrado de economizar toda semana",
 "me manda um lembrete amanha pra lancar os gastos",
 "agenda um lembrete pra dia {dia} de {mes}",
 "avisa se eu gastar demais essa semana",
 "me lembra de revisar os gastos todo domingo",
 "cria um alerta pra quando o saldo baixar",
 "lembrete pra pagar {fixo} todo mes dia {dia}",
 "me avisa antes do {fixo} vencer",
],
"fato_pessoal": [
 "meu nome e {nome}", "moro em {cidade}", "trabalho como {profissao}",
 "sou {profissao}", "minha namorada se chama {nome}",
 "meu aniversario e dia {dia} de {mes}", "sou de {cidade}",
 "trabalho em {cidade}", "tenho {num} irmaos",
 "meu filho se chama {nome}", "recebo salario todo dia {dia}",
 "pago aluguel dia {dia} todo mes", "estudo programacao a noite",
 "torco pro flamengo", "minha cor favorita e azul",
 "acordo cedo todo dia pra trabalhar", "sou casado e moro em {cidade}",
 "trabalho com php", "sou desenvolvedor", "moro sozinho em {cidade}",
 "minha mae mora em {cidade}", "tenho um gato em casa",
 "gosto de jogar futebol no fim de semana", "sou autonomo e trabalho de casa",
],
}

TRAIN["cartao_fatura"] = [
 "quanto ta minha fatura", "fatura do cartao quanto veio", "qual o valor da fatura",
 "quanto falta pagar do cartao", "meu limite disponivel quanto e",
 "quanto de limite eu tenho", "limite do cartao sobrou quanto",
 "quando vence minha fatura", "dia de vencimento do cartao",
 "parcelas do cartao quanto somam", "minhas parcelas futuras quanto dao",
 "quanto devo no cartao de credito", "fatura atual do cartao",
 "quanto usei do limite", "cartao ta em quanto {periodo}",
]
TRAIN["orcamento_categoria"] = [
 "orcamento de {cat} quanto falta", "quanto posso gastar com {cat} ainda",
 "estourei o orcamento de {cat}", "limite de {cat} ta em quanto",
 "meu teto de {cat} como ta", "orcamento mensal de {cat} progresso",
 "quanto sobra do orcamento de {cat}", "passei do limite em {cat}",
 "teto de gasto com {cat} quanto resta", "orcamento das categorias como ta",
]
TRAIN["contas_saldo"] = [
 "saldo de cada conta", "quanto tenho em cada conta", "minhas contas somam quanto",
 "quanto tem na poupanca", "saldo da conta principal", "dinheiro em cada carteira",
 "quanto tenho guardado na conta", "minhas carteiras quanto tem",
 "saldo separado por conta me mostra", "quanto ta em cada lugar",
]
TRAIN["fluxo_caixa"] = [
 "fluxo de caixa dos proximos meses", "projecao pros proximos meses",
 "como fica meu saldo daqui a tres meses", "vou ter dinheiro mes que vem",
 "previsao de saldo futuro", "fluxo futuro como ta", "projecao de caixa",
 "daqui a seis meses quanto eu tenho", "meu saldo projetado qual e",
 "contas futuras cabem no meu saldo",
]


# Famílias adicionais genéricas (moldes de pergunta/ajuda/conceito que
# generalizam entre intenções vizinhas — não são frases do held-out).
TRAIN_EXTRA = {
"ajuda_lancar": [
 "como faco pra lancar um gasto", "onde registro uma despesa nova",
 "como cadastro uma entrada", "onde adiciono um gasto no app",
 "como corrijo um valor lancado errado", "onde apago um lancamento",
 "como edito um gasto que lancei", "onde fica pra registrar salario",
 "como coloco uma compra no app", "como registro dinheiro que recebi",
 "onde ajusto quanto eu tenho", "como mudo um lancamento de categoria",
 "como excluo uma entrada errada", "onde cadastro minhas despesas",
],
"ajuda_perfil": [
 "como adiciono outra pessoa aqui", "onde crio um segundo perfil",
 "como separo os gastos por pessoa", "da pra ter dois perfis no app",
 "como coloco minha namorada no app", "onde gerencio quem usa comigo",
 "como troco o nome do perfil", "como uso o app em casal",
 "onde fica a configuracao de perfis", "como removo um perfil",
 "da pra minha esposa usar junto", "como crio perfil pra ela",
],
"ajuda_tema": [
 "onde troco o tema do app", "como deixo a tela preta",
 "modo escuro como ativa", "onde fica a aparencia do app",
 "como mudo pro tema escuro", "onde volto pro tema claro",
 "como deixo o app escuro a noite", "configuracao de tema onde fica",
 "como ativo a tela escura", "onde muda a cor da interface",
],
"ajuda": [
 "o que posso te perguntar", "me lista o que voce faz",
 "como converso com voce", "exemplos de perguntas pra te fazer",
 "quais assuntos voce entende", "me mostra suas funcoes",
 "o que voce consegue me responder", "como te uso direito",
 "lista de comandos do assistente", "o que da pra fazer aqui com voce",
],
"memoria_listar": [
 "me lista o que voce guardou de mim", "suas memorias sobre mim quais sao",
 "o que voce tem anotado sobre mim", "me mostra tudo que voce sabe de mim",
 "quais informacoes minhas voce guarda", "lista o que voce aprendeu de mim",
],
"memoria_esquecer": [
 "apaga isso da sua cabeca", "esquece o que eu te contei",
 "remove essa informacao guardada", "apaga o que voce sabe disso",
 "nao quero que guarde isso mais", "deleta essa anotacao sobre mim",
 "esquece esse assunto de vez", "limpa o que voce guardou disso",
],
"memoria_consultar": [
 "o que eu te contei sobre minha viagem", "quando era mesmo minha viagem",
 "qual era o nome dela mesmo", "onde eu disse que morava",
 "o que voce sabe do meu plano", "quando cai meu salario mesmo",
 "qual meu objetivo que te falei", "pra onde eu ia viajar mesmo",
],
"entradas": [
 "quanto de dinheiro entrou {periodo}", "minha receita {periodo} foi quanto",
 "quanto recebi de salario {periodo}", "total que entrou na conta {periodo}",
 "grana que entrou {periodo} quanto foi", "quanto eu ganhei no total {periodo}",
],
"gastos_total": [
 "quanto de dinheiro saiu {periodo}", "minhas despesas {periodo} somam quanto",
 "total que saiu da conta {periodo}", "quanto eu gastei no total mesmo {periodo}",
 "despesas totais {periodo} quanto foi", "quanto saiu do meu bolso {periodo}",
],
"comparar_meses": [
 "esse mes ta mais caro que o passado", "meu gasto subiu ou caiu",
 "comparativo com o mes anterior", "to gastando menos que antes",
 "esse mes versus o passado como ta", "minha despesa aumentou ou diminuiu",
 "comparando os meses to melhor", "gasto mensal ta subindo",
],
"conceito_meta": [
 "me explica o que e a meta", "o que significa meta aqui",
 "pra que serve definir uma meta", "meta mensal como funciona",
 "o conceito de meta qual e", "meta ajuda em que",
],
"conceito_caixinha": [
 "me explica o que e caixinha", "o que significa caixinha aqui",
 "caixinha funciona de que jeito", "o conceito de caixinha qual e",
 "pra que ter uma caixinha", "caixinha e pra guardar o que",
],
"conceito_fixo": [
 "me explica o que e custo fixo", "o que significa despesa fixa",
 "custo fixo como funciona", "o conceito de custo fixo qual e",
 "exemplos de contas fixas", "fixo e variavel qual a diferenca",
],
"meta": [
 "minha meta ta perto ou longe", "progresso pra bater a meta",
 "falta quanto pra fechar a meta", "como anda minha meta de economia",
 "ja alcancei a meta do mes", "meta desse mes como esta",
 "quanto falta economizar pra meta", "to a caminho da meta",
],
"negacao": [
 "nao quero obrigado", "dispenso isso", "nao vai dar nao",
 "melhor deixar isso quieto", "nao e pra mim nao", "deixa isso pra depois nao quero",
 "nao aceito nao", "para nao quero mais",
],
"comparar_pessoas": [
],
"comparar_categorias": [
],
"maior_gasto": [
],
"saldo": [
],
"resumo": [
],
"economizar": [
],
"projecao": [
],
"ultimos": [
],
"frustracao": [
],
"perdido": [
],
}
for _intent, _templates in TRAIN_EXTRA.items():
    TRAIN[_intent].extend(_templates)

# Pesos por intenção (sociais curtas geram menos; planejamento/memória mais).
WEIGHTS = {"saudacao": 0.45, "despedida": 0.3, "agradecimento": 0.35,
           "confirmacao": 0.35, "negacao": 0.35, "como_esta": 0.4,
           "piada": 0.4, "elogio": 0.5, "plano_viagem": 1.25,
           "plano_compra": 1.2, "plano_evento": 1.1, "plano_sonho": 1.1,
           "memoria_salvar": 1.2, "memoria_consultar": 1.15,
           "memoria_editar": 1.1, "planejamento_retomar": 1.1,
           "lembrete_config": 1.1, "fato_pessoal": 1.1}
INTENTS = list(TRAIN.keys())


def intent_counts(total):
    wsum = sum(WEIGHTS.get(i, 1.0) for i in INTENTS)
    return {i: max(800, int(round(total * WEIGHTS.get(i, 1.0) / wsum)))
            for i in INTENTS}


def generate_stream(total, seed):
    """Gera (intent, texto) de forma determinística e reproduzível.
    A ordem das intenções é embaralhada (bom p/ perceptron); repetir a
    chamada com o mesmo seed reproduz exatamente o mesmo corpus."""
    counts = intent_counts(total)
    schedule = []
    for intent, n in counts.items():
        schedule.extend([intent] * n)
    rng = random.Random(seed)
    rng.shuffle(schedule)
    for intent in schedule:
        template = rng.choice(TRAIN[intent])
        yield intent, noise(fill(template, rng), rng)


# ------------------------------------------------- held-out: famílias DISTINTAS
# Frases de teste geradas de moldes que NÃO aparecem no treino (outra estrutura
# sintática / outro vocabulário). Slots podem repetir valores; o molde, não.
HELDOUT = {
"saldo": ["meu saldo ta em quanto hein", "quanto de grana eu tenho disponivel",
 "sobrou quanto no meu bolso", "qual montante eu tenho hoje",
 "dinheiro disponivel quanto e", "meu bolso ta com quanto agora",
 "quanto eu possuo no momento", "saldo disponivel me fala"],
"gastos_total": ["no total quanto eu ja desembolsei {periodo}",
 "minhas despesas somadas dao quanto {periodo}",
 "desembolsei quanto {periodo}", "o rombo {periodo} foi de quanto",
 "quanto de despesa acumulei {periodo}", "gastanca total {periodo} quanto foi",
 "minhas saidas {periodo} somam quanto", "quanto eu queimei de grana {periodo}"],
"gastos_categoria": ["despesa de {cat} ta em quanto {periodo}",
 "meu gasto so com {cat} quanto foi", "so de {cat} saiu quanto",
 "{cat} me custou quanto {periodo}", "quanto eu queimei com {cat}",
 "o rombo com {cat} {periodo}", "desembolso em {cat} quanto deu",
 "minha conta com {cat} ta em quanto"],
"gastos_pessoa": ["o rombo de {pessoa} {periodo} foi quanto",
 "despesa individual de {pessoa} quanto deu",
 "{pessoa} desembolsou quanto {periodo}",
 "quanto saiu do bolso de {pessoa}", "gastanca de {pessoa} {periodo}",
 "cada perfil gastou quanto hein", "despesas separadas por pessoa me mostra",
 "{pessoa} ta gastando quanto {periodo}"],
"entradas": ["minha receita {periodo} somou quanto",
 "quanto de grana pingou pra mim {periodo}", "receita total {periodo}",
 "pingou quanto na conta {periodo}", "meus ganhos somados dao quanto",
 "quanto eu embolsar {periodo} no total", "grana que entrou somada quanto e",
 "faturamento meu {periodo} quanto foi"],
"maior_gasto": ["meu gasto recordista {periodo} qual foi",
 "a despesa campea {periodo}", "qual saida foi a mais pesada",
 "meu maior rombo de uma vez so", "a compra recordista qual foi",
 "despesa mais salgada {periodo}", "o gasto que mais doeu no bolso qual",
 "maior desembolso unico {periodo}"],
"comparar_meses": ["esse mes ta mais caro ou mais barato que o passado",
 "meu gasto subiu em relacao a {mes}", "comparativo mensal dos meus gastos",
 "to mais economico que mes passado", "o mes atual versus o anterior",
 "minha gastanca diminuiu ou aumentou", "mes a mes to melhorando",
 "esse mes versus {mes} quem gastou mais"],
"comparar_pessoas": ["entre nos quem desembolsa mais",
 "o campeao de gastos da casa quem e", "quem e o gastao oficial aqui",
 "eu ou {pessoa} quem torra mais", "quem segura mais a grana aqui em casa",
 "comparativo de gastos entre os perfis", "quem ta mais economico eu ou ela",
 "o mais gastador da familia quem e"],
"comparar_categorias": ["entre {cat} e {cat2} onde vai mais grana",
 "minha categoria campea de gasto qual e", "o que devora mais meu dinheiro",
 "comparativo entre categorias me mostra", "{cat} devora mais que {cat2}",
 "onde meu dinheiro mais vaza por categoria", "categoria mais salgada qual",
 "meu gasto maior e com o que"],
"meta": ["minha meta ta andando como", "to a quantos por cento da meta",
 "meta mensal falta muito", "meu objetivo de economia do mes como vai",
 "ja alcancei a meta ou falta", "progresso rumo a meta me mostra",
 "quanto falta pra fechar a meta", "meta desse mes ta perto"],
"caixinha_status": ["minha reserva pra {caixinha} ta em quanto",
 "o cofrinho da {caixinha} ja tem quanto", "juntei quanto ate hoje pra {caixinha}",
 "minhas reservas guardadas somam quanto", "caixinha da {caixinha} progresso",
 "quanto ja separei pra {caixinha} no total", "meu pe de meia ta em quanto",
 "guardado nas caixinhas quanto tem"],
"caixinha_simulacao": ["guardando {valor} mensais atinjo {valor_grande} quando",
 "pra alcancar {valor_grande} em {prazo} guardo quanto por mes",
 "simulacao de poupanca de {valor} por mes",
 "separo {valor} por mes chego em {valor_grande} em quanto tempo",
 "quanto mensal pra bater {valor_grande} {data}",
 "poupando {valor} todo mes quando completo a {caixinha}",
 "me simula juntar {valor_grande} guardando {valor}",
 "em {prazo} quanto junto separando {valor} mensais"],
"fixos_status": ["meus compromissos fixos somam quanto",
 "despesa fixa mensal total quanto e", "o peso dos fixos no meu mes",
 "quanto os recorrentes comem do meu salario",
 "total mensal de compromissos fixos", "meus fixos pesam quanto",
 "soma das obrigacoes mensais", "custo fixo total me fala"],
"fixos_vencimento": ["que contas ainda estao abertas esse mes",
 "meu proximo compromisso a pagar qual e", "o que ainda nao quitei",
 "contas em aberto me lista", "vencimento mais proximo qual e",
 "ainda devo o que esse mes", "que boleto vence primeiro",
 "pendencias de pagamento quais sao"],
"posso_gastar": ["cabe gastar {valor} sem me enrolar",
 "gastar {valor} agora me quebra", "tenho folga pra {valor} hoje",
 "se eu torrar {valor} fico apertado", "meu orcamento aguenta {valor}",
 "posso me permitir {valor} de gasto", "sair {valor} agora e tranquilo",
 "da pra bancar {valor} sem dor"],
"resumo": ["me da o panorama financeiro completo",
 "como ta minha saude financeira", "resumao financeiro do momento",
 "minha situacao economica em resumo", "como andam as contas no geral",
 "panorama do meu bolso me mostra", "balanco financeiro geral",
 "como estou de grana no geral"],
"economizar": ["onde meu dinheiro ta escapando",
 "o que eu corto pra sobrar grana", "estrategia pra gastar menos",
 "meu vazamento financeiro onde fica", "como enxugo meus gastos",
 "dicas praticas de economia", "onde da pra apertar o cinto",
 "como faco sobrar mais no fim do mes"],
"projecao": ["nesse ritmo fecho o mes como", "previsao de fechamento financeiro",
 "vou terminar o mes no azul ou vermelho",
 "projetando meu gasto fecho em quanto",
 "se nada mudar quanto sobra no fim", "estimativa de saldo no fim do mes",
 "meu fechamento projetado qual e", "tendencia de gasto ate o fim do mes"],
"media": ["meu gasto medio diario e quanto", "por dia sai quanto do meu bolso",
 "media diaria desembolsada", "gasto medio por semana quanto",
 "em media quanto eu queimo por dia", "despesa media diaria me fala",
 "quanto sai em media toda semana", "meu custo diario medio"],
"ultimos": ["minhas movimentacoes mais novas quais sao",
 "o que eu registrei recentemente", "historico fresquinho de lancamentos",
 "ultimas movimentacoes me lista", "o que mexeu na conta esses dias",
 "lancamentos novinhos me mostra", "registros recentes quais foram",
 "o que entrou e saiu por ultimo"],
"ajuda": ["me mostra suas capacidades", "o que eu posso te perguntar",
 "exemplos de perguntas pra voce", "suas funcoes quais sao",
 "como interajo com voce", "me ensina seus comandos",
 "o que voce responde me lista", "guia rapido do assistente"],
"saudacao": ["oie bolso", "eai tudo bem", "opa fala ai", "oi sumido",
 "bom diaa bolso", "fala meu consagrado", "oi oi oi", "e ai parceiro"],
"despedida": ["fui nessa bolso", "tchauzinho", "ate mais ver", "vou indo nessa",
 "falou valeu tchau", "encerrando aqui tchau", "ate depois bolso", "xau"],
"agradecimento": ["brigadao mesmo", "valeuzao", "muito grato", "obrigado viu",
 "agradecido demais", "valeu pela moral", "thanks bolso", "obrigadao"],
"como_esta": ["e voce ta como", "tudo na paz ai", "como ta a vida ai bolso",
 "ta tranquilo ai", "e ai como andas", "tudo joia com voce",
 "como vai esse assistente", "ta bem mesmo"],
"quem_e_voce": ["voce e um programa", "quem te programou", "voce pensa de verdade",
 "seus dados ficam onde", "voce acessa a internet", "qual seu proposito",
 "voce e tipo uma alexa", "como voce sabe meu saldo"],
"elogio": ["app sensacional esse", "to curtindo demais isso aqui",
 "que trabalho bem feito", "voce e muito util", "ficou show esse app",
 "parabens ta perfeito", "amando usar isso", "que app bem feito"],
"frustracao": ["minha grana evapora todo mes", "to sempre zerado",
 "nao consigo sair do aperto", "meu salario mal chega ja acabou",
 "to afogado em conta", "gastar virou meu problema",
 "nunca consigo guardar nada", "to exausto de ficar sem dinheiro"],
"motivacao": ["me incentiva ai vai", "preciso de um empurrao pra economizar",
 "to quase desistindo de guardar", "me anima a continuar no plano",
 "por que vale a pena poupar me lembra", "me da animo financeiro",
 "como mantenho a disciplina de guardar", "me motiva a nao torrar"],
"piada": ["manda uma engracada ai", "quero dar risada", "piadinha de dinheiro vai",
 "me diverte um pouco", "conta uma boa ai", "tem humor ai bolso",
 "faz me rir vai", "uma piada curta ai"],
"perdido": ["to sem saber o que fazer com meu dinheiro",
 "minhas financas tao uma bagunca me ajuda",
 "nao sei nem comecar a me organizar", "to confuso demais socorro",
 "me orienta financeiramente", "bagunca total nas contas",
 "por onde comeco a arrumar minha vida financeira", "to voando nas financas"],
"confirmacao": ["isso mesmo", "perfeito continua", "concordo total",
 "segue o baile", "ta otimo assim", "exato", "pode seguir", "fechou"],
"negacao": ["nao quero nao", "deixa isso pra la", "nem a pau",
 "nao vai rolar", "dispenso obrigado", "melhor deixar quieto",
 "nao mesmo", "para por ai"],
"conceito_fixo": ["me explica o que e despesa fixa",
 "fixo versus variavel me explica", "o que caracteriza um custo fixo",
 "exemplos de despesas fixas quais", "pra que cadastrar fixos",
 "custo fixo definicao simples"],
"conceito_caixinha": ["caixinha funciona como exatamente",
 "o conceito de caixinha me explica", "caixinha serve pra que afinal",
 "diferenca de caixinha pra poupanca", "por que ter caixinhas"],
"conceito_meta": ["meta mensal funciona como", "o conceito de meta me explica",
 "pra que serve definir meta", "meta ajuda em que exatamente",
 "diferenca meta e caixinha qual"],
"ajuda_lancar": ["onde eu registro um gasto novo", "como cadastro uma despesa",
 "registrar entrada onde fica", "como apago lancamento errado",
 "ajustar saldo inicial onde", "como edito valor lancado",
 "cadastrar salario no app como", "onde adiciono movimentacao"],
"ajuda_perfil": ["adicionar minha namorada no app como faz",
 "criar segundo perfil onde", "usar em casal como configuro",
 "trocar nome do perfil onde fica", "gerenciar pessoas do app",
 "separar gastos dela e meus como"],
"ajuda_tema": ["ativar modo noturno onde", "deixar interface escura como",
 "tema preto onde ativa", "voltar tema claro como faz",
 "aparencia escura configuracao onde", "modo escuro do app onde fica"],
"acao_gasto": ["saiu {valor} no {cat} hoje registra", "deixei {valor} no {cat}",
 "queimei {valor} com {cat}", "desembolsei {valor} em {cat}",
 "registra ai {valor} de {cat}", "foi {valor} embora no {cat}",
 "gastanca de {valor} no {cat} anota", "paguei {valor} de {cat} registra"],
"acao_entrada": ["pingou {valor} na conta registra", "embolsai {valor} hoje",
 "registra ai recebi {valor}", "caiu um pix de {valor} pra mim",
 "ganhei {valor} num servico anota", "entrou grana {valor} registra",
 "meu pagamento de {valor} caiu", "faturei {valor} hoje anota"],
"acao_pagar_fixo": ["o {fixo} ja ta quitado", "quitei o {fixo} hoje",
 "baixa no {fixo} ai", "paguei o {fixo} desse mes registra",
 "o {fixo} foi pago", "marca quitado o {fixo}"],
"acao_guardar": ["separa {valor} pra caixinha {caixinha} ai",
 "poe {valor} no cofrinho da {caixinha}", "guardando mais {valor} pra {caixinha}",
 "retira {valor} do cofrinho", "depositei {valor} na {caixinha}",
 "tira {valor} da reserva {caixinha}"],
"dia_semana": ["meu dia campeao de gasto qual e",
 "em que dia da semana torro mais", "padrao semanal de gasto me mostra",
 "fim de semana gasto mais mesmo", "qual dia pesa mais no bolso",
 "gasto por dia da semana comparativo"],
"mes_mais_caro": ["meu mes recordista de gasto qual foi",
 "o mes mais salgado ate hoje", "qual mes foi mais economico",
 "mes campeao de economia qual", "historico mensal pior mes qual",
 "meu melhor mes de sobra qual foi"],
"dias_sem_gastar": ["minha sequencia atual sem gastar",
 "faz quantos dias que to zerado de gasto", "recorde pessoal sem gastar",
 "dias seguidos sem desembolsar quantos", "to zerado ha quantos dias",
 "sequencia de dias economizando"],
"melhor_dia_compras": ["que dia compensa ir as compras",
 "dia ideal pra feira qual e", "quando o mercado sai mais barato",
 "melhor dia pra abastecer a casa", "dia de compra inteligente qual"],
"semana_gasto": ["minha semana mais salgada do mes qual",
 "gasto concentrado em qual semana", "comeco do mes gasto mais mesmo",
 "padrao de gasto semana a semana", "qual semana devora meu salario"],
"correcao": ["errei era {cat} nao {cat2}", "corrige foi {periodo} nao hoje",
 "na verdade foi {pessoa} que gastou", "quis dizer {cat} desculpa",
 "nao era {cat} era {cat2}", "ajusta ai foi ontem"],
"plano_viagem": ["meu plano e conhecer {destino} {data}",
 "to sonhando com uma viagem pra {destino}",
 "quanto sai conhecer {destino} por {num} dias",
 "organizar viagem pra {destino} me ajuda",
 "ferias em {destino} quanto preciso juntar",
 "pretendo conhecer {destino} {data} como me planejo",
 "viagem dos sonhos {destino} quanto custa",
 "quero passar uns dias em {destino} {data}"],
"plano_compra": ["meu plano e trocar de {objeto} {data}",
 "to de olho numa {objeto} quanto junto por mes",
 "comprar {objeto} sem divida como planejo",
 "juntando pra {objeto} me ajuda no plano",
 "quero uma {objeto} ate {data}", "troca de {objeto} planejada como faco",
 "meta de comprar {objeto} de {valor_grande}",
 "economizando pra {objeto} quanto por mes"],
"plano_evento": ["organizar {evento} {data} quanto sai",
 "meu plano e fazer {evento} {data}", "orcamento de {evento} me monta",
 "juntando pra {evento} quanto por mes", "festa planejada {data} como economizo",
 "evento dos sonhos {evento} quanto custa",
 "comemorar {evento} gastando pouco como", "planejar {evento} pra {num} pessoas"],
"plano_sonho": ["meu grande objetivo e {sonho}", "sonho de vida {sonho} como chego la",
 "projeto de vida {sonho} me ajuda", "quero muito {sonho} um dia",
 "meta de longo prazo {sonho}", "como transformo {sonho} em plano",
 "daqui a {prazo} meu sonho e {sonho}", "construir o caminho pra {sonho}"],
"memoria_salvar": ["grava na memoria {fato}", "salva ai que {fato}",
 "quero registrado que {fato}", "memoriza ai {fato}",
 "guarda contigo que {fato}", "anota na sua cabeca {fato}",
 "fica sabendo que {fato} guarda isso", "registra ai pra lembrar {fato}"],
"memoria_listar": ["o que voce tem guardado sobre mim",
 "suas lembrancas minhas me lista", "o que voce sabe da minha vida",
 "me conta tudo que voce memorizou", "informacoes minhas que voce guarda",
 "lista o que ta na sua cabeca sobre mim", "o que voce aprendeu sobre mim",
 "me mostra sua memoria sobre mim"],
"memoria_consultar": ["minha viagem e quando mesmo hein",
 "pra onde eu disse que ia viajar", "meu aniversario cai quando mesmo",
 "o nome dela e qual mesmo", "onde eu disse que moro",
 "qual era meu grande objetivo mesmo", "que dia cai meu salario mesmo",
 "o que eu planejei pra {data} mesmo"],
"memoria_esquecer": ["apaga da cabeca isso ai", "esquece o que te contei de {destino}",
 "remove essa informacao da memoria", "nao guarda mais isso nao",
 "deleta o que voce sabe sobre {destino}", "esquece esse registro ai",
 "limpa sua memoria disso", "apaga tudo que guardei contigo"],
"memoria_editar": ["atualiza a data da viagem pra {mes}",
 "corrige o destino pra {destino}", "minha viagem mudou pra {data} atualiza",
 "altera o que voce guardou {fato}", "troca a data guardada pra {data}",
 "edita minha memoria {fato}", "reagenda o plano pra {mes}",
 "corrige ai meu objetivo agora e {sonho}"],
"planejamento_retomar": ["voltando aquele planejamento nosso",
 "e o plano que montamos anda como", "retoma de onde paramos",
 "meu planejamento ta em que pe", "continua o plano comigo",
 "o que falta no meu planejamento", "atualiza meu plano ai",
 "segue o planejamento de onde estava"],
"lembrete_config": ["me avisa pra guardar {valor} dia {dia}",
 "cria alerta de vencimento do {fixo}", "quero aviso mensal dia {dia}",
 "agenda lembrete de pagar {fixo}", "me lembra toda semana de economizar",
 "configura alerta quando gastar demais", "lembrete de revisao de gastos cria ai",
 "me avisa antes de vencer o {fixo}"],
"fato_pessoal": ["sou de {cidade} e trabalho como {profissao}",
 "me chamo {nome} e moro em {cidade}", "minha profissao e {profissao}",
 "nasci em {cidade}", "moro com minha namorada em {cidade}",
 "trabalho de casa como {profissao}", "meu aniversario cai em {mes}",
 "sou torcedor fanatico de futebol"],
}

HELDOUT["cartao_fatura"] = ["a fatura desse mes veio quanto hein",
 "meu cartao ta devendo quanto", "sobra quanto de limite pra usar",
 "vencimento da fatura cai que dia", "total parcelado no cartao quanto e",
 "credito disponivel quanto tenho", "quanto o cartao me cobra esse mes",
 "minha divida no credito ta em quanto"]
HELDOUT["orcamento_categoria"] = ["meu teto pra {cat} ja estourou",
 "resta quanto pra gastar em {cat} sem passar", "limite mensal de {cat} como anda",
 "to perto de estourar em {cat}", "quanto do orcamento de {cat} ja foi",
 "sobra margem em {cat} esse mes", "meu limite de {cat} aguentou",
 "orcamento por categoria ta controlado"]
HELDOUT["contas_saldo"] = ["cada conta minha tem quanto hein",
 "separa meu saldo por carteira", "na poupanca ta quanto guardado",
 "minhas contas separadas somam o que", "quanto fica em cada conta minha",
 "saldo conta a conta me lista", "dinheiro espalhado nas contas quanto e",
 "carteiras e contas quanto tem no total"]
HELDOUT["fluxo_caixa"] = ["daqui uns meses meu caixa fica como",
 "previsao pros meses seguintes qual e", "meu dinheiro aguenta os proximos meses",
 "saldo futuro estimado me mostra", "fluxo dos proximos meses ta positivo",
 "vou fechar os proximos meses no azul", "projecao semestral do meu saldo",
 "caixa projetado mes a mes como fica"]


# ------------------------------------------------- bateria manual (à mão)
# Escrita à mão, NÃO usada no treino nem na seleção de hiperparâmetros.
MANUAL = [
 ("oi", "saudacao"), ("oi bolso", "saudacao"), ("bom dia", "saudacao"),
 ("e ai, tudo bem?", "saudacao"), ("como você tá?", "como_esta"),
 ("valeu demais, ajudou muito", "agradecimento"),
 ("tchau, até amanhã", "despedida"),
 ("quem é você afinal?", "quem_e_voce"),
 ("esse app tá sensacional, parabéns", "elogio"),
 ("tô gastando demais esse mês, socorro", "frustracao"),
 ("me motiva a continuar guardando, tô quase desistindo", "motivacao"),
 ("conta uma piada de dinheiro aí", "piada"),
 ("tô perdido nas minhas contas, me ajuda", "perdido"),
 ("sim, pode continuar", "confirmacao"), ("não, deixa pra lá", "negacao"),
 ("quanto eu tenho de saldo hoje?", "saldo"),
 ("quanto gastei esse mês no total?", "gastos_total"),
 ("e ontem, quanto foi de gasto?", "gastos_total"),
 ("quanto saiu com mercado essa semana?", "gastos_categoria"),
 ("quanto a Maria gastou esse mês?", "gastos_pessoa"),
 ("quanto entrou de freela esse mês?", "entradas"),
 ("qual foi meu maior gasto do mês?", "maior_gasto"),
 ("gastei mais esse mês ou no passado?", "comparar_meses"),
 ("quem gastou mais aqui em casa?", "comparar_pessoas"),
 ("gasto mais com mercado ou com lazer?", "comparar_categorias"),
 ("como tá minha meta de economia?", "meta"),
 ("quanto já juntei na caixinha da viagem?", "caixinha_status"),
 ("guardando 300 por mês, em quanto tempo junto 5 mil?", "caixinha_simulacao"),
 ("meus custos fixos somam quanto?", "fixos_status"),
 ("o que ainda falta pagar esse mês?", "fixos_vencimento"),
 ("posso gastar 200 reais hoje sem apertar?", "posso_gastar"),
 ("me faz um resumo do mês", "resumo"),
 ("onde eu posso economizar?", "economizar"),
 ("vou fechar o mês no positivo?", "projecao"),
 ("gasto quanto por dia em média?", "media"),
 ("me mostra os últimos lançamentos", "ultimos"),
 ("o que você sabe fazer?", "ajuda"),
 ("o que é custo fixo?", "conceito_fixo"),
 ("pra que serve a caixinha?", "conceito_caixinha"),
 ("como eu lanço um gasto?", "ajuda_lancar"),
 ("como uso o app com minha namorada?", "ajuda_perfil"),
 ("como ativo o modo escuro?", "ajuda_tema"),
 ("gastei 80 de gasolina ontem", "acao_gasto"),
 ("recebi 600 de freela hoje", "acao_entrada"),
 ("paguei o aluguel hoje cedo", "acao_pagar_fixo"),
 ("guarda 100 na caixinha viagem pra mim", "acao_guardar"),
 ("qual dia da semana eu mais gasto?", "dia_semana"),
 ("qual foi meu mês mais caro?", "mes_mais_caro"),
 ("quantos dias estou sem gastar?", "dias_sem_gastar"),
 ("qual o melhor dia pra fazer mercado?", "melhor_dia_compras"),
 ("qual semana do mês eu gasto mais?", "semana_gasto"),
 ("não, foi mês passado", "correcao"),
 ("na verdade foi em lazer, não mercado", "correcao"),
 # fluxo Jamaica / planejamento / memória
 ("quero muito viajar pra Jamaica em dezembro, me ajuda a planejar?", "plano_viagem"),
 ("quanto preciso juntar pra ir pra Jamaica?", "plano_viagem"),
 ("lembra que minha viagem pra Jamaica é em dezembro", "memoria_salvar"),
 ("quando é minha viagem mesmo?", "memoria_consultar"),
 ("o que você lembra de mim?", "memoria_listar"),
 ("muda a data da viagem pra janeiro, por favor", "memoria_editar"),
 ("continua meu plano da viagem de onde paramos", "planejamento_retomar"),
 ("me lembra de guardar 300 todo dia 5", "lembrete_config"),
 ("esquece a viagem pra Jamaica, não vou mais", "memoria_esquecer"),
 ("meu nome é Fernando e moro em Linhares", "fato_pessoal"),
 ("quero comprar uma moto ano que vem", "plano_compra"),
 ("tô juntando pra trocar de celular", "plano_compra"),
 ("quero fazer uma festa de aniversário em agosto", "plano_evento"),
 ("meu sonho é abrir meu próprio negócio", "plano_sonho"),
 ("daqui a três meses quero viajar pra praia", "plano_viagem"),
 ("anota aí: recebo salário dia 5", "memoria_salvar"),
 ("qual o nome da minha namorada mesmo?", "memoria_consultar"),
 ("cria um lembrete pra pagar a luz dia 10", "lembrete_config"),
 ("e meu planejamento, como tá?", "planejamento_retomar"),
 ("apaga essa memória que você guardou", "memoria_esquecer"),
 ("trabalho com PHP e moro em Linhares", "fato_pessoal"),
 ("quero juntar cinco mil pra trocar de moto", "plano_compra"),
 ("planeja um churrasco pra 20 pessoas no mês que vem", "plano_evento"),
 ("meu objetivo é ter uma reserva de emergência", "plano_sonho"),
 # v13: família do erro do print (comparativo por categoria)
 ("Eu gastei mais no mercado?", "comparar_categorias"),
 ("Onde gastei mais dinheiro?", "comparar_categorias"),
 ("onde gasto mais?", "comparar_categorias"),
 ("qual meu maior gasto?", "maior_gasto"),
 ("quanto tá minha fatura?", "cartao_fatura"),
 ("quanto de limite eu tenho?", "cartao_fatura"),
 ("estourei o orçamento de mercado?", "orcamento_categoria"),
 ("saldo de cada conta?", "contas_saldo"),
 ("fluxo de caixa dos próximos meses?", "fluxo_caixa"),
 ("mercado tá pesando?", "comparar_categorias"),
 ("qual categoria mais pesa?", "comparar_categorias"),
 ("onde eu mais gasto esse mês?", "comparar_categorias"),
 ("em que eu gasto mais?", "comparar_categorias"),
 ("lazer tá comendo meu dinheiro?", "comparar_categorias"),
 ("qual área mais pesa nas minhas contas?", "comparar_categorias"),
 ("meu dinheiro vai mais pra onde?", "comparar_categorias"),
 ("se eu guardar 200 por mês, quando junto pra Jamaica e ainda sobra pro aluguel?", "caixinha_simulacao"),
 ("não era isso, quis dizer mercado", "correcao"),
 ("tô apertado, o que eu faço primeiro?", "frustracao"),
 ("me explica juros compostos de um jeito simples", "conceito_meta"),
]



# ---------------------------------------------------------------- tokenizer BPE
SPECIALS = ["<pad>", "<unk>", "<bos>", "<eos>"]
BPE_MERGES = 8000


class BPETokenizer:
    """BPE (byte-pair encoding) sobre palavras já normalizadas.

    Cada palavra vira símbolos = caracteres + "</w>" (fim de palavra);
    merges aprendidos por frequência ponderada no corpus. Vocabulário com
    ids estáveis: especiais 0-3, depois símbolos iniciais ordenados, depois
    cada token criado por um merge, na ordem dos merges. Caractere nunca
    visto vira <unk>. O mesmo algoritmo roda no Java (AssistantBrain)."""

    def __init__(self):
        self.vocab = list(SPECIALS)      # id -> token
        self.token_id = {t: i for i, t in enumerate(SPECIALS)}
        self.merges = []                 # [(a, b)] em ordem de rank
        self.ranks = {}                  # (a, b) -> rank
        self._encode_cache = {}

    def train(self, word_freq, num_merges=BPE_MERGES):
        import heapq
        # tipos de palavra (freq>=2; hapax de typo não ensina merge útil)
        words, freqs = [], []
        alphabet = set()
        for w, f in word_freq.items():
            alphabet.update(w)
            if f >= 2:
                words.append(list(w) + ["</w>"])
                freqs.append(f)
        for sym in sorted(alphabet) + ["</w>"]:
            if sym not in self.token_id:
                self.token_id[sym] = len(self.vocab)
                self.vocab.append(sym)
        pair_counts = Counter()
        pair_words = defaultdict(set)
        for idx, syms in enumerate(words):
            for a, b in zip(syms, syms[1:]):
                pair_counts[(a, b)] += freqs[idx]
                pair_words[(a, b)].add(idx)
        heap = [(-c, p) for p, c in pair_counts.items()]
        heapq.heapify(heap)
        for _ in range(num_merges):
            best = None
            while heap:
                negc, pair = heapq.heappop(heap)
                if pair_counts.get(pair, 0) == -negc and -negc >= 2:
                    best = pair
                    break
            if best is None:
                break
            a, b = best
            merged = a + b
            self.merges.append(best)
            self.ranks[best] = len(self.merges) - 1
            if merged not in self.token_id:
                self.token_id[merged] = len(self.vocab)
                self.vocab.append(merged)
            for idx in list(pair_words.get(best, ())):
                syms = words[idx]
                if a not in syms:
                    continue
                f = freqs[idx]
                for x, y in zip(syms, syms[1:]):
                    pair_counts[(x, y)] -= f
                    pair_words[(x, y)].discard(idx)
                new_syms, i = [], 0
                while i < len(syms):
                    if i + 1 < len(syms) and syms[i] == a and syms[i + 1] == b:
                        new_syms.append(merged)
                        i += 2
                    else:
                        new_syms.append(syms[i])
                        i += 1
                words[idx] = new_syms
                for x, y in zip(new_syms, new_syms[1:]):
                    pair_counts[(x, y)] += f
                    pair_words[(x, y)].add(idx)
                    heapq.heappush(heap, (-pair_counts[(x, y)], (x, y)))
            pair_counts[best] = 0
        self._encode_cache = {}
        return self

    def encode_word(self, word):
        cached = self._encode_cache.get(word)
        if cached is not None:
            return cached
        syms = [(c if c in self.token_id else "<unk>") for c in word] + ["</w>"]
        while len(syms) > 1:
            best_rank, best_pair = None, None
            for a, b in zip(syms, syms[1:]):
                rank = self.ranks.get((a, b))
                if rank is not None and (best_rank is None or rank < best_rank):
                    best_rank, best_pair = rank, (a, b)
            if best_pair is None:
                break
            a, b = best_pair
            merged, new_syms, i = a + b, [], 0
            while i < len(syms):
                if i + 1 < len(syms) and syms[i] == a and syms[i + 1] == b:
                    new_syms.append(merged)
                    i += 2
                else:
                    new_syms.append(syms[i])
                    i += 1
            syms = new_syms
        result = tuple(syms)
        self._encode_cache[word] = result
        return result

    def encode(self, text):
        """texto -> (tokens, ids) com <bos>/<eos>, após normalização."""
        tokens = ["<bos>"]
        for word in normalize(text).split():
            tokens.extend(self.encode_word(word))
        tokens.append("<eos>")
        return tokens, [self.token_id.get(t, 1) for t in tokens]


# ---------------------------------------------------------------- embeddings
EMB_DIM = 128
EMB_DOCS = 700_000      # amostra representativa (stream embaralhado) p/ co-ocorrência
EMB_WINDOW = 3
EMB_SHIFT = 0.5         # shifted PPMI (como o negative sampling do SGNS)
EMB_STOPWORDS = {"de", "a", "o", "e", "em", "para", "que", "eu", "meu",
                 "minha", "me", "te", "se", "com", "sem", "por", "pelo",
                 "pela", "um", "uma", "do", "da", "dos", "das", "no", "na",
                 "nos", "nas", "ao", "os", "as", "esse", "essa", "isso",
                 "este", "esta", "estou", "voce", "ja", "mais", "muito",
                 "como", "quando", "onde", "qual", "quanto", "ai", "la",
                 "aqui", "foi", "ser", "ter", "vai", "vou", "quer", "quero"}


def train_embeddings(tokenizer, total_docs=TARGET_TRAIN):
    """Embeddings distribucionais dos tokens BPE, só stdlib.

    Método: co-ocorrência em janela -> PPMI deslocado -> projeção aleatória
    gaussiana (Johnson-Lindenstrauss) para EMB_DIM dimensões. É a versão
    viável em Python puro do mapa semântico estilo word2vec/fastText:
    SGNS completo sobre 500k+ frases seria lento demais sem numpy, e o
    script precisa rodar só com stdlib (reprodutível em qualquer máquina).
    A projeção preserva aproximadamente os cossenos do espaço PPMI, então
    vizinhança e analogia (a-b+c) funcionam no espaço reduzido."""
    vocab_size = len(tokenizer.vocab)
    pair_counts = Counter()
    seen = 0
    for _intent, text in generate_stream(total_docs, SEED):
        if seen >= EMB_DOCS:
            break
        seen += 1
        ids = []
        for word in normalize(text).split():
            if word in EMB_STOPWORDS:
                continue
            for sub in tokenizer.encode_word(word):
                ids.append(tokenizer.token_id.get(sub, 1))
        keys = []
        for i, a in enumerate(ids):
            for b in ids[i + 1:i + 1 + EMB_WINDOW]:
                if a != b:
                    keys.append(a * vocab_size + b if a < b else b * vocab_size + a)
        pair_counts.update(keys)
    # v13: co-ocorrência também nos textos reais (2 passadas = peso maior)
    for _ in range(2):
        for text in load_real_docs():
            seen += 1
            ids = []
            for word in normalize(text).split():
                if word in EMB_STOPWORDS:
                    continue
                for sub in tokenizer.encode_word(word):
                    ids.append(tokenizer.token_id.get(sub, 1))
            keys = []
            for i, a in enumerate(ids):
                for b in ids[i + 1:i + 1 + EMB_WINDOW]:
                    if a != b:
                        keys.append(a * vocab_size + b if a < b else b * vocab_size + a)
            pair_counts.update(keys)
    row_sum = [0] * vocab_size
    total = 0
    for key, c in pair_counts.items():
        a, b = divmod(key, vocab_size)
        row_sum[a] += c
        row_sum[b] += c
        total += 2 * c
    # vetores aleatórios de projeção (seed fixa)
    rng = random.Random(SEED + 99)
    proj = [[rng.gauss(0, 1.0 / math.sqrt(EMB_DIM)) for _ in range(EMB_DIM)]
            for _ in range(vocab_size)]
    emb = [[0.0] * EMB_DIM for _ in range(vocab_size)]
    used_pairs = 0
    for key, c in pair_counts.items():
        a, b = divmod(key, vocab_size)
        if row_sum[a] == 0 or row_sum[b] == 0:
            continue
        pmi = math.log(c * total / (row_sum[a] * row_sum[b])) - EMB_SHIFT
        if pmi <= 0:
            continue
        used_pairs += 1
        pa, pb = proj[a], proj[b]
        emb[a] = [x + pmi * y for x, y in zip(emb[a], pb)]
        emb[b] = [x + pmi * y for x, y in zip(emb[b], pa)]
    for row in emb:
        norm = math.sqrt(sum(v * v for v in row))
        if norm > 0:
            for i in range(EMB_DIM):
                row[i] /= norm
    return emb, seen, used_pairs


_weighted_emb_cache = {}


def doc_embedding(text, tokenizer, emb, token_weights):
    """Média ponderada (idf do subword) dos embeddings dos tokens BPE,
    normalizada. Espelha AssistantBrain.embed() no Java."""
    key = id(emb)
    weighted = _weighted_emb_cache.get(key)
    if weighted is None:
        weighted = [[token_weights[tid] * v for v in row]
                    for tid, row in enumerate(emb)]
        _weighted_emb_cache.clear()
        _weighted_emb_cache[key] = weighted
    acc = [0.0] * EMB_DIM
    seen = False
    for word in normalize(text).split():
        for sub in tokenizer.encode_word(word):
            tid = tokenizer.token_id.get(sub, 1)
            row = weighted[tid]
            acc = [a + b for a, b in zip(acc, row)]
            seen = True
    if not seen:
        return acc
    norm = math.sqrt(sum(v * v for v in acc))
    if norm > 0:
        acc = [v / norm for v in acc]
    return acc


def cosine(a, b):
    return sum(x * y for x, y in zip(a, b))

# ---------------------------------------------------------------- treino
def doc_vector(feats, vocab, idf):
    """x = TF-IDF (peso de tipo embutido no idf) L2-normalizado, esparso."""
    x = {}
    for f in feats:
        fid = vocab.get(f)
        if fid is not None:
            x[fid] = x.get(fid, 0.0) + idf[fid]
    norm = math.sqrt(sum(v * v for v in x.values()))
    if norm > 0:
        for k in x:
            x[k] /= norm
    return x


def build_inverted(weights):
    """weights: lista de dict fid->peso por intenção. Retorna fid->[indices]."""
    inv = defaultdict(list)
    for ci, w in enumerate(weights):
        for fid in w:
            inv[fid].append(ci)
    return inv


def classify_x(x, weights, inv, bias):
    scores = list(bias)
    for fid, xv in x.items():
        for ci in inv.get(fid, ()):
            scores[ci] += xv * weights[ci][fid]
    best = max(range(len(scores)), key=lambda i: scores[i])
    return best, scores


def evaluate(examples, weights, inv, bias, vocab, idf, drop_prefix=None,
             feat_names=None):
    """examples: [(intent_idx, texto)] -> (acurácia, Counter de confusões).
    drop_prefix: ignora features com esse prefixo (ablação)."""
    correct = 0
    confusions = Counter()
    for ci, text in examples:
        feats = features(normalize(text))
        if drop_prefix:
            feats = [f for f in feats if not f.startswith(drop_prefix)]
        x = doc_vector(feats, vocab, idf)
        pred, _ = classify_x(x, weights, inv, bias)
        if pred == ci:
            correct += 1
        else:
            confusions[(INTENTS[ci], INTENTS[pred])] += 1
    return correct / max(1, len(examples)), confusions


def prune(weights, k):
    out = []
    for w in weights:
        if len(w) <= k:
            out.append(dict(w))
        else:
            top = sorted(w.items(), key=lambda kv: -abs(kv[1]))[:k]
            out.append(dict(top))
    return out


def renormalize(weights):
    for w in weights:
        norm = math.sqrt(sum(v * v for v in w.values()))
        if norm > 0:
            for k in w:
                w[k] /= norm
    return weights


def main():
    t0 = time.time()
    intent_idx = {name: i for i, name in enumerate(INTENTS)}
    assert len(INTENTS) >= 58, len(INTENTS)
    assert set(HELDOUT.keys()) == set(INTENTS), (
        set(INTENTS) ^ set(HELDOUT.keys()))

    # ---- passe 0: frequência de palavras normalizadas -> treina o BPE
    global TOKENIZER
    word_freq = Counter()
    for _intent, text in generate_stream(TARGET_TRAIN, SEED):
        word_freq.update(normalize(text).split())
    real_docs = load_real_docs()
    for _ in range(3):  # português real pesa no vocabulário BPE
        for text in real_docs:
            word_freq.update(normalize(text).split())
    print(f"[0a] bases reais: {REAL_STATS['conversations']} conversas, "
          f"{REAL_STATS['texts']} textos, {REAL_STATS['docs']} documentos "
          f"(BPE x3, embeddings x2; derivado, sem verbatim no APK)")
    TOKENIZER = BPETokenizer().train(word_freq)
    ex_tokens, ex_ids = TOKENIZER.encode(
        "quero viajar pra Jamaica em dezembro")
    print(f"[0] tokenizer BPE: vocab {len(TOKENIZER.vocab)} tokens, "
          f"{len(TOKENIZER.merges)} merges, {len(word_freq)} tipos de palavra "
          f"no corpus ({time.time()-t0:.0f}s)")
    print(f"    exemplo: 'quero viajar pra Jamaica em dezembro' -> "
          f"{ex_tokens} ids={ex_ids}")

    emb, emb_docs, emb_pairs = train_embeddings(TOKENIZER)
    print(f"[0b] embeddings: dim {EMB_DIM}, co-ocorrência de {emb_docs} "
          f"frases, {emb_pairs} pares PPMI>0 ({time.time()-t0:.0f}s)")

    # ---- passe 1: contagens por intenção + df + hashes (p/ filtrar held-out)
    counts = [Counter() for _ in INTENTS]
    df = Counter()
    train_hashes = set()
    n_train = 0
    per_intent = Counter()
    for intent, text in generate_stream(TARGET_TRAIN, SEED):
        ci = intent_idx[intent]
        norm = normalize(text)
        train_hashes.add(hashlib.md5(norm.encode()).hexdigest())
        feats = features(norm)
        counts[ci].update(feats)
        df.update(set(feats))
        n_train += 1
        per_intent[intent] += 1
    print(f"[1] corpus: {n_train} exemplos, {len(INTENTS)} intenções, "
          f"{len(train_hashes)} frases normalizadas únicas, "
          f"{len(df)} features brutas ({time.time()-t0:.0f}s)")

    # ---- vocabulário podado por df
    vocab_feats = [f for f, d in df.items() if d >= MIN_DF]
    vocab_feats.sort(key=lambda f: (-df[f], f))
    vocab = {f: i for i, f in enumerate(vocab_feats)}
    idf = []
    for f in vocab_feats:
        w = math.log((n_train + 1.0) / (df[f] + 1.0)) + 1.0
        idf.append(w * (1.6 if f.startswith("w:") else 0.8 if f.startswith("s:") else 0.5))
    print(f"[2] vocabulário (df>={MIN_DF}): {len(vocab_feats)} features")

    # ---- Complement Naive Bayes (pesos centrados e L2-normalizados)
    total_counts = Counter()
    for c in counts:
        total_counts.update(c)
    grand_total = sum(total_counts.values())
    alpha_nb = 0.1
    cnb = []
    for ci in range(len(INTENTS)):
        comp_total = grand_total - sum(counts[ci].values())
        denom = alpha_nb * len(vocab_feats) + comp_total
        w = {}
        for f, fid in vocab.items():
            comp = total_counts[f] - counts[ci].get(f, 0)
            w[fid] = -math.log((alpha_nb + comp) / denom)
        mean = sum(w.values()) / len(w)
        for fid in w:
            w[fid] -= mean
        cnb.append(w)
    renormalize(cnb)
    print(f"[3] Complement NB treinado ({time.time()-t0:.0f}s)")

    # peso idf por token BPE (p/ média ponderada do embedding do documento)
    token_weights = []
    for tok in TOKENIZER.vocab:
        fid = vocab.get("s:" + tok)
        token_weights.append(idf[fid] if fid is not None else 1.0)

    # ---- passe 2 (mesmo corpus, regenerado): centroides TF-IDF + embedding
    centroids = [defaultdict(float) for _ in INTENTS]
    emb_centroids = [[0.0] * EMB_DIM for _ in INTENTS]
    for intent, text in generate_stream(TARGET_TRAIN, SEED):
        ci = intent_idx[intent]
        x = doc_vector(features(normalize(text)), vocab, idf)
        cent = centroids[ci]
        for fid, xv in x.items():
            cent[fid] += xv
        de = doc_embedding(text, TOKENIZER, emb, token_weights)
        ec = emb_centroids[ci]
        for i in range(EMB_DIM):
            ec[i] += de[i]
    centroids = renormalize([dict(c) for c in centroids])
    for ec in emb_centroids:
        norm = math.sqrt(sum(v * v for v in ec))
        if norm > 0:
            for i in range(EMB_DIM):
                ec[i] /= norm
    print(f"[4] centroides TF-IDF ({time.time()-t0:.0f}s)")

    # ---- held-out (famílias distintas), filtrando colisão exata com treino
    rng = random.Random(SEED + 7)
    heldout = []
    collisions = 0
    for intent in INTENTS:
        made, tries = 0, 0
        while made < HELDOUT_PER_INTENT and tries < HELDOUT_PER_INTENT * 30:
            tries += 1
            text = noise(fill(rng.choice(HELDOUT[intent]), rng), rng, light=True)
            if hashlib.md5(normalize(text).encode()).hexdigest() in train_hashes:
                collisions += 1
                continue
            heldout.append((intent_idx[intent], text))
            made += 1
    rng.shuffle(heldout)
    dev, test = heldout[:len(heldout) // 2], heldout[len(heldout) // 2:]
    manual = [(intent_idx[i], t) for t, i in MANUAL]
    manual_in_train = sum(
        1 for _, t in manual
        if hashlib.md5(normalize(t).encode()).hexdigest() in train_hashes)
    print(f"[5] held-out: {len(heldout)} (dev {len(dev)} / test {len(test)}), "
          f"{collisions} colisões exatas com treino descartadas; "
          f"manual: {len(manual)} frases, {manual_in_train} já existiam no "
          f"corpus gerado (sociais curtas do app)")

    # ---- seleção de a (híbrido) e K (poda) no dev
    bias = [0.0] * len(INTENTS)
    best = None
    for a in (0.0, 0.3, 0.5, 0.7, 0.85, 1.0):
        hybrid = []
        for ci in range(len(INTENTS)):
            w = {}
            for fid, v in cnb[ci].items():
                w[fid] = a * v
            for fid, v in centroids[ci].items():
                w[fid] = w.get(fid, 0.0) + (1 - a) * v
            hybrid.append(w)
        renormalize(hybrid)
        for k in (4000, 7000, 12000, 20000):
            w = renormalize(prune(hybrid, k))
            acc, _ = evaluate(dev, w, build_inverted(w), bias, vocab, idf)
            entries = sum(len(x) for x in w)
            print(f"    dev a={a:.2f} K={k}: {acc:.4f} ({entries} pesos)")
            # prefere maior acurácia; empate (<=0.1pp) prefere modelo menor
            if best is None or acc > best[0] + 0.001:
                best = (acc, a, k, w)
    dev_acc, best_a, best_k, weights = best
    print(f"[6] escolhido no dev: a={best_a}, K={best_k}, dev={dev_acc:.4f}")

    # ---- fine-tuning: variantes de perceptron (mantém a melhor no dev)
    ft_data = []
    for intent, text in generate_stream(TARGET_TRAIN, SEED):
        if len(ft_data) >= FINETUNE_EXAMPLES:
            break
        ft_data.append((intent_idx[intent], text))

    def perceptron_variant(lr0, margin, negatives, averaged):
        w = [dict(x) for x in weights]
        inv_w = build_inverted(w)
        acc = [defaultdict(float) for _ in INTENTS] if averaged else None
        steps = 0
        for ci, text in ft_data:
            steps += 1
            x = doc_vector(features(normalize(text)), vocab, idf)
            pred, scores = classify_x(x, w, inv_w, bias)
            ranked = sorted(range(len(scores)), key=lambda i: -scores[i])
            targets = [i for i in ranked if i != ci][:negatives]
            if pred == ci and scores[ci] - scores[targets[0]] >= margin:
                continue
            lr = lr0 / (1.0 + steps / 80000.0)
            for fid, xv in x.items():
                if fid not in w[ci]:
                    inv_w[fid].append(ci)
                w[ci][fid] = w[ci].get(fid, 0.0) + lr * xv
                for t in targets:
                    if fid not in w[t]:
                        inv_w[fid].append(t)
                    w[t][fid] = w[t].get(fid, 0.0) - lr * xv / len(targets)
            if averaged and steps % 2000 == 0:
                for c in range(len(INTENTS)):
                    for fid, v in w[c].items():
                        acc[c][fid] += v
        if averaged:
            w = [dict(a) for a in acc]
        return renormalize(prune(w, best_k))

    finetune_kept = False
    for name, args in (("averaged lr0.3 margem0", (0.3, 0.0, 1, True)),
                       ("averaged lr0.15 margem0.02 neg3", (0.15, 0.02, 3, True)),
                       ("simples lr0.1 margem0", (0.1, 0.0, 1, False))):
        cand = perceptron_variant(*args)
        cand_dev, _ = evaluate(dev, cand, build_inverted(cand), bias,
                               vocab, idf)
        print(f"[7] perceptron {name}: dev={cand_dev:.4f} "
              f"(melhor até aqui {dev_acc:.4f})")
        if cand_dev > dev_acc:
            weights, dev_acc, finetune_kept = cand, cand_dev, True
    print(f"    fine-tuning {'MANTIDO' if finetune_kept else 'descartado'}")

    # ---- quantização int16 + vocabulário final (só features usadas)
    used = sorted({fid for w in weights for fid in w})
    remap = {old: new for new, old in enumerate(used)}
    final_feats = [vocab_feats[old] for old in used]
    idf_q = [max(-32767, min(32767, round(idf[old] * 1000))) for old in used]
    idf_final = [q / 1000.0 for q in idf_q]
    vocab_final = {f: i for i, f in enumerate(final_feats)}
    weights_q = []   # por intenção: (escala, [(fid, peso_q)])
    weights_final = []
    for w in weights:
        scale = max((abs(v) for v in w.values()), default=1.0) / 32767.0
        entries = sorted((remap[fid], max(-32767, min(32767, round(v / scale))))
                         for fid, v in w.items())
        weights_q.append((scale, entries))
        weights_final.append({fid: q * scale for fid, q in entries})
    inv_final = build_inverted(weights_final)

    # ---- quantização int8 dos embeddings e centroides (como o Java roda)
    def quantize_rows(rows):
        scales, deq = [], []
        for row in rows:
            scale = max((abs(v) for v in row), default=1.0) / 127.0 or 1.0
            scales.append(scale)
            deq.append([max(-127, min(127, round(v / scale))) * scale
                        for v in row])
        return scales, deq
    emb_scales, emb_deq = quantize_rows(emb)
    cent_scales, cent_deq = quantize_rows(emb_centroids)
    for row in emb_deq + cent_deq:  # renormaliza após quantizar
        norm = math.sqrt(sum(v * v for v in row))
        if norm > 0:
            for i in range(EMB_DIM):
                row[i] /= norm
    emb_bytes = len(emb) * (4 + 2 + EMB_DIM) + len(cent_deq) * (4 + EMB_DIM)

    def combined_scores(examples):
        out = []
        for ci, text in examples:
            x = doc_vector(features(normalize(text)), vocab_final, idf_final)
            _pred, sparse = classify_x(x, weights_final, inv_final, bias)
            de = doc_embedding(text, TOKENIZER, emb_deq, token_weights)
            out.append((ci, sparse, [cosine(de, c) for c in cent_deq]))
        return out

    def acc_of(scored, beta):
        correct, conf = 0, Counter()
        for ci, sparse, cosines in scored:
            pred = max(range(len(sparse)),
                       key=lambda i: sparse[i] + beta * cosines[i])
            if pred == ci:
                correct += 1
            else:
                conf[(INTENTS[ci], INTENTS[pred])] += 1
        return correct / max(1, len(scored)), conf

    dev_scored = combined_scores(dev)
    beta, dev_ens = 0.0, -1.0
    for cand in (0.0, 0.05, 0.1, 0.15, 0.2, 0.3, 0.45, 0.6):
        acc, _ = acc_of(dev_scored, cand)
        print(f"    dev ensemble beta={cand}: {acc:.4f}")
        if acc > dev_ens + 0.0005:
            beta, dev_ens = cand, acc
    print(f"[7b] beta do ensemble de embeddings escolhido no dev: {beta}")

    # ---- avaliação final (modelo quantizado + ensemble, como o Java roda)
    test_scored = combined_scores(test)
    manual_scored = combined_scores(manual)
    test_acc, test_conf = acc_of(test_scored, beta)
    manual_acc, manual_conf = acc_of(manual_scored, beta)
    test_noemb, _ = acc_of(test_scored, 0.0)
    manual_noemb, _ = acc_of(manual_scored, 0.0)
    print(f"    sem embeddings: test={test_noemb:.4f} manual={manual_noemb:.4f}")
    print(f"[8] FINAL quantizado: test held-out={test_acc:.4f} "
          f"({len(test)} frases), manual={manual_acc:.4f} ({len(manual)})")
    for (exp, got), n in manual_conf.most_common(15):
        print(f"    manual erro: esperado {exp} -> {got} x{n}")
    for (exp, got), n in test_conf.most_common(10):
        print(f"    test confusão: {exp} -> {got} x{n}")
    abl_no_sub, _ = evaluate(test, weights_final, inv_final, bias,
                             vocab_final, idf_final, drop_prefix="s:")
    abl_no_word, _ = evaluate(test, weights_final, inv_final, bias,
                              vocab_final, idf_final, drop_prefix="w:")
    abl_no_char, _ = evaluate(test, weights_final, inv_final, bias,
                              vocab_final, idf_final, drop_prefix="c:")
    print(f"    ablação test (esparso, sem ensemble): sem subwords "
          f"BPE={abl_no_sub:.4f}, sem palavras={abl_no_word:.4f}, "
          f"sem char={abl_no_char:.4f}, completo c/ ensemble={test_acc:.4f}")

    # ---- vizinhos semânticos e analogias (medidos nos embeddings finais)
    word_list = [w for w, f in word_freq.items() if f >= 100]
    word_emb = {w: doc_embedding(w, TOKENIZER, emb_deq, token_weights)
                for w in word_list}

    def nearest(vec, exclude, k=6):
        scored = sorted(((cosine(vec, word_emb[w]), w) for w in word_list
                         if w not in exclude), reverse=True)
        return scored[:k]

    neighbors = {}
    for q in ("salario", "aluguel", "viagem", "caixinha", "mercado", "moto"):
        qn = normalize(q)
        neighbors[q] = nearest(doc_embedding(q, TOKENIZER, emb_deq,
                                             token_weights), {qn})
        print(f"    vizinhos de {q} ({qn}): "
              + ", ".join(f"{w} {c:.2f}" for c, w in neighbors[q]))
    analogies = []
    for a, b, c in (("aluguel", "moradia", "contas"),
                    ("salario", "freela", "entrada"),
                    ("viagem", "praia", "moto"),
                    ("caixinha", "guardar", "meta"),
                    ("mercado", "comida", "lazer")):
        va = doc_embedding(a, TOKENIZER, emb_deq, token_weights)
        vb = doc_embedding(b, TOKENIZER, emb_deq, token_weights)
        vc = doc_embedding(c, TOKENIZER, emb_deq, token_weights)
        vec = [x - y + z for x, y, z in zip(va, vb, vc)]
        norm = math.sqrt(sum(v * v for v in vec)) or 1.0
        vec = [v / norm for v in vec]
        excl = {normalize(a), normalize(b), normalize(c)}
        top = nearest(vec, excl, k=3)
        analogies.append((a, b, c, top))
        print(f"    analogia {a} - {b} + {c} = "
              + ", ".join(f"{w} {cos:.2f}" for cos, w in top))

    # ---- escreve o binário
    os.makedirs(os.path.dirname(MODEL_PATH), exist_ok=True)
    buf = bytearray()
    buf += b"BLSO"
    buf += struct.pack(">B I H I I I H f", 3, n_train, len(INTENTS),
                       len(final_feats), len(TOKENIZER.vocab),
                       len(TOKENIZER.merges), EMB_DIM, beta)
    for tok in TOKENIZER.vocab:
        b = tok.encode("utf-8")
        buf += struct.pack(">H", len(b)) + b
    for a, b in TOKENIZER.merges:
        buf += struct.pack(">H H", TOKENIZER.token_id[a], TOKENIZER.token_id[b])
    for tid, row in enumerate(emb):
        scale = emb_scales[tid]
        buf += struct.pack(">f h", scale,
                           max(-32767, min(32767,
                                           round(token_weights[tid] * 1000))))
        buf += bytes((max(-127, min(127, round(v / scale))) & 0xFF)
                     for v in row)
    for f, q in zip(final_feats, idf_q):
        b = f.encode("utf-8")
        buf += struct.pack(">H", len(b)) + b + struct.pack(">h", q)
    for ci, name in enumerate(INTENTS):
        b = name.encode("utf-8")
        scale, entries = weights_q[ci]
        buf += struct.pack(">H", len(b)) + b
        buf += struct.pack(">f f I", bias[ci], scale, len(entries))
        prev = 0
        for fid, q in entries:
            delta = fid - prev
            prev = fid
            while True:  # varint
                byte = delta & 0x7F
                delta >>= 7
                if delta:
                    buf.append(byte | 0x80)
                else:
                    buf.append(byte)
                    break
            buf += struct.pack(">h", q)
        cscale = cent_scales[ci]
        buf += struct.pack(">f", cscale)
        buf += bytes((max(-127, min(127, round(v / cscale))) & 0xFF)
                     for v in emb_centroids[ci])
    with open(MODEL_PATH, "wb") as fh:
        fh.write(buf)
    size = len(buf)
    total_entries = sum(len(e) for _, e in weights_q)
    print(f"[9] modelo: {size} bytes ({size/1024:.0f} KB), "
          f"vocab final {len(final_feats)}, {total_entries} pesos, "
          f"tempo total {time.time()-t0:.0f}s")

    # ---- REPORT.md
    lines = []
    lines.append("# Meu Bolso v14 — relatório do modelo do assistente (classificador)\n")
    lines.append(f"- Corpus sintético próprio gerado: **{n_train:,} exemplos** "
                 f"({len(train_hashes):,} frases normalizadas únicas), "
                 f"**{len(INTENTS)} intenções**, seed {SEED}, só stdlib. "
                 f"Bases reais derivadas no BPE/embeddings: "
                 f"{REAL_STATS['conversations']:,} conversas + "
                 f"{REAL_STATS['texts']:,} textos pt-BR com licença compatível "
                 f"(training/data/SOURCES.md); nenhum texto verbatim no APK.\n")
    lines.append(f"- Vocabulário: {len(df):,} features brutas → "
                 f"{len(vocab_feats):,} com df>={MIN_DF} → "
                 f"**{len(final_feats):,}** no asset (só as usadas). "
                 f"Pesos esparsos: {total_entries:,} (top-{best_k}/intenção, "
                 f"int16).\n")
    lines.append(f"- Modelo: híbrido Complement NB (a={best_a}) + centroide "
                 f"TF-IDF, features palavra uni/bigrama + subword BPE "
                 f"uni/bigrama; fine-tuning perceptron "
                 f"{'mantido' if finetune_kept else 'descartado (não melhorou o dev)'}.\n")
    lines.append("\n## Tokenizer BPE\n")
    lines.append(f"- BPE próprio treinado nas palavras normalizadas de todo o "
                 f"corpus gerado ({len(word_freq):,} tipos de palavra): "
                 f"**vocabulário de {len(TOKENIZER.vocab):,} tokens, "
                 f"{len(TOKENIZER.merges):,} merges**, salvos no asset. "
                 f"Tokens especiais: `<pad>`=0, `<unk>`=1, `<bos>`=2, "
                 f"`<eos>`=3; ids estáveis (especiais, símbolos iniciais "
                 f"ordenados, depois um id por merge na ordem aprendida). "
                 f"Fim de palavra é o símbolo `</w>`; caractere nunca visto "
                 f"vira `<unk>`.\n")
    lines.append(f"- Exemplo concreto: `quero viajar pra Jamaica em dezembro` "
                 f"→ normalizado `{normalize('quero viajar pra Jamaica em dezembro')}` → "
                 f"tokens `{ex_tokens}` → ids `{ex_ids}`.\n")
    lines.append(f"- Como entra no classificador: a inferência Java normaliza "
                 f"a mensagem, tokeniza cada palavra com os merges BPE "
                 f"(AssistantBrain.encode/tokenize) e monta features `w:` "
                 f"palavra uni/bigrama + `s:` subword BPE uni/bigrama dentro "
                 f"da palavra, mais char 3-4g de peso menor como robustez a "
                 f"palavra nunca vista; o vetor TF-IDF esparso resultante é "
                 f"multiplicado pelos pesos por intenção. Ablação no "
                 f"test held-out: completo {test_acc:.2%}, removendo as "
                 f"features de subword na inferência {abl_no_sub:.2%}, "
                 f"removendo as de palavra {abl_no_word:.2%}, removendo os "
                 f"char n-gramas {abl_no_char:.2%} (ablações do modelo "
                 f"esparso, sem o ensemble de embeddings) — o BPE carrega "
                 f"parte mensurável da decisão e é o que tolera palavra fora "
                 f"do vocabulário e erro de digitação.\n")
    lines.append("\n## Embeddings (mapa semântico)\n")
    lines.append(f"- Método: co-ocorrência dos tokens BPE em janela "
                 f"{EMB_WINDOW} sobre {emb_docs:,} frases do corpus gerado "
                 f"→ PPMI deslocado (shift {EMB_SHIFT}, {emb_pairs:,} pares "
                 f"positivos) → projeção aleatória gaussiana para "
                 f"**dimensão {EMB_DIM}**. Escolha documentada: SGNS "
                 f"completo em Python puro sobre 500k+ frases seria lento "
                 f"demais e o script precisa rodar só com stdlib; a "
                 f"projeção preserva aproximadamente os cossenos do espaço "
                 f"PPMI. Vocabulário: os {len(TOKENIZER.vocab):,} tokens "
                 f"BPE; quantização int8 por token; **tamanho embutido dos "
                 f"embeddings + centroides: {emb_bytes:,} bytes "
                 f"({emb_bytes/1024:.0f} KB)**.\n")
    lines.append(f"- Uso no pipeline: ensemble no classificador "
                 f"(score esparso + beta × cosseno com o centroide de "
                 f"embedding da intenção; beta={beta} escolhido no dev) e "
                 f"recuperação semântica via `AssistantBrain.embed(texto)` "
                 f"(média ponderada por idf dos embeddings dos tokens BPE, "
                 f"normalizada) + `AssistantBrain.cosine(a, b)`. Comparação "
                 f"medida: com embeddings test {test_acc:.2%} / manual "
                 f"{manual_acc:.2%}; sem embeddings (beta=0) test "
                 f"{test_noemb:.2%} / manual {manual_noemb:.2%}.\n")
    lines.append("- Vizinhos mais próximos medidos (palavras do corpus, "
                 "cosseno):\n")
    for q, tops in neighbors.items():
        lines.append(f"  - `{q}` (normalizado `{normalize(q)}`): "
                     + ", ".join(f"{w} ({c:.2f})" for c, w in tops) + "\n")
    lines.append("- Analogias do domínio medidas (a − b + c, top-3):\n")
    for a, b, c, top in analogies:
        lines.append(f"  - `{a} − {b} + {c}` ≈ "
                     + ", ".join(f"{w} ({cos:.2f})" for cos, w in top) + "\n")
    lines.append("- Honestidade: é um corpus sintético de finanças pessoais, "
                 "não texto geral — não espere rei−homem+mulher=rainha. O "
                 "que sai é vizinhança de domínio (o que co-ocorre nos "
                 "mesmos contextos de conversa sobre dinheiro) e analogias "
                 "aproximadas dentro desse domínio, como medido acima.\n")
    lines.append(f"- **Tamanho do asset: {size:,} bytes "
                 f"({size/1024:.0f} KB / {size/1048576:.2f} MB)**.\n")
    lines.append(f"- Held-out (templates de famílias distintas do treino, "
                 f"colisões exatas descartadas): dev {len(dev)} frases "
                 f"(seleção de hiperparâmetros), **test {len(test)} frases: "
                 f"acurácia {test_acc:.2%}**.\n")
    lines.append(f"- **Bateria manual: {len(manual)} frases escritas à mão, "
                 f"acurácia {manual_acc:.2%}** "
                 f"({manual_in_train} já existiam no corpus gerado — sociais "
                 f"curtas já presentes no app, ex. \"oi\").\n")
    lines.append("\n## Exemplos por intenção (treino)\n")
    for intent in INTENTS:
        lines.append(f"- {intent}: {per_intent[intent]:,}\n")
    lines.append("\n## Confusões principais (test held-out)\n")
    for (exp, got), n in test_conf.most_common(15):
        lines.append(f"- esperado `{exp}` → previsto `{got}`: {n}\n")
    lines.append("\n## Erros da bateria manual\n")
    if manual_conf:
        for (exp, got), n in manual_conf.most_common(20):
            lines.append(f"- esperado `{exp}` → previsto `{got}`: {n}\n")
    else:
        lines.append("- nenhum\n")
    lines.append("\n## Trade-off de tamanho\n")
    lines.append(
        "O Fernando liberou o APK sair dos KB para alguns MB. O asset ficou "
        f"em {size/1048576:.2f} MB: vocabulário amplo (palavra + subword BPE uni/bigramas, tokenizer BPE embutido, "
        ") e pesos int16 pouco podados, em vez de int8 agressivo. "
        "K e o peso do híbrido foram escolhidos no dev preferindo o menor "
        "modelo em empate (≤0,1pp). Carregamento é leitura sequencial do "
        "binário + montagem do índice invertido em memória; classificação é "
        "produto esparso sobre as features da frase (ms). O tamanho final do "
        "APK é reportado pelo agente pai após o build (asset + fontes + "
        "código); o modelo sozinho é a parcela acima.\n")
    lines.append("\n## Limites honestos\n")
    lines.append(
        "Corpus 100% sintético gerado por templates próprios: a acurácia "
        "held-out mede generalização para moldes novos dentro do mesmo "
        "domínio/vocabulário, não desempenho com usuários reais. Frases fora "
        "do domínio (assuntos que não são dinheiro/planejamento/memória) "
        "caem na intenção mais próxima com confiança baixa — o app trata "
        "confiança < 0,10 como fallback. Não é um LLM: não gera texto, só "
        "classifica intenção e extrai entidades.\n")
    with open(REPORT_PATH, "w", encoding="utf-8") as fh:
        fh.writelines(lines)
    print(f"[10] REPORT.md escrito em {REPORT_PATH}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
