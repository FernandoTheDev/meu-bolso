#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Treino final do vencedor (linear hasheado) + CNN de comparação.

O linear venceu emb32/emb64/mlp64 no dev (macro-F1 0,9505 na época 1
contra 0,9417 do emb64). Mesma seed do experimento: 2 épocas bastam,
o script guarda a melhor por macro-F1 de dev e exporta BIBU v3 com
temperatura calibrada na metade par do dev.
"""
import json
import os
import time

import numpy as np

import train_unified as T

BASE = os.path.dirname(os.path.abspath(__file__))
labels = json.load(open(os.path.join(BASE, "data", "labels.json"),
                        encoding="utf-8"))
label_idx = {l: i for i, l in enumerate(labels)}
texts, y = T.load_tsv("train.tsv", label_idx)
texts_d, yd = T.load_tsv("dev.tsv", label_idx)

t0 = time.time()
X, Xd = T.encode(texts, 8192), T.encode(texts_d, 8192)
params, acc, f1, predict = T.train_linear(X, y, Xd, yd, 8192, epochs=2)
W, b = params
logits = predict(Xd)
temp, nll = T.calibrate_temperature(logits[::2], yd[::2])
acc_half, f1_half = T.metrics(yd[1::2], logits[1::2].argmax(axis=1),
                              len(labels))
size = T.export_linear_model(
    os.path.join(BASE, "results", "bibo_unified.bin"),
    labels, W, b, 8192, temp)
np.savez(os.path.join(BASE, "results", "lin.npz"), p0=W, p1=b)
print("lin dev_acc %.4f macroF1 %.4f params %d segundos %.1f"
      % (acc, f1, 8192 * len(labels) + len(labels), time.time() - t0),
      flush=True)
print("winner lin temperature", temp, "calibNLL", nll,
      "devOddHalf acc", acc_half, "macroF1", f1_half,
      "assetBytes", size, flush=True)

t0 = time.time()
params, acc, f1, predict = T.train_cnn(texts, y, texts_d, yd, epochs=3)
print("cnn dev_acc %.4f macroF1 %.4f params %d segundos %.1f"
      % (acc, f1, 8192 * 48 + 3 * 48 * 96 + 96 + 96 * len(labels)
         + len(labels), time.time() - t0), flush=True)
