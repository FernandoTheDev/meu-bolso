#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Fuzz metamórfico do unificado: cortesia, pontuação, abreviação,
typo e caixa não devem mudar a intenção. 100 mil variantes com seed
fixa sobre frases do dev; mede estabilidade, não acurácia nova."""
import os
import random
import struct
import sys

import numpy as np

from normalize import light_normalize, feature_ids

BASE = os.path.dirname(os.path.abspath(__file__))


def load_model(path):
    data = open(path, "rb").read()
    assert data[:4] == b"BIBU"
    version, buckets, dim, classes, temp = struct.unpack(
        ">BIII f", data[4:4 + 17])
    off = 4 + 17
    labels = []
    for _ in range(classes):
        ln = struct.unpack(">H", data[off:off + 2])[0]
        off += 2
        labels.append(data[off:off + ln].decode("utf-8"))
        off += ln
    escale = np.frombuffer(data, dtype=">f4", count=buckets,
                           offset=off).astype(np.float64)
    off += 4 * buckets
    emb = np.frombuffer(data, dtype=np.int8, count=buckets * dim,
                        offset=off).reshape(buckets, dim).astype(np.float64)
    off += buckets * dim
    emb *= escale[:, None]
    if version == 3:  # linear: emb ja e a matriz de logits
        bias = np.frombuffer(data, dtype=">f4", count=classes,
                             offset=off).astype(np.float64)
        return labels, buckets, dim, emb, None, bias
    wscale = np.frombuffer(data, dtype=">f4", count=classes,
                           offset=off).astype(np.float64)
    off += 4 * classes
    head = np.frombuffer(data, dtype=np.int8, count=classes * dim,
                         offset=off).reshape(classes, dim).astype(np.float64)
    off += classes * dim
    head *= wscale[:, None]
    bias = np.frombuffer(data, dtype=">f4", count=classes,
                         offset=off).astype(np.float64)
    return labels, buckets, dim, emb, head, bias


def predict(model, texts):
    labels, buckets, dim, emb, head, bias = model
    out = []
    for i in range(0, len(texts), 1024):
        chunk = texts[i:i + 1024]
        feats = [feature_ids(light_normalize(t), buckets) for t in chunk]
        counts = np.array([max(1, len(f)) for f in feats])
        flat = np.concatenate([np.array(f) if f else np.array([0])
                               for f in feats])
        rows = np.repeat(np.arange(len(chunk)), counts)
        V = np.zeros((len(chunk), dim))
        np.add.at(V, rows, emb[flat])
        if head is None:
            V /= np.sqrt(counts)[:, None]
            out.append((V + bias).argmax(axis=1))
        else:
            V /= counts[:, None]
            out.append((V @ head.T + bias).argmax(axis=1))
    return np.concatenate(out)


def variant(text, rng):
    r = rng.random()
    if r < 0.2:
        return rng.choice(["oi bibo, ", "mano ", "entao ", "por favor "]) + text
    if r < 0.4:
        return text + rng.choice([" por favor", " ai", " viu", "???", "..."])
    if r < 0.55:
        return text.replace("voce", "vc").replace("quanto", "qto") \
                   .replace("para", "pra").replace("hoje", "hj")
    if r < 0.7:
        return text.upper()
    if r < 0.85:
        words = text.split()
        cand = [i for i, w in enumerate(words) if len(w) >= 6]
        if cand:
            i = rng.choice(cand)
            w = words[i]
            j = rng.randrange(1, len(w) - 1)
            words[i] = w[:j] + w[j + 1] + w[j] + w[j + 2:]
        return " ".join(words)
    return text.replace(" ", "  ")


def main():
    model_path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        BASE, "results", "bibo_unified.bin")
    model = load_model(model_path)
    rows = []
    with open(os.path.join(BASE, "data", "dev.tsv"), encoding="utf-8") as f:
        for line in f:
            label, text = line.rstrip("\n").split("\t", 1)
            rows.append((label, text))
    rng = random.Random(424242)
    total = 100000
    base_texts, var_texts, gold = [], [], []
    for _ in range(total):
        label, text = rows[rng.randrange(len(rows))]
        base_texts.append(text)
        var_texts.append(variant(text, rng))
        gold.append(label)
    labels = model[0]
    pred_base = predict(model, base_texts)
    pred_var = predict(model, var_texts)
    stable = float((pred_base == pred_var).mean())
    acc_var = float(np.mean([labels[p] == g
                             for p, g in zip(pred_var, gold)]))
    print("fuzz metamorfico n=%d seed=424242 estabilidade=%.4f "
          "accVariante=%.4f" % (total, stable, acc_var))


if __name__ == "__main__":
    main()
