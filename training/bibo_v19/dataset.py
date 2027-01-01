#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Dataset unificado 270 intenções + fora de domínio (Bibo v19).

Fontes (sem dado pessoal, sem texto externo):
- 65 intenções históricas: moldes TRAIN de generate_and_train.py para
  treino; moldes HELDOUT (famílias distintas) só para dev/validação.
- 205 intenções da expansão: núcleos (rótulo+aliases) de
  expand_intents_v15.py combinados com moldes gramaticais novos desta
  etapa; moldes de treino e de dev são famílias disjuntas.
- Fora de domínio: tópicos genéricos escritos aqui, moldes disjuntos.

Diversidade é estrutural (moldes/sintaxe), não só troca de slot.
Deduplicação por forma normalizada leve; nenhum exemplo de dev entra
no treino (verificado por hash). Seeds fixas, reproduzível.
"""
import hashlib
import json
import os
import random
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import generate_and_train as g65          # noqa: E402
import expand_intents_v15 as g205         # noqa: E402
from normalize import light_normalize     # noqa: E402

SEED = 20270101
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data")

# Moldes gramaticais para os núcleos das 205. Famílias de treino e de
# dev são disjuntas de propósito: dev mede generalização de sintaxe.
FRAMES_TRAIN = [
    "{x}", "qual e {x}", "me mostra {x}", "quero saber {x}",
    "como esta {x}", "me fala {x}", "calcula {x}", "consulta {x}",
    "preciso ver {x}", "me passa {x}", "explica {x}",
    "{x} quanto da", "e {x}", "sobre {x} me conta",
    "queria entender {x}", "da pra ver {x}", "me diz ai {x}",
    "quanto fica {x}", "como anda {x}", "resumo de {x}",
    "me ajuda com {x}", "o que voce sabe sobre {x}",
]
FRAMES_DEV = [
    "pode me dizer {x}", "to querendo ver {x}", "fala ai {x}",
    "me conta {x}", "da uma olhada em {x}", "confere para mim {x}",
    "sabe me falar {x}", "mostra ai {x}", "como que ta {x}",
    "me atualiza sobre {x}", "bora ver {x}", "e ai como fica {x}",
]
OPENINGS = ["", "", "", "oi ", "e ai ", "bibo ", "oi bibo ", "entao ",
            "cara ", "mano ", "opa ", "salve ", "por favor ", "rapidinho "]
CLOSINGS = ["", "", "", " por favor", " pra mim", " ai", " viu", " ne",
            " rapidinho", " aqui", " mesmo", "?", " bibo"]
ABBREV_SWAP = [("voce", "vc"), ("para", "pra"), ("quanto", "qto"),
               ("hoje", "hj"), ("tambem", "tbm"), ("porque", "pq"),
               ("depois", "dps"), ("agora", "agr"), ("obrigado", "obg")]

OOD_TOPICS_TRAIN = [
    "receita de bolo de cenoura", "quem ganhou o jogo ontem",
    "previsao do tempo amanha", "capital da franca",
    "como faz arroz soltinho", "letra daquela musica famosa",
    "horario do onibus para a praia", "quem escreveu dom casmurro",
    "resultado da loteria", "como consertar um vazamento",
    "traducao de hello para portugues", "idade do presidente",
    "como plantar tomate", "sinopse do filme novo",
    "quantos habitantes tem o brasil", "como trocar o pneu do carro",
    "significado de sonhar com cobra", "horoscopo de hoje",
    "como fazer um curriculo", "distancia da terra ate a lua",
    "quem pintou a mona lisa", "como funciona um aviao",
    "receita de feijoada", "placar do campeonato",
    "como aprender violao", "nome do maior rio do mundo",
    "como tirar mancha de vinho", "data do carnaval",
    "como funciona a fotossintese", "telefone da pizzaria",
]
OOD_TOPICS_DEV = [
    "como faz pao de queijo", "quem venceu a corrida domingo",
    "vai chover no fim de semana", "capital do japao",
    "como temperar frango", "autor de memorias postumas",
    "horario do trem para a capital", "numero da mega sena",
    "como desentupir a pia", "traducao de obrigado para ingles",
    "como cuidar de orquidea", "resumo da novela de ontem",
    "populacao da china", "como calibrar pneu de bicicleta",
    "sonhar com dente caindo significa o que", "previsao para libra",
    "como montar uma estante", "distancia ate marte",
    "quem compôs o hino nacional", "como funciona um submarino",
]
OOD_FRAMES = ["{x}", "me fala {x}", "voce sabe {x}", "procura ai {x}",
              "como e {x}", "me conta {x}", "sabe {x}"]


def noise(text, rng, light=False):
    r = rng.random
    if r() < (0.15 if light else 0.35):
        text = rng.choice(OPENINGS) + text
    if r() < (0.12 if light else 0.30):
        text = text + rng.choice(CLOSINGS)
    if r() < 0.18:
        for a, b in ABBREV_SWAP:
            if r() < 0.5:
                text = re.sub(r"\b" + a + r"\b", b, text)
    if r() < (0.04 if light else 0.10):
        text = g65.typo(text, rng)
    if r() < 0.08:
        text = text.capitalize()
    return re.sub(r"\s+", " ", text).strip()


def gen_65(templates_by_intent, per_intent, rng, light=False):
    out = []
    for intent, templates in templates_by_intent.items():
        seen = set()
        tries = 0
        while len(seen) < per_intent and tries < per_intent * 40:
            tries += 1
            text = noise(g65.fill(rng.choice(templates), rng), rng, light)
            key = light_normalize(text)
            if key and key not in seen:
                seen.add(key)
                out.append((text, intent))
    return out


def gen_205(frames, per_intent, rng, light=False):
    out = []
    for name, handler, label, aliases, answer in g205.INTENTS:
        cores = [label] + [a for a in aliases.split("|") if a]
        seen = set()
        tries = 0
        while len(seen) < per_intent and tries < per_intent * 60:
            tries += 1
            text = rng.choice(frames).format(x=rng.choice(cores))
            text = noise(text, rng, light)
            key = light_normalize(text)
            if key and key not in seen:
                seen.add(key)
                out.append((text, name))
    return out


def gen_ood(topics, total, rng):
    out, seen = [], set()
    while len(out) < total:
        text = noise(rng.choice(OOD_FRAMES).format(x=rng.choice(topics)), rng)
        key = light_normalize(text)
        if key not in seen:
            seen.add(key)
            out.append((text, "__fora__"))
    return out


def build(per_train=650, per_dev=110):
    rng = random.Random(SEED)
    train = gen_65(g65.TRAIN, per_train, rng)
    train += gen_205(FRAMES_TRAIN, per_train, rng)
    train += gen_ood(OOD_TOPICS_TRAIN, 4000, rng)
    dev = gen_65(g65.HELDOUT, per_dev, rng, light=True)
    dev += gen_205(FRAMES_DEV, per_dev, rng, light=True)
    dev += gen_ood(OOD_TOPICS_DEV, 1200, rng)
    # vazamento zero: forma normalizada de dev nunca está no treino
    train_keys = {light_normalize(t) for t, _ in train}
    dev = [(t, y) for t, y in dev if light_normalize(t) not in train_keys]
    rng.shuffle(train)
    rng.shuffle(dev)
    labels = sorted({y for _, y in train} | {y for _, y in dev})
    return train, dev, labels


def main():
    os.makedirs(OUT, exist_ok=True)
    train, dev, labels = build()
    for name, rows in (("train", train), ("dev", dev)):
        path = os.path.join(OUT, name + ".tsv")
        with open(path, "w", encoding="utf-8") as f:
            for text, label in rows:
                f.write(label + "\t" + text.replace("\t", " ") + "\n")
        digest = hashlib.sha256(open(path, "rb").read()).hexdigest()
        print(name, len(rows), "sha256", digest)
    with open(os.path.join(OUT, "labels.json"), "w", encoding="utf-8") as f:
        json.dump(labels, f, ensure_ascii=False, indent=1)
    from collections import Counter
    print("labels", len(labels))
    print("train/intent min", min(Counter(y for _, y in train).values()),
          "max", max(Counter(y for _, y in train).values()))
    print("dev/intent min", min(Counter(y for _, y in dev).values()),
          "max", max(Counter(y for _, y in dev).values()))


if __name__ == "__main__":
    main()
