#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Normalização leve do Bibo v19 — espelho exato de BiboNormalize.java.

Preserva significado: sem colapso de sinônimos (padaria != supermercado,
reserva != poupança), sem stemming, sem transformar verbo em saudação
("me fala meu saldo" continua "me fala meu saldo"). Só reduz ruído:
caixa, acento, pontuação, abreviação inequívoca e máscara de número.
O texto original nunca é descartado pelo chamador; isto é uma vista.
"""
import re
import unicodedata

ABBREV = {
    "vc": "voce", "qto": "quanto", "qnt": "quanto", "hj": "hoje",
    "tbm": "tambem", "tb": "tambem", "pq": "porque", "dps": "depois",
    "agr": "agora", "obg": "obrigado", "vlw": "valeu", "pfv": "favor",
    "ta": "esta", "to": "estou", "pra": "para", "pro": "para",
    "blz": "beleza", "msm": "mesmo", "qnd": "quando", "ond": "onde",
    "cmg": "comigo", "naum": "nao", "q": "que", "eh": "e",
    "tava": "estava", "tô": "estou", "tá": "esta",
}
_NUM = re.compile(r"^\d+(?:[.,]\d+)*%?$")


def light_normalize(s):
    if not s:
        return ""
    n = unicodedata.normalize("NFD", s.lower())
    n = "".join(c for c in n if unicodedata.category(c) != "Mn")
    out = []
    for tok in re.split(r"[^a-z0-9%]+", n):
        if not tok:
            continue
        if _NUM.match(tok) or any(c.isdigit() for c in tok):
            out.append("<num>")
        else:
            out.append(ABBREV.get(tok, tok))
    return " ".join(out)


def fnv1a(text):
    """FNV-1a 32 bits sobre os caracteres (ASCII após normalizar).
    Idêntico ao Java: h = 0x811c9dc5; h ^= c; h *= 0x01000193 (int32)."""
    h = 0x811C9DC5
    for c in text:
        h ^= ord(c)
        h = (h * 0x01000193) & 0xFFFFFFFF
    return h


def feature_ids(norm, buckets):
    """Palavra unigrama/bigrama + char 3-5 gramas com padding.
    Retorna lista de ids em [0, buckets). Determinístico e sem vocabulário:
    palavra nova (gíria, comerciante, typo) ainda produz features."""
    toks = norm.split()
    ids = []
    for i, t in enumerate(toks):
        ids.append(fnv1a("w:" + t) % buckets)
        if i + 1 < len(toks):
            ids.append(fnv1a("b:" + t + "_" + toks[i + 1]) % buckets)
        padded = "#" + t + "#"
        for n in (3, 4, 5):
            for j in range(len(padded) - n + 1):
                ids.append(fnv1a("c:" + padded[j:j + n]) % buckets)
    return ids
