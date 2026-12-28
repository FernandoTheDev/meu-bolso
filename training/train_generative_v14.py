#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Meu Bolso v14 — generativo em escala + experimento de curva de escala.

Corpus: respostas sintéticas do domínio (expandido) + bases públicas reais
em escala (data/real_*_v14.jsonl, milhões de tokens; ver SOURCES.md).
Treina variantes GRU de tamanhos crescentes no MESMO corpus/held-out e
mede perplexidade, tamanho int8 e latência de geração (desktop) para
escolher o maior modelo que caiba com folga no A54.

Uso:
  python3 train_generative_v14.py --variant B --steps 3000
  python3 train_generative_v14.py --variant C --steps 3000 --export
Variantes (emb, hidden, vocab):
  A 64/128/2200 (~0,5M, referência v13)
  B 96/192/3500 (~1,2M)
  C 128/256/4500 (~2,0M)
  D 160/320/6000 (~3,3M)
Resultados anexados em data/scale_results.jsonl; --export grava o asset
assets/model/generative.bin e GENERATIVE_REPORT.md.
"""
import argparse
import json
import math
import os
import pickle
import random
import re
import struct
import sys
import time
from collections import Counter

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from train_generative import GRU, SPECIALS, synthetic_corpus, tokenize  # noqa: E402

SEED = 20261228
BASE = os.path.dirname(os.path.abspath(__file__))
DATA_DIR = os.path.join(BASE, "data")
MODEL_PATH = os.path.join(BASE, "..", "assets", "model", "generative.bin")
REPORT_PATH = os.path.join(BASE, "GENERATIVE_REPORT.md")
RESULTS = os.path.join(DATA_DIR, "scale_results.jsonl")

VARIANTS = {
    "A": (64, 128, 2200),
    "B": (96, 192, 3500),
    "C": (128, 256, 4500),
    "D": (160, 320, 6000),
    "E": (96, 192, 2200),  # hidden maior, vocab enxuto (curva mostrou vocab grande subtreinado)
}
SEQ = 32
BATCH = 32


class FastGRU(GRU):
    """Mesma matemática do GRU v13, matmuls agrupados em (B*T) — treino
    bem mais rápido em CPU compartilhada. Gradiente conferido numericamente."""

    def forward(self, x, y, train=True):
        B, T = x.shape
        H = self.hid
        emb = self.E[x]                              # (B,T,emb)
        xw = emb @ self.W + self.b                   # (B,T,3H)
        hs = np.zeros((B, T + 1, H), self.E.dtype)
        zs = np.empty((B, T, H), self.E.dtype)
        rs = np.empty((B, T, H), self.E.dtype)
        ns = np.empty((B, T, H), self.E.dtype)
        hus = np.empty((B, T, 3 * H), self.E.dtype)
        for t in range(T):
            hu = hs[:, t] @ self.U
            hus[:, t] = hu
            z = 1 / (1 + np.exp(-(xw[:, t, :H] + hu[:, :H])))
            r = 1 / (1 + np.exp(-(xw[:, t, H:2 * H] + hu[:, H:2 * H])))
            n = np.tanh(xw[:, t, 2 * H:] + r * hu[:, 2 * H:])
            zs[:, t], rs[:, t], ns[:, t] = z, r, n
            hs[:, t + 1] = (1 - z) * n + z * hs[:, t]
        logits = hs[:, 1:] @ self.V + self.bv        # (B,T,vocab)
        logits = logits - logits.max(axis=2, keepdims=True)
        exp = np.exp(logits)
        probs = exp / exp.sum(axis=2, keepdims=True)
        mask = y != 0
        p_tgt = np.take_along_axis(probs, y[:, :, None], axis=2)[:, :, 0]
        loss = -np.log(p_tgt + 1e-9)[mask].sum()
        count = int(mask.sum())
        cache = (x, emb, hs, zs, rs, ns, hus, probs, y, mask)
        return loss / max(1, count), cache, count

    def backward(self, cache, count):
        x, emb, hs, zs, rs, ns, hus, probs, y, mask = cache
        B, T = x.shape
        H = self.hid
        dlogits = probs.copy()
        np.put_along_axis(dlogits, y[:, :, None],
                          np.take_along_axis(dlogits, y[:, :, None], axis=2) - 1.0,
                          axis=2)
        dlogits[~mask] = 0.0
        dlogits /= count
        h_all = hs[:, 1:].reshape(B * T, H)
        dl = dlogits.reshape(B * T, -1)
        gV = h_all.T @ dl
        gbv = dl.sum(axis=0)
        dh_all = (dlogits @ self.V.T)
        dxw = np.empty_like(hus)
        dhu = np.empty_like(hus)
        dh_next = np.zeros((B, H), self.E.dtype)
        for t in reversed(range(T)):
            dh = dh_all[:, t] + dh_next
            z, r, n = zs[:, t], rs[:, t], ns[:, t]
            h_prev = hs[:, t]
            dn = dh * (1 - z)
            dz = -dh * (n - h_prev)
            dh_prev = dh * z
            dn_raw = dn * (1 - n * n)
            dr_raw = dn_raw * hus[:, t, 2 * H:] * r * (1 - r)
            dz_raw = dz * z * (1 - z)
            dhu[:, t, :H] = dz_raw
            dhu[:, t, H:2 * H] = dr_raw
            dhu[:, t, 2 * H:] = dn_raw * r
            dxw[:, t, :H] = dz_raw
            dxw[:, t, H:2 * H] = dr_raw
            dxw[:, t, 2 * H:] = dn_raw
            dh_next = dh_prev + dhu[:, t] @ self.U.T
        emb_r = emb.reshape(B * T, -1)
        dxw_r = dxw.reshape(B * T, 3 * H)
        gW = emb_r.T @ dxw_r
        gb = dxw_r.sum(axis=0)
        demb = (dxw @ self.W.T).reshape(B * T, -1)
        gE = np.zeros_like(self.E)
        np.add.at(gE, x.reshape(-1), demb)
        gU = hs[:, :-1].reshape(B * T, H).T @ dhu.reshape(B * T, 3 * H)
        return [gE, gW, gU, gb, gV, gbv]


def load_real_v14(cap_conv=180_000, cap_text=90_000):
    """Respostas de conversa + frases de texto das bases em escala.

    Amostragem por stride uniforme (diversidade das fontes). Retorna
    (conv, texts, stats completas da extração)."""
    stats = {}
    sp = os.path.join(DATA_DIR, "extract_v14_stats.json")
    if os.path.exists(sp):
        try:
            stats = json.load(open(sp, encoding="utf-8"))
        except Exception:
            pass
    conv_all, text_all = [], []
    p = os.path.join(DATA_DIR, "real_conversations_v14.jsonl")
    if not os.path.exists(p):
        p = os.path.join(DATA_DIR, "real_conversations.jsonl")
    if os.path.exists(p):
        for line in open(p, encoding="utf-8"):
            try:
                d = json.loads(line)
            except Exception:
                continue
            a = (d.get("assistant") or "").strip()
            if 30 <= len(a) <= 600:
                conv_all.append(a)
    p = os.path.join(DATA_DIR, "real_texts_v14.jsonl")
    if not os.path.exists(p):
        p = os.path.join(DATA_DIR, "real_texts.jsonl")
    if os.path.exists(p):
        for line in open(p, encoding="utf-8"):
            try:
                d = json.loads(line)
            except Exception:
                continue
            t = (d.get("text") or "").strip()
            for sent in re.split(r"(?<=[.!?])\s+", t):
                if 40 <= len(sent) <= 300:
                    text_all.append(sent.strip())

    def stride_sample(items, cap):
        if len(items) <= cap:
            return items
        step = len(items) / cap
        return [items[int(i * step)] for i in range(cap)]

    return stride_sample(conv_all, cap_conv), stride_sample(text_all, cap_text), \
        len(conv_all), len(text_all), stats


def build_corpus():
    rng = random.Random(SEED)
    seqs = []
    # sintético de domínio expandido: 5 tópicos x 6000 = 30 mil
    for topic, text in synthetic_corpus(rng, per_topic=6000):
        seqs.append((topic, text, "sintetico"))
    conv, texts, n_conv_all, n_text_all, stats = load_real_v14()
    # reais entram com peso: conversa 2x (é o registro do assistente)
    for a in conv:
        seqs.append(("geral", a, "real_conversa"))
    for t in texts:
        seqs.append(("geral", t, "real_texto"))
    rng.shuffle(seqs)
    return seqs, n_conv_all, n_text_all, stats


def encode_seqs(seqs, vocab):
    out = []
    for topic, toks, origin in seqs:
        ids = [2, vocab[f"<topico_{topic}>"]]
        ids += [vocab.get(t, 1) for t in toks]
        ids.append(3)
        if 6 <= len(ids) <= SEQ + 1:
            out.append((ids, origin))
    return out


def make_batch(encoded, rng):
    # encoded ordenado por comprimento: bloco contíguo = pouco padding
    start = int(rng.integers(0, max(1, len(encoded) - BATCH)))
    picks = encoded[start:start + BATCH]
    T = max(len(ids) for ids, _ in picks) - 1
    x = np.zeros((BATCH, T), np.int64)
    y = np.zeros((BATCH, T), np.int64)
    for i, (ids, _) in enumerate(picks):
        x[i, :len(ids) - 1] = ids[:-1]
        y[i, :len(ids) - 1] = ids[1:]
    return x, y


def evaluate(model, encoded, batches=30):
    if not encoded:
        return float("nan")
    rng = np.random.default_rng(SEED + 5)
    total, count = 0.0, 0
    for _ in range(batches):
        x, y = make_batch(encoded, rng)
        loss, _, c = model.forward(x, y, train=False)
        total += loss * c
        count += c
    return total / count


def generate(model, vocab, inv, topic, seed_words, max_tokens=34,
             temperature=0.75, top_k=10, rng=None):
    rng = rng or np.random.default_rng()
    H = model.hid
    h = np.zeros((1, H), np.float32)
    ids = [2, vocab[f"<topico_{topic}>"]] + [vocab.get(w, 1) for w in seed_words]
    out = list(seed_words)
    prev = None
    for step in range(max_tokens + len(ids)):
        xt = ids[step] if step < len(ids) else prev
        emb = model.E[[xt]]
        xw = emb @ model.W + model.b
        hu = h @ model.U
        z = 1 / (1 + np.exp(-(xw[:, :H] + hu[:, :H])))
        r = 1 / (1 + np.exp(-(xw[:, H:2 * H] + hu[:, H:2 * H])))
        n = np.tanh(xw[:, 2 * H:] + r * hu[:, 2 * H:])
        h = (1 - z) * n + z * h
        if step < len(ids) - 1:
            continue
        logits = (h @ model.V + model.bv)[0].astype(np.float64)
        for tid in range(len(SPECIALS)):
            if tid != 3:
                logits[tid] = -1e9
        if len(out) < 6:
            logits[3] = -1e9
        for w in set(out):
            if out.count(w) >= 2 and w in vocab:
                logits[vocab[w]] -= 6.0
        logits /= temperature
        logits -= logits.max()
        p = np.exp(logits)
        p /= p.sum()
        if top_k and top_k < len(p):
            kth = np.partition(p, -top_k)[-top_k]
            p[p < kth] = 0
            p /= p.sum()
        prev = int(rng.choice(len(p), p=p))
        if prev == 3:
            break
        out.append(inv[prev])
        if inv[prev] in ".?!" and len(out) >= 10:
            break
    text = " ".join(out)
    text = re.sub(r" ([.,?!:;])", r"\1", text).strip()
    return text[:1].upper() + text[1:] if text else text


def quantize(mat):
    scale = float(np.abs(mat).max() / 127.0) or 1.0
    q = np.clip(np.round(mat / scale), -127, 127).astype(np.int8)
    return scale, q


def export(model, vocab, emb_dim, hid, path=MODEL_PATH):
    inv = [None] * len(vocab)
    for t, i in vocab.items():
        inv[i] = t
    buf = bytearray()
    buf += b"BGEN" + struct.pack(">B I H H", 1, len(vocab), emb_dim, hid)
    for tok in inv:
        b = tok.encode("utf-8")
        buf += struct.pack(">H", len(b)) + b
    for mat in (model.E, model.W, model.U, model.V):
        scale, q = quantize(mat)
        buf += struct.pack(">f", scale) + q.tobytes()
    buf += model.b.astype(">f4").tobytes()
    buf += model.bv.astype(">f4").tobytes()
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as fh:
        fh.write(buf)
    return len(buf)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--variant", default="C", choices=list(VARIANTS))
    ap.add_argument("--steps", type=int, default=3000)
    ap.add_argument("--export", action="store_true")
    ap.add_argument("--temp", type=float, default=0.75)
    args = ap.parse_args()
    emb_dim, hid, vocab_max = VARIANTS[args.variant]
    t0 = time.time()

    cache_path = os.path.join(DATA_DIR, "gen_corpus_cache.pkl")
    if os.path.exists(cache_path):
        with open(cache_path, "rb") as fh:
            seqs, n_conv_all, n_text_all, stats, freq, total_tokens = pickle.load(fh)
    else:
        seqs_raw, n_conv_all, n_text_all, stats = build_corpus()
        seqs = [(topic, tokenize(text), origin) for topic, text, origin in seqs_raw]
        freq = Counter()
        total_tokens = 0
        for _, toks, _ in seqs:
            freq.update(toks)
            total_tokens += len(toks)
        with open(cache_path, "wb") as fh:
            pickle.dump((seqs, n_conv_all, n_text_all, stats, freq, total_tokens), fh)
    origins = Counter(o for _, _, o in seqs)
    print(f"[gen14] corpus treino: {len(seqs):,} sequências {dict(origins)}, "
          f"{total_tokens:,} tokens (palavras); reais disponíveis após filtro: "
          f"{n_conv_all:,} respostas, {n_text_all:,} frases; extração completa: "
          f"{stats.get('total_items', '?')} itens, "
          f"{stats.get('total_tokens_words', '?')} tokens", flush=True)

    vocab = {t: i for i, t in enumerate(SPECIALS)}
    for tok, _ in freq.most_common(vocab_max - len(SPECIALS)):
        if tok not in vocab:
            vocab[tok] = len(vocab)
    inv = {i: t for t, i in vocab.items()}
    encoded = encode_seqs(seqs, vocab)
    rng_np = np.random.default_rng(SEED)
    order = rng_np.permutation(len(encoded))
    cut = int(len(encoded) * 0.97)
    train = sorted((encoded[i] for i in order[:cut]), key=lambda e: len(e[0]))
    held = sorted((encoded[i] for i in order[cut:]), key=lambda e: len(e[0]))
    held_real = [e for e in held if e[1].startswith("real")]
    held_synth = [e for e in held if e[1] == "sintetico"]
    print(f"[gen14] variante {args.variant}: emb {emb_dim} hid {hid} "
          f"vocab {len(vocab):,}, treino {len(train):,}, held-out {len(held):,} "
          f"(real {len(held_real):,}, sintético {len(held_synth):,})", flush=True)

    model = FastGRU(len(vocab), emb=emb_dim, hid=hid)
    params = sum(p.size for p in model.params)
    print(f"[gen14] parâmetros: {params:,}", flush=True)
    m_adam = [np.zeros_like(p) for p in model.params]
    v_adam = [np.zeros_like(p) for p in model.params]
    steps = args.steps
    lr = 0.004
    for step in range(1, steps + 1):
        x, y = make_batch(train, rng_np)
        loss, cache, count = model.forward(x, y)
        grads = model.backward(cache, count)
        norm = math.sqrt(sum(float((g ** 2).sum()) for g in grads))
        if norm > 5.0:
            grads = [g * (5.0 / norm) for g in grads]
        cur_lr = lr * (0.3 if step > steps * 0.8 else 0.6 if step > steps * 0.55 else 1.0)
        for i, p in enumerate(model.params):
            m_adam[i] = 0.9 * m_adam[i] + 0.1 * grads[i]
            v_adam[i] = 0.999 * v_adam[i] + 0.001 * grads[i] ** 2
            mh = m_adam[i] / (1 - 0.9 ** step)
            vh = v_adam[i] / (1 - 0.999 ** step)
            p -= (cur_lr * mh / (np.sqrt(vh) + 1e-8)).astype(np.float32)
        if step % 250 == 0:
            hl = evaluate(model, held, batches=12)
            print(f"[gen14] {args.variant} passo {step}/{steps} loss {loss:.3f} "
                  f"held-out ppl {math.exp(hl):.1f} ({time.time()-t0:.0f}s)", flush=True)

    held_loss = evaluate(model, held, batches=60)
    real_loss = evaluate(model, held_real, batches=60)
    synth_loss = evaluate(model, held_synth, batches=60)

    # latência de geração desktop (frase ~20 tokens)
    rng_g = np.random.default_rng(7)
    t_gen = time.time()
    samples = []
    for topic, seed in [("social", []), ("motivacao", []), ("financas", []),
                        ("explicacao", []), ("geral", []),
                        ("financas", ["cartão"]), ("motivacao", ["guardar"])]:
        for _ in range(3):
            samples.append((topic, generate(model, vocab, inv, topic, seed,
                                            temperature=args.temp, rng=rng_g)))
    gen_ms = (time.time() - t_gen) * 1000 / max(1, len(samples))

    # sweep de temperatura: aceitação heurística (sem repetição/dígito, 6-34 tokens)
    sweep = {}
    for temp in (0.55, 0.65, 0.75, 0.85, 0.95):
        rng_s = np.random.default_rng(11)
        ok = 0
        uniq = set()
        for i in range(100):
            topic = ["social", "financas", "motivacao", "explicacao", "geral"][i % 5]
            s = generate(model, vocab, inv, topic, [], temperature=temp, rng=rng_s)
            words = s.split()
            uniq.add(s)
            if 6 <= len(words) <= 34 and not any(c.isdigit() for c in s) \
                    and max(Counter(words).values()) <= 3:
                ok += 1
        sweep[str(temp)] = {"aceitas": ok, "unicas": len(uniq)}
    print(f"[gen14] sweep temperatura: {sweep}", flush=True)

    size = export(model, vocab, emb_dim, hid,
                  path=MODEL_PATH if args.export else
                  os.path.join(DATA_DIR, f"generative_{args.variant}.bin"))
    result = {
        "variant": args.variant, "emb": emb_dim, "hidden": hid,
        "vocab": len(vocab), "params": int(params), "steps": steps,
        "batch": BATCH, "train_seqs": len(train), "held_seqs": len(held),
        "corpus_tokens_words": int(total_tokens),
        "ppl_held": round(math.exp(held_loss), 2),
        "ppl_real": round(math.exp(real_loss), 2),
        "ppl_synth": round(math.exp(synth_loss), 2),
        "asset_bytes_int8": int(size),
        "gen_ms_desktop_per_sentence": round(gen_ms, 1),
        "temp_sweep": sweep,
        "seconds": round(time.time() - t0, 1),
        "exported": bool(args.export),
    }
    with open(RESULTS, "a", encoding="utf-8") as fh:
        fh.write(json.dumps(result, ensure_ascii=False) + "\n")
    print("[gen14] RESULTADO " + json.dumps(result, ensure_ascii=False), flush=True)
    for topic, s in samples:
        print(f"  [{topic}] {s}", flush=True)

    if args.export:
        lines = [
            "# Meu Bolso v14 — modelo generativo (GRU neural local, em escala)\n",
            f"- Variante escolhida {args.variant}: embedding {emb_dim} -> GRU hidden "
            f"{hid} -> vocabulário {len(vocab):,}; **{params:,} parâmetros**, int8 "
            f"no asset ({size:,} bytes). Treino BPTT manual em NumPy, Adam, "
            f"{steps} passos, batch {BATCH}, seq até {SEQ}.\n",
            f"- Corpus de treino: {len(seqs):,} sequências {dict(origins)}, "
            f"{total_tokens:,} tokens (palavras). Bases reais em escala: "
            f"{stats.get('conversations_kept', '?')} conversas + "
            f"{stats.get('texts_kept', '?')} textos mantidos após filtro "
            f"({stats.get('total_tokens_words', '?')} tokens no total extraído; "
            f"fontes/licenças em data/SOURCES.md).\n",
            f"- Held-out: {len(held):,} sequências; perplexidade geral "
            f"**{math.exp(held_loss):.1f}**, só reais **{math.exp(real_loss):.1f}**, "
            f"só sintéticas **{math.exp(synth_loss):.1f}**.\n",
            f"- Geração desktop: {gen_ms:.0f} ms/frase; sweep de temperatura "
            f"(aceitas/100): " +
            ", ".join(f"{k}={v['aceitas']} ({v['unicas']} únicas)"
                      for k, v in sweep.items()) + ".\n",
            "- Segurança: números viram `<num>`; geração com dígito/repetição é "
            "descartada no app; fatos vêm das ferramentas internas.\n",
            "\n## Amostras geradas\n",
        ]
        for topic, s in samples:
            lines.append(f"- [{topic}] {s}\n")
        with open(REPORT_PATH, "w", encoding="utf-8") as fh:
            fh.writelines(lines)
        print(f"[gen14] relatório em {REPORT_PATH}", flush=True)


if __name__ == "__main__":
    main()
