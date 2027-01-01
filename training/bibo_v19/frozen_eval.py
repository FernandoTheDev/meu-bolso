#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Avaliação final congelada (Bibo v19).

Gerada ANTES do treino, com moldes e transformações próprios, seed
própria e hash registrado em data/frozen.sha256. Não é usada para
treinar, calibrar nem decidir arquitetura: só é executada uma vez, no
fim, pelo evaluate.py --frozen. Se for consultada durante o
desenvolvimento, deve ser declarada contaminada e substituída.

Limite honesto: os moldes foram escritos pelo mesmo autor do sistema,
não por usuários reais. Mede generalização de sintaxe/ruído, não
português livre de rua.
"""
import hashlib
import os
import random
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import generate_and_train as g65          # noqa: E402
import expand_intents_v15 as g205         # noqa: E402
from normalize import light_normalize     # noqa: E402

SEED = 987654321
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data")

# Moldes exclusivos desta bateria (não aparecem em treino nem dev).
FRAMES_FROZEN = [
    "sera que voce consegue ver {x}", "me ajuda a enxergar {x}",
    "to curioso sobre {x}", "bora conferir {x} rapidinho",
    "e quanto a {x} hein", "me resume {x} ai vai",
    "queria uma ideia de {x}", "como fica a situacao de {x}",
    "me orienta sobre {x}", "da pra me mostrar {x} por gentileza",
]
WRAPS = ["{t}", "entao {t}", "{t} por favor", "oi {t}", "{t} viu",
         "mano {t}", "{t} ne", "por gentileza {t}"]
OOD_FROZEN = [
    "como faz brigadeiro de panela", "quem ganhou a copa passada",
    "vai fazer sol domingo", "capital da australia",
    "como costurar um botao", "autor de iracema",
    "horario do metro amanha", "como cuidar de suculenta",
    "resumo do jogo de quarta", "como montar quebra cabeca",
    "distancia ate o sol", "quem descobriu a penicilina",
    "como funciona um elevador", "receita de pudim",
    "como afinar um violao", "significado de sonhar com agua",
]


def transform(text, rng):
    text = rng.choice(WRAPS).format(t=text)
    r = rng.random()
    if r < 0.15:
        text = g65.typo(text, rng)
    elif r < 0.30:
        text = text.replace("voce", "vc").replace("quanto", "qto") \
                   .replace("para", "pra").replace("hoje", "hj")
    elif r < 0.40:
        text = text.upper()
    elif r < 0.50:
        text = text + rng.choice(["???", "...", "!!", " rs"])
    return re.sub(r"\s+", " ", text).strip()


def main():
    rng = random.Random(SEED)
    rows = []
    # 65: moldes HELDOUT com transformações próprias desta bateria
    for intent, templates in g65.HELDOUT.items():
        seen = set()
        tries = 0
        while len(seen) < 60 and tries < 4000:
            tries += 1
            text = transform(g65.fill(rng.choice(templates), rng), rng)
            key = light_normalize(text)
            if key and key not in seen:
                seen.add(key)
                rows.append((text, intent))
    # 205: núcleos com moldes exclusivos
    for name, handler, label, aliases, answer in g205.INTENTS:
        cores = [label] + [a for a in aliases.split("|") if a]
        seen = set()
        tries = 0
        while len(seen) < 60 and tries < 6000:
            tries += 1
            text = transform(
                rng.choice(FRAMES_FROZEN).format(x=rng.choice(cores)), rng)
            key = light_normalize(text)
            if key and key not in seen:
                seen.add(key)
                rows.append((text, name))
    seen = set()
    while len(seen) < 800:
        text = transform(rng.choice(OOD_FROZEN), rng)
        key = light_normalize(text)
        if key not in seen:
            seen.add(key)
            rows.append((text, "__fora__"))
    # sem vazamento contra treino/dev já gerados, se existirem
    known = set()
    for name in ("train.tsv", "dev.tsv"):
        path = os.path.join(OUT, name)
        if os.path.exists(path):
            for line in open(path, encoding="utf-8"):
                parts = line.rstrip("\n").split("\t", 1)
                if len(parts) == 2:
                    known.add(light_normalize(parts[1]))
    rows = [(t, y) for t, y in rows if light_normalize(t) not in known]
    rng.shuffle(rows)
    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, "frozen.tsv")
    with open(path, "w", encoding="utf-8") as f:
        for text, label in rows:
            f.write(label + "\t" + text.replace("\t", " ") + "\n")
    digest = hashlib.sha256(open(path, "rb").read()).hexdigest()
    with open(os.path.join(OUT, "frozen.sha256"), "w") as f:
        f.write(digest + "  frozen.tsv  seed=" + str(SEED) + "\n")
    print("frozen", len(rows), "sha256", digest)


if __name__ == "__main__":
    main()
