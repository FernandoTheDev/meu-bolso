#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Treina candidatos unificados do Bibo v19 em CPU (numpy puro).

Candidatos (mesmos dados, mesmo dev):
- emb32: embedding médio hasheado 16k buckets x 32 (fastText-like)
- emb64: embedding médio hasheado 32k buckets x 64
- mlp64: emb64 + camada oculta 128 (contexto não-linear sobre a média)
- cnn:   embedding de palavra hasheado 8k x 48 + conv1d largura 3,
         96 filtros, max-pool (ordem local)
- lin:   linear hasheado 8k buckets x classes (sem gargalo de embedding)

Features: palavra uni/bigrama + char 3-5 gramas, hashing FNV-1a,
normalização leve que preserva significado (normalize.py).
Exporta o vencedor em formato binário próprio versionado (BIBU v1)
com pesos INT8 por linha, para inferência Java pura.
"""
import argparse
import json
import math
import os
import struct
import time

import numpy as np

from normalize import light_normalize, feature_ids, fnv1a

BASE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(BASE, "data")
RESULTS = os.path.join(BASE, "results")
SEED = 20270101


def load_tsv(name, label_idx):
    texts, ys = [], []
    with open(os.path.join(DATA, name), encoding="utf-8") as f:
        for line in f:
            label, text = line.rstrip("\n").split("\t", 1)
            texts.append(text)
            ys.append(label_idx[label])
    return texts, np.array(ys, dtype=np.int64)


def encode(texts, buckets):
    return [np.array(feature_ids(light_normalize(t), buckets),
                     dtype=np.int64) for t in texts]


def metrics(y, pred, nclass):
    acc = float((y == pred).mean())
    f1s = []
    for c in range(nclass):
        tp = int(((pred == c) & (y == c)).sum())
        fp = int(((pred == c) & (y != c)).sum())
        fn = int(((pred != c) & (y == c)).sum())
        if tp + fn == 0:
            continue
        p = tp / (tp + fp) if tp + fp else 0.0
        r = tp / (tp + fn) if tp + fn else 0.0
        f1s.append(2 * p * r / (p + r) if p + r else 0.0)
    return acc, float(np.mean(f1s))


class Adam:
    def __init__(self, params, lr=0.01):
        self.m = [np.zeros_like(p) for p in params]
        self.v = [np.zeros_like(p) for p in params]
        self.t = 0
        self.lr = lr

    def step(self, params, grads):
        self.t += 1
        for i, (p, g) in enumerate(zip(params, grads)):
            self.m[i] = 0.9 * self.m[i] + 0.1 * g
            self.v[i] = 0.999 * self.v[i] + 0.001 * g * g
            mh = self.m[i] / (1 - 0.9 ** self.t)
            vh = self.v[i] / (1 - 0.999 ** self.t)
            p -= self.lr * mh / (np.sqrt(vh) + 1e-8)


def batches(n, bs, rng):
    idx = rng.permutation(n)
    for i in range(0, n, bs):
        yield idx[i:i + bs]


def softmax_ce(logits, y):
    z = logits - logits.max(axis=1, keepdims=True)
    e = np.exp(z)
    p = e / e.sum(axis=1, keepdims=True)
    loss = -np.log(p[np.arange(len(y)), y] + 1e-12).mean()
    d = p.copy()
    d[np.arange(len(y)), y] -= 1.0
    d /= len(y)
    return loss, d, p


def train_embedding(X, y, Xd, yd, buckets, dim, hidden=0, epochs=14,
                    lr=0.02, wd=1e-5, bs=256, seed=SEED):
    rng = np.random.default_rng(seed)
    nclass = int(max(y.max(), yd.max())) + 1
    E = (rng.standard_normal((buckets, dim)) * 0.05).astype(np.float64)
    if hidden:
        W1 = (rng.standard_normal((dim, hidden)) * math.sqrt(2 / dim))
        b1 = np.zeros(hidden)
        W2 = (rng.standard_normal((hidden, nclass)) * math.sqrt(2 / hidden))
        b2 = np.zeros(nclass)
        params = [E, W1, b1, W2, b2]
    else:
        W = (rng.standard_normal((dim, nclass)) * math.sqrt(2 / dim))
        b = np.zeros(nclass)
        params = [E, W, b]
    opt = Adam(params, lr=lr)

    def doc_vecs(idxs, feats):
        # média de embeddings por documento, vetorizado por concatenação
        counts = np.array([max(1, len(feats[i])) for i in idxs])
        flat = np.concatenate([feats[i] if len(feats[i]) else
                               np.array([0]) for i in idxs])
        rows = np.repeat(np.arange(len(idxs)), counts)
        V = np.zeros((len(idxs), dim))
        np.add.at(V, rows, E[flat])
        V /= counts[:, None]
        return V, flat, rows, counts

    def predict(feats):
        out = []
        for i in range(0, len(feats), 1024):
            idxs = np.arange(i, min(len(feats), i + 1024))
            V, _, _, _ = doc_vecs(idxs, feats)
            if hidden:
                H = np.maximum(0, V @ params[1] + params[2])
                out.append(H @ params[3] + params[4])
            else:
                out.append(V @ params[1] + params[2])
        return np.concatenate(out)

    best = (0.0, None)
    for ep in range(epochs):
        t0 = time.time()
        tot = 0.0
        for idxs in batches(len(y), bs, rng):
            V, flat, rows, counts = doc_vecs(idxs, X)
            if hidden:
                Hpre = V @ params[1] + params[2]
                H = np.maximum(0, Hpre)
                logits = H @ params[3] + params[4]
                loss, dlog, _ = softmax_ce(logits, y[idxs])
                dW2 = H.T @ dlog + wd * params[3]
                db2 = dlog.sum(axis=0)
                dH = (dlog @ params[3].T) * (Hpre > 0)
                dW1 = V.T @ dH + wd * params[1]
                db1 = dH.sum(axis=0)
                dV = dH @ params[1].T
                grads_tail = [dW1, db1, dW2, db2]
            else:
                logits = V @ params[1] + params[2]
                loss, dlog, _ = softmax_ce(logits, y[idxs])
                dW = V.T @ dlog + wd * params[1]
                db = dlog.sum(axis=0)
                dV = dlog @ params[1].T
                grads_tail = [dW, db]
            dE = np.zeros_like(E)
            np.add.at(dE, flat, dV[rows] / counts[rows][:, None])
            dE += wd * E * 0.1
            opt.step(params, [dE] + grads_tail)
            tot += loss * len(idxs)
        dev_logits = predict(Xd)
        acc, f1 = metrics(yd, dev_logits.argmax(axis=1), nclass)
        print("  ep %d loss %.4f dev acc %.4f macroF1 %.4f %.1fs"
              % (ep, tot / len(y), acc, f1, time.time() - t0), flush=True)
        if f1 > best[0]:
            best = (f1, [p.copy() for p in params], acc)
    for p, saved in zip(params, best[1]):
        p[:] = saved
    return params, best[2], best[0], predict


def train_linear(X, y, Xd, yd, buckets, epochs=10, lr=0.02, wd=1e-5,
                 bs=256, seed=SEED):
    """Linear hasheado: logits = média das linhas W[feature]."""
    rng = np.random.default_rng(seed)
    nclass = int(max(y.max(), yd.max())) + 1
    W = (rng.standard_normal((buckets, nclass)) * 0.01)
    b = np.zeros(nclass)
    params = [W, b]
    opt = Adam(params, lr=lr)

    def doc_logits(idxs, feats):
        counts = np.array([max(1, len(feats[i])) for i in idxs])
        flat = np.concatenate([feats[i] if len(feats[i]) else
                               np.array([0]) for i in idxs])
        rows = np.repeat(np.arange(len(idxs)), counts)
        L = np.zeros((len(idxs), nclass))
        np.add.at(L, rows, W[flat])
        L /= np.sqrt(counts)[:, None]
        return L + b, flat, rows, counts

    def predict(feats):
        out = []
        for i in range(0, len(feats), 1024):
            idxs = np.arange(i, min(len(feats), i + 1024))
            out.append(doc_logits(idxs, feats)[0])
        return np.concatenate(out)

    best = (0.0, None, 0.0)
    for ep in range(epochs):
        t0 = time.time()
        for idxs in batches(len(y), bs, rng):
            logits, flat, rows, counts = doc_logits(idxs, X)
            loss, dlog, _ = softmax_ce(logits, y[idxs])
            dW = np.zeros_like(W)
            np.add.at(dW, flat,
                      dlog[rows] / np.sqrt(counts)[rows][:, None])
            opt.step(params, [dW + wd * W * 0.1, dlog.sum(axis=0)])
        acc, f1 = metrics(yd, predict(Xd).argmax(axis=1), nclass)
        print("  ep %d dev acc %.4f macroF1 %.4f %.1fs"
              % (ep, acc, f1, time.time() - t0), flush=True)
        if f1 > best[0]:
            best = (f1, [p.copy() for p in params], acc)
    for p, saved in zip(params, best[1]):
        p[:] = saved
    return params, best[2], best[0], predict


def word_ids(texts, buckets):
    out = []
    for t in texts:
        toks = light_normalize(t).split()[:24] or ["<vazio>"]
        out.append(np.array([fnv1a("w:" + tok) % buckets for tok in toks],
                            dtype=np.int64))
    return out


def train_cnn(texts, y, texts_d, yd, buckets=8192, dim=48, filters=96,
              width=3, epochs=10, lr=0.01, wd=1e-5, bs=256, seed=SEED):
    rng = np.random.default_rng(seed)
    nclass = int(max(y.max(), yd.max())) + 1
    X = word_ids(texts, buckets)
    Xd = word_ids(texts_d, buckets)
    E = (rng.standard_normal((buckets, dim)) * 0.05)
    K = (rng.standard_normal((width, dim, filters))
         * math.sqrt(2 / (width * dim)))
    bk = np.zeros(filters)
    W = (rng.standard_normal((filters, nclass)) * math.sqrt(2 / filters))
    b = np.zeros(nclass)
    params = [E, K, bk, W, b]
    opt = Adam(params, lr=lr)

    def forward(idxs, feats):
        seqs = [feats[i] for i in idxs]
        T = max(len(s) for s in seqs) + width - 1
        pad = np.zeros((len(seqs), T), dtype=np.int64)
        for r, s in enumerate(seqs):
            pad[r, :len(s)] = s
        emb = E[pad]                       # B x T x dim
        B = len(seqs)
        cols = np.stack([emb[:, j:j + T - width + 1, :]
                         for j in range(width)], axis=2)  # B x P x width x dim
        P = cols.shape[1]
        conv = np.einsum("bpwd,wdf->bpf", cols, K) + bk
        act = np.maximum(0, conv)
        amax = act.argmax(axis=1)          # B x filters
        pooled = act.max(axis=1)
        logits = pooled @ W + b
        return logits, (pad, cols, conv, amax, pooled, P, B)

    def predict(feats):
        out = []
        for i in range(0, len(feats), 512):
            idxs = np.arange(i, min(len(feats), i + 512))
            out.append(forward(idxs, feats)[0])
        return np.concatenate(out)

    best = (0.0, None, 0.0)
    for ep in range(epochs):
        t0 = time.time()
        for idxs in batches(len(y), bs, rng):
            logits, (pad, cols, conv, amax, pooled, P, B) = forward(idxs, X)
            loss, dlog, _ = softmax_ce(logits, y[idxs])
            dW = pooled.T @ dlog + wd * W
            db = dlog.sum(axis=0)
            dpooled = dlog @ W.T
            dact = np.zeros_like(conv)
            bb, ff = np.meshgrid(np.arange(B), np.arange(filters),
                                 indexing="ij")
            dact[bb, amax, ff] = dpooled
            dconv = dact * (conv > 0)
            dbk = dconv.sum(axis=(0, 1))
            dK = np.einsum("bpwd,bpf->wdf", cols, dconv) + wd * K
            dcols = np.einsum("bpf,wdf->bpwd", dconv, K)
            demb = np.zeros((B, pad.shape[1], dim))
            for j in range(width):
                demb[:, j:j + P, :] += dcols[:, :, j, :]
            dE = np.zeros_like(E)
            np.add.at(dE, pad.ravel(), demb.reshape(-1, dim))
            opt.step(params, [dE, dK, dbk, dW, db])
        acc, f1 = metrics(yd, predict(Xd).argmax(axis=1), nclass)
        print("  ep %d dev acc %.4f macroF1 %.4f %.1fs"
              % (ep, acc, f1, time.time() - t0), flush=True)
        if f1 > best[0]:
            best = (f1, [p.copy() for p in params], acc)
    for p, saved in zip(params, best[1]):
        p[:] = saved
    return params, best[2], best[0], predict


def quantize_rows(M, bits=8):
    # Medido no dev: INT8 93,899% vs INT16 93,902% vs float 93,906%
    # de acurácia. INT8 vence: metade do asset sem perda prática.
    qmax = 127.0 if bits == 8 else 32767.0
    scale = np.abs(M).max(axis=1) / qmax
    scale[scale == 0] = 1.0
    q = np.clip(np.round(M / scale[:, None]), -qmax, qmax)
    return q.astype(np.int8 if bits == 8 else ">i2"), scale.astype(np.float32)


def export_embedding_model(path, labels, E, W, b, buckets, dim, temperature):
    """Formato BIBU v1 (big-endian): magic, versão, buckets, dim,
    classes, temperatura; rótulos; embeddings INT8 por linha + escala;
    pesos da cabeça INT8 por classe + escala; bias f32.
    (Loader Java também aceita v2 INT16.)"""
    eq, escale = quantize_rows(E)
    wq, wscale = quantize_rows(W.T)        # por classe
    with open(path, "wb") as f:
        f.write(b"BIBU")
        f.write(struct.pack(">BIII f", 1, buckets, dim, len(labels),
                            float(temperature)))
        for label in labels:
            raw = label.encode("utf-8")
            f.write(struct.pack(">H", len(raw)))
            f.write(raw)
        f.write(escale.astype(">f4").tobytes())
        f.write(eq.tobytes())
        f.write(wscale.astype(">f4").tobytes())
        f.write(wq.tobytes())
        f.write(b.astype(">f4").tobytes())
    return os.path.getsize(path)


def export_linear_model(path, labels, W, b, buckets, temperature):
    """Formato BIBU v3: linear hasheado, dim = classes, INT8 por
    linha de feature, logits = soma das linhas / sqrt(n features)."""
    wq, wscale = quantize_rows(W)
    with open(path, "wb") as f:
        f.write(b"BIBU")
        f.write(struct.pack(">BIII f", 3, buckets, len(labels),
                            len(labels), float(temperature)))
        for label in labels:
            raw = label.encode("utf-8")
            f.write(struct.pack(">H", len(raw)))
            f.write(raw)
        f.write(wscale.astype(">f4").tobytes())
        f.write(wq.tobytes())
        f.write(b.astype(">f4").tobytes())
    return os.path.getsize(path)


def calibrate_temperature(logits, y):
    best = (1e18, 1.0)
    for temp in [0.5, 0.7, 0.85, 1.0, 1.15, 1.3, 1.5, 1.8, 2.2, 2.8]:
        z = logits / temp
        z = z - z.max(axis=1, keepdims=True)
        p = np.exp(z)
        p /= p.sum(axis=1, keepdims=True)
        nll = -np.log(p[np.arange(len(y)), y] + 1e-12).mean()
        if nll < best[0]:
            best = (nll, temp)
    return best[1], best[0]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--candidates", default="emb32,emb64,mlp64,lin,cnn")
    ap.add_argument("--epochs", type=int, default=14)
    args = ap.parse_args()
    labels = json.load(open(os.path.join(DATA, "labels.json"),
                            encoding="utf-8"))
    label_idx = {l: i for i, l in enumerate(labels)}
    texts, y = load_tsv("train.tsv", label_idx)
    texts_d, yd = load_tsv("dev.tsv", label_idx)
    print("train", len(y), "dev", len(yd), "classes", len(labels))
    os.makedirs(RESULTS, exist_ok=True)
    results = {}
    trained = {}

    for cand in args.candidates.split(","):
        print("== candidato", cand, flush=True)
        t0 = time.time()
        if cand == "emb32":
            X, Xd = encode(texts, 16384), encode(texts_d, 16384)
            params, acc, f1, predict = train_embedding(
                X, y, Xd, yd, 16384, 32, epochs=args.epochs)
            nparams = 16384 * 32 + 32 * len(labels) + len(labels)
            trained[cand] = ("emb", params, 16384, 32, Xd)
        elif cand == "emb64":
            X, Xd = encode(texts, 32768), encode(texts_d, 32768)
            params, acc, f1, predict = train_embedding(
                X, y, Xd, yd, 32768, 64, epochs=args.epochs)
            nparams = 32768 * 64 + 64 * len(labels) + len(labels)
            trained[cand] = ("emb", params, 32768, 64, Xd)
        elif cand == "mlp64":
            X, Xd = encode(texts, 32768), encode(texts_d, 32768)
            params, acc, f1, predict = train_embedding(
                X, y, Xd, yd, 32768, 64, hidden=128, epochs=args.epochs)
            nparams = (32768 * 64 + 64 * 128 + 128
                       + 128 * len(labels) + len(labels))
            trained[cand] = ("mlp", params, 32768, 64, Xd)
        elif cand == "lin":
            X, Xd = encode(texts, 8192), encode(texts_d, 8192)
            params, acc, f1, predict = train_linear(
                X, y, Xd, yd, 8192, epochs=min(args.epochs, 10))
            nparams = 8192 * len(labels) + len(labels)
            trained[cand] = ("lin", params, 8192, 0, Xd)
        elif cand == "cnn":
            params, acc, f1, predict = train_cnn(
                texts, y, texts_d, yd, epochs=min(args.epochs, 10))
            nparams = 8192 * 48 + 3 * 48 * 96 + 96 + 96 * len(labels) \
                + len(labels)
            trained[cand] = ("cnn", params, 8192, 48, None)
        else:
            continue
        results[cand] = {"dev_acc": acc, "dev_macro_f1": f1,
                         "params": int(nparams),
                         "train_seconds": round(time.time() - t0, 1)}
        print(cand, results[cand], flush=True)
        np.savez(os.path.join(RESULTS, cand + ".npz"),
                 **{"p%d" % i: p for i, p in enumerate(params)})

    with open(os.path.join(RESULTS, "candidates.json"), "w") as f:
        json.dump(results, f, indent=1)
    # vencedor entre modelos exportáveis como embedding médio
    exportable = [c for c in ("emb32", "emb64") if c in trained]
    if exportable:
        winner = max(exportable, key=lambda c: results[c]["dev_macro_f1"])
        kind, params, buckets, dim, Xd = trained[winner]
        E, W, b = params
        # temperatura calibrada na metade par do dev; metade ímpar reporta
        def predict(feats):
            out = []
            for i in range(0, len(feats), 1024):
                idxs = np.arange(i, min(len(feats), i + 1024))
                counts = np.array([max(1, len(feats[j])) for j in idxs])
                flat = np.concatenate([feats[j] if len(feats[j])
                                       else np.array([0]) for j in idxs])
                rows = np.repeat(np.arange(len(idxs)), counts)
                V = np.zeros((len(idxs), dim))
                np.add.at(V, rows, E[flat])
                V /= counts[:, None]
                out.append(V @ W + b)
            return np.concatenate(out)
        logits = predict(Xd)
        temp, nll = calibrate_temperature(logits[::2], yd[::2])
        acc_half, f1_half = metrics(yd[1::2],
                                    logits[1::2].argmax(axis=1), len(labels))
        size = export_embedding_model(
            os.path.join(RESULTS, "bibo_unified.bin"), labels, E, W, b,
            buckets, dim, temp)
        print("winner", winner, "temperature", temp, "calibNLL", nll,
              "devOddHalf acc", acc_half, "macroF1", f1_half,
              "assetBytes", size)
        results["winner"] = {"name": winner, "temperature": temp,
                             "asset_bytes": size,
                             "dev_odd_acc": acc_half,
                             "dev_odd_macro_f1": f1_half}
        with open(os.path.join(RESULTS, "candidates.json"), "w") as f:
            json.dump(results, f, indent=1)


if __name__ == "__main__":
    main()
