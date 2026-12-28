#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Meu Bolso v13 — mini modelo de linguagem neural generativo (GRU) em NumPy.

Sem PyTorch neste ambiente (instalação falhou por proxy/espaço), então o
treino é BPTT manual vetorizado em NumPy puro, com checagem numérica de
gradiente (--gradcheck). Arquitetura: embedding 64 -> GRU hidden 128 ->
projeção para vocabulário de palavras (~2,2k). Poucos milhões? Não: ~0,5M
parâmetros, quantizados int8 no asset (~0,5 MB), inferência em Java puro.

Corpus: respostas sintéticas próprias do domínio (templates composicionais
com slots de sinônimos/aberturas/fechamentos) + respostas/textos reais das
bases públicas baixadas em training/data/ (licenças em data/SOURCES.md),
filtrados. Números viram <num>: o generativo NUNCA produz valor factual;
no app ele só compõe linguagem (abertura, explicação, sugestão, conversa),
com slots verificados injetados pelas ferramentas internas, e qualquer
geração com dígito/repetição/incoerência é descartada (fallback composicional).

Formato do asset (big-endian, lido por GenerativeBrain.java):
  magic "BGEN", u8 versao=1, u32 vocabSize, u16 embDim, u16 hidden,
  vocabulário (u16 len + utf8 por token, id=ordem),
  matrizes int8 com f32 escala por matriz, nesta ordem:
  E (vocab x emb), W (emb x 3H), U (H x 3H), b (3H, f32 cru),
  V (H x vocab), bv (vocab, f32 cru).
  Ordem dos gates: z, r, n (convenção PyTorch GRU).
"""
import json
import math
import os
import random
import re
import struct
import sys
import time
from collections import Counter

import numpy as np

SEED = 20261228
BASE = os.path.dirname(os.path.abspath(__file__))
DATA_DIR = os.path.join(BASE, "data")
MODEL_PATH = os.path.join(BASE, "..", "assets", "model", "generative.bin")
REPORT_PATH = os.path.join(BASE, "GENERATIVE_REPORT.md")

EMB = 64
HID = 128
VOCAB_MAX = 2200
SEQ = 36
BATCH = 32

SPECIALS = ["<pad>", "<unk>", "<bos>", "<eos>", "<num>",
            "<topico_social>", "<topico_financas>", "<topico_geral>",
            "<topico_motivacao>", "<topico_explicacao>"]

# ---------------------------------------------------------------- corpus próprio
# Frases de resposta do assistente, composicionais: abertura x núcleo x fecho.
OPENERS = ["", "Olha, ", "Então, ", "Boa pergunta. ", "Vamos lá: ",
           "Pensando bem, ", "Na prática, ", "Sendo direto: ", "Repara: ",
           "Isso aí. ", "Fechado. ", "Beleza. "]
CLOSERS = ["", " Quer que eu detalhe?", " Posso te mostrar os números.",
           " A gente acompanha junto.", " Sem pressa, um passo de cada vez.",
           " Me fala se fizer sentido pra você.", " Tô aqui pra isso.",
           " Quer montar um plano rápido?", " Isso muda o jogo no fim do mês."]

CORES = {
"social": [
 "tudo certo por aqui, de olho nos seus números e torcendo pelo seu bolso",
 "que bom te ver por aqui, seu dinheiro agradece a atenção",
 "estou bem, rodando aqui no seu aparelho e aprendendo com seus lançamentos",
 "a gente forma uma boa dupla: você lança, eu organizo e aviso",
 "pode perguntar sem cerimônia, eu respondo com os seus dados reais",
 "conversar sobre dinheiro sem vergonha é o primeiro passo pra sobrar",
 "seu bolso tem conserto, e a gente conserta junto, mês a mês",
 "cada lançamento que você faz me deixa mais esperto sobre seus hábitos",
 "não existe pergunta boba sobre dinheiro, existe conta que a gente não viu",
 "o importante é você saber pra onde o dinheiro vai, o resto a gente ajusta",
],
"motivacao": [
 "guardar um pouquinho toda semana vale mais que guardar muito uma vez só",
 "disciplina é fazer o combinado mesmo no mês apertado, nem que seja pouco",
 "o hábito de olhar o extrato toda semana já muda seu comportamento",
 "meta boa é meta que cabe no seu mês de verdade, sem fantasia",
 "você não precisa cortar tudo, precisa escolher onde o dinheiro rende alegria",
 "quem sabe pra onde o dinheiro vai decide melhor onde ele fica",
 "um mês de cada vez: fecha esse no azul e o próximo fica mais fácil",
 "reserva de emergência é liberdade de dizer não quando precisa",
 "o eu do futuro agradece cada real guardado hoje, pode acreditar",
 "começar pequeno é começar, e começar é o que separa plano de sonho",
 "seu progresso aparece nos números, mesmo quando parece devagar",
 "tropeçou num mês, levanta no outro: o plano continua de pé",
],
"financas": [
 "custo fixo é o que se repete todo mês, tipo aluguel, luz e internet",
 "caixinha é dinheiro separado com objetivo, fora do saldo do dia a dia",
 "meta mensal é quanto você quer que sobre depois de entradas e gastos",
 "juros compostos fazem o dinheiro guardado trabalhar por você com o tempo",
 "quem paga juros todo mês trabalha para o banco, quem guarda faz o contrário",
 "orçamento bom não é prisão, é mapa: mostra onde dá pra gastar sem culpa",
 "gasto pequeno repetido todo dia vira gasto grande no fim do mês",
 "antes de comprar por impulso, espera um dia e vê se ainda faz sentido",
 "comparar preço por quilo no mercado economiza mais que caçar promoção",
 "cartão de crédito não é renda extra, é empréstimo com data pra pagar",
 "pagar a fatura inteira evita o juro mais caro que existe no Brasil",
 "anotar gasto na hora evita aquela surpresa de fim de mês",
 "separar o dinheiro das contas fixas assim que recebe protege o mês",
 "promoção de verdade é quando você já ia comprar e pagou menos",
 "assinatura esquecida é vazamento silencioso no orçamento",
 "comprar à vista com desconto costuma ganhar de parcelar sem desconto",
 "emergência não avisa, por isso a reserva vem antes do luxo",
 "renda extra ajuda, mas quem segura o mês é o gasto controlado",
 "mercado com lista gasta menos que mercado com fome e sem lista",
 "delivery toda semana pode custar uma caixinha inteira no ano",
],
"explicacao": [
 "eu olho seus lançamentos, somo por categoria e comparo com os meses anteriores",
 "minha conta é simples: entradas menos gastos, separado por categoria e pessoa",
 "quando você pergunta, eu consulto seu extrato de verdade, não chuto número",
 "eu aprendo com suas correções aqui no aparelho, sem mandar nada pra fora",
 "minha memória guarda seus planos e eu retomo o assunto quando faz sentido",
 "os gráficos mostram o ritmo: dia da semana, semana do mês e categoria",
 "se eu não tiver certeza do que você quis dizer, pergunto em vez de inventar",
 "número que eu falo vem do seu lançamento, sempre dá pra conferir no extrato",
 "eu junto saldo, custos fixos e caixinhas pra responder se cabe uma compra",
 "planejamento bom junta data, valor e ritmo mensal que cabe no seu bolso",
],
"geral": [
 "organização financeira é menos sobre matemática e mais sobre hábito",
 "dinheiro bem cuidado compra tempo, e tempo é o bem mais caro",
 "planejar não tira a graça, só tira o susto",
 "quem conhece os próprios números negocia melhor qualquer compra",
 "pequenas decisões repetidas constroem resultados grandes",
],
}
SYN_SWAPS = [("você", "tu"), ("a gente", "nós"), ("bolso", "orçamento"),
             ("dinheiro", "grana"), ("mês", "mês mesmo"), ("guardar", "separar"),
             ("gasto", "gasto do dia a dia")]


def synthetic_corpus(rng, per_topic=2600):
    out = []
    for topic, cores in CORES.items():
        seen = set()
        tries = 0
        while len(seen) < per_topic and tries < per_topic * 30:
            tries += 1
            text = rng.choice(OPENERS) + rng.choice(cores) + rng.choice(CLOSERS)
            if rng.random() < 0.35:
                a, b = rng.choice(SYN_SWAPS)
                text = text.replace(a, b, 1)
            if rng.random() < 0.25:  # duas frases encadeadas
                text = text.rstrip(".") + ". " + rng.choice(cores).capitalize() + "."
            text = text.strip()
            if not text.endswith((".", "?", "!")):
                text += "."
            if text in seen:
                continue
            seen.add(text)
            out.append((topic, text))
    return out


TOKEN_RE = re.compile(r"<[a-z_]+>|[a-zà-ÿ]+|\d+(?:[.,]\d+)?|[.,?!:;]")


def tokenize(text):
    toks = TOKEN_RE.findall(text.lower())
    return ["<num>" if t[0].isdigit() else t for t in toks]


def load_real():
    conv, texts = [], []
    p = os.path.join(DATA_DIR, "real_conversations.jsonl")
    if os.path.exists(p):
        for line in open(p, encoding="utf-8"):
            try:
                d = json.loads(line)
            except Exception:
                continue
            a = (d.get("assistant") or "").strip()
            if 30 <= len(a) <= 420:
                conv.append(a)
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
                    texts.append(sent.strip())
    return conv, texts


def build_corpus():
    rng = random.Random(SEED)
    seqs = []  # (topic, text, origin)
    for topic, text in synthetic_corpus(rng):
        seqs.append((topic, text, "sintetico"))
    conv, texts = load_real()
    rng.shuffle(conv)
    rng.shuffle(texts)
    # reais: conversa vira tópico geral/social; texto corrido, geral.
    # Cap para o domínio financeiro não ser afogado por texto genérico.
    for a in conv[:9000]:
        seqs.append(("geral", a, "real_conversa"))
    for t in texts[:9000]:
        seqs.append(("geral", t, "real_texto"))
    rng.shuffle(seqs)
    return seqs, len(conv), len(texts)


# ---------------------------------------------------------------- GRU NumPy
class GRU:
    def __init__(self, vocab, emb=EMB, hid=HID, rng=None):
        rng = rng or np.random.default_rng(SEED)
        s = lambda *shape: (rng.standard_normal(shape) *
                            math.sqrt(1.0 / shape[0])).astype(np.float32)
        self.E = s(vocab, emb)
        self.W = s(emb, 3 * hid)
        self.U = s(hid, 3 * hid)
        self.b = np.zeros(3 * hid, np.float32)
        self.V = s(hid, vocab)
        self.bv = np.zeros(vocab, np.float32)
        self.hid = hid
        self.params = [self.E, self.W, self.U, self.b, self.V, self.bv]

    def forward(self, x, y, train=True):
        """x,y: (B,T) ids. Retorna loss média e cache p/ backward."""
        B, T = x.shape
        H = self.hid
        hs = [np.zeros((B, H), np.float32)]
        cache = []
        loss = 0.0
        count = 0
        for t in range(T):
            emb = self.E[x[:, t]]                       # (B,emb)
            xw = emb @ self.W + self.b                  # (B,3H)
            hu = hs[-1] @ self.U                        # (B,3H)
            z = 1 / (1 + np.exp(-(xw[:, :H] + hu[:, :H])))
            r = 1 / (1 + np.exp(-(xw[:, H:2*H] + hu[:, H:2*H])))
            n = np.tanh(xw[:, 2*H:] + r * hu[:, 2*H:])
            h = (1 - z) * n + z * hs[-1]
            logits = h @ self.V + self.bv               # (B,vocab)
            logits -= logits.max(axis=1, keepdims=True)
            exp = np.exp(logits)
            probs = exp / exp.sum(axis=1, keepdims=True)
            tgt = y[:, t]
            mask = tgt != 0
            loss += -np.log(probs[np.arange(B), tgt] + 1e-9)[mask].sum()
            count += mask.sum()
            cache.append((x[:, t], emb, hs[-1], z, r, n, hu, probs, tgt, mask))
            hs.append(h)
        return loss / max(1, count), cache, count

    def backward(self, cache, count):
        H = self.hid
        grads = [np.zeros_like(p) for p in self.params]
        gE, gW, gU, gb, gV, gbv = grads
        dh_next = None
        for (xt, emb, h_prev, z, r, n, hu, probs, tgt, mask) in reversed(cache):
            B = len(xt)
            dlogits = probs.copy()
            dlogits[np.arange(B), tgt] -= 1.0
            dlogits[~mask] = 0.0
            dlogits /= count
            h = (1 - z) * n + z * h_prev
            gV += h.T @ dlogits
            gbv += dlogits.sum(axis=0)
            dh = dlogits @ self.V.T
            if dh_next is not None:
                dh = dh + dh_next
            dn = dh * (1 - z)
            dz = dh * (n - h_prev) * -1.0
            dh_prev = dh * z
            dn_raw = dn * (1 - n * n)
            dr = dn_raw * hu[:, 2*H:]
            dhu = np.empty_like(hu)
            dhu[:, 2*H:] = dn_raw * r
            dr_raw = dr * r * (1 - r)
            dz_raw = dz * z * (1 - z)
            dhu[:, :H] = dz_raw
            dhu[:, H:2*H] = dr_raw
            dxw = np.empty_like(hu)
            dxw[:, :H] = dz_raw
            dxw[:, H:2*H] = dr_raw
            dxw[:, 2*H:] = dn_raw
            gW += emb.T @ dxw
            gb += dxw.sum(axis=0)
            demb = dxw @ self.W.T
            np.add.at(gE, xt, demb)
            gU += h_prev.T @ dhu
            dh_prev = dh_prev + dhu @ self.U.T
            dh_next = dh_prev
        return grads


def gradcheck():
    rng = np.random.default_rng(0)
    m = GRU(23, emb=5, hid=7, rng=rng)
    m.params = [p.astype(np.float64) for p in m.params]
    m.E, m.W, m.U, m.b, m.V, m.bv = m.params
    x = rng.integers(1, 23, size=(3, 6))
    y = rng.integers(1, 23, size=(3, 6))
    loss, cache, count = m.forward(x, y)
    grads = m.backward(cache, count)
    eps = 1e-5
    worst = 0.0
    for pi, p in enumerate(m.params):
        idxs = [tuple(rng.integers(0, s) for s in p.shape) for _ in range(6)]
        for idx in idxs:
            old = p[idx]
            p[idx] = old + eps
            lp, _, _ = m.forward(x, y)
            p[idx] = old - eps
            lm, _, _ = m.forward(x, y)
            p[idx] = old
            num = (lp - lm) / (2 * eps)
            ana = grads[pi][idx]
            denom = max(1e-6, abs(num) + abs(ana))
            worst = max(worst, abs(num - ana) / denom)
    print(f"gradcheck: erro relativo máximo {worst:.2e}")
    return worst < 0.02


def encode_seqs(seqs, vocab):
    out = []
    for topic, text, origin in seqs:
        ids = [2, vocab[f"<topico_{topic}>"]]
        ids += [vocab.get(t, 1) for t in tokenize(text)]
        ids.append(3)
        if 6 <= len(ids) <= SEQ + 1:
            out.append((ids, origin))
    return out


def make_batch(encoded, rng):
    picks = [encoded[i] for i in rng.integers(0, len(encoded), size=BATCH)]
    T = max(len(ids) for ids, _ in picks) - 1
    x = np.zeros((BATCH, T), np.int64)
    y = np.zeros((BATCH, T), np.int64)
    for i, (ids, _) in enumerate(picks):
        x[i, :len(ids) - 1] = ids[:-1]
        y[i, :len(ids) - 1] = ids[1:]
    return x, y


def evaluate(model, encoded, batches=40):
    rng = np.random.default_rng(SEED + 5)
    total, count = 0.0, 0
    for _ in range(batches):
        x, y = make_batch(encoded, rng)
        loss, _, c = model.forward(x, y, train=False)
        total += loss * c
        count += c
    return total / count


def generate(model, vocab, inv, topic, seed_words, max_tokens=34,
             temperature=0.85, rng=None):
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
        r = 1 / (1 + np.exp(-(xw[:, H:2*H] + hu[:, H:2*H])))
        n = np.tanh(xw[:, 2*H:] + r * hu[:, 2*H:])
        h = (1 - z) * n + z * h
        if step < len(ids) - 1:
            continue
        logits = (h @ model.V + model.bv)[0].astype(np.float64)
        logits[:5] = -1e9
        logits[3] = logits[3] if len(out) >= 6 else -1e9  # <eos> só após 6
        for tid in range(len(SPECIALS)):
            if tid != 3:
                logits[tid] = -1e9
        # anti-repetição: penaliza tokens já usados 2+ vezes
        for w in set(out):
            if out.count(w) >= 2 and w in vocab:
                logits[vocab[w]] -= 6.0
        logits /= temperature
        logits -= logits.max()
        p = np.exp(logits)
        p /= p.sum()
        # top-k 40
        kth = np.partition(p, -40)[-40]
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


def export(model, vocab):
    inv = [None] * len(vocab)
    for t, i in vocab.items():
        inv[i] = t
    buf = bytearray()
    buf += b"BGEN" + struct.pack(">B I H H", 1, len(vocab), EMB, HID)
    for tok in inv:
        b = tok.encode("utf-8")
        buf += struct.pack(">H", len(b)) + b
    for mat in (model.E, model.W, model.U, model.V):
        scale, q = quantize(mat)
        buf += struct.pack(">f", scale) + q.tobytes()
    buf += model.b.astype(">f4").tobytes()
    buf += model.bv.astype(">f4").tobytes()
    os.makedirs(os.path.dirname(MODEL_PATH), exist_ok=True)
    with open(MODEL_PATH, "wb") as fh:
        fh.write(buf)
    return len(buf)


def main():
    t0 = time.time()
    if "--gradcheck" in sys.argv:
        ok = gradcheck()
        sys.exit(0 if ok else 1)
    seqs, n_conv, n_texts = build_corpus()
    origins = Counter(o for _, _, o in seqs)
    print(f"[gen] corpus: {len(seqs)} sequências {dict(origins)} "
          f"(reais disponíveis: {n_conv} respostas, {n_texts} frases)")
    freq = Counter()
    for _, text, _ in seqs:
        freq.update(tokenize(text))
    vocab = {t: i for i, t in enumerate(SPECIALS)}
    for tok, _ in freq.most_common(VOCAB_MAX - len(SPECIALS)):
        if tok not in vocab:
            vocab[tok] = len(vocab)
    inv = {i: t for t, i in vocab.items()}
    encoded = encode_seqs(seqs, vocab)
    rng_np = np.random.default_rng(SEED)
    order = rng_np.permutation(len(encoded))
    cut = int(len(encoded) * 0.94)
    train = [encoded[i] for i in order[:cut]]
    held = [encoded[i] for i in order[cut:]]
    held_real = [e for e in held if e[1].startswith("real")]
    held_synth = [e for e in held if e[1] == "sintetico"]
    print(f"[gen] vocab {len(vocab)}, treino {len(train)}, held-out {len(held)} "
          f"(real {len(held_real)}, sintético {len(held_synth)})")

    model = GRU(len(vocab))
    params = sum(p.size for p in model.params)
    print(f"[gen] parâmetros: {params:,}")
    m_adam = [np.zeros_like(p) for p in model.params]
    v_adam = [np.zeros_like(p) for p in model.params]
    steps = int(os.environ.get("GEN_STEPS", "2600"))
    lr = 0.004
    for step in range(1, steps + 1):
        x, y = make_batch(train, rng_np)
        loss, cache, count = model.forward(x, y)
        grads = model.backward(cache, count)
        norm = math.sqrt(sum(float((g ** 2).sum()) for g in grads))
        if norm > 5.0:
            grads = [g * (5.0 / norm) for g in grads]
        cur_lr = lr * (0.35 if step > steps * 0.75 else 0.65 if step > steps * 0.5 else 1.0)
        for i, p in enumerate(model.params):
            m_adam[i] = 0.9 * m_adam[i] + 0.1 * grads[i]
            v_adam[i] = 0.999 * v_adam[i] + 0.001 * grads[i] ** 2
            mh = m_adam[i] / (1 - 0.9 ** step)
            vh = v_adam[i] / (1 - 0.999 ** step)
            p -= (cur_lr * mh / (np.sqrt(vh) + 1e-8)).astype(np.float32)
        if step % 400 == 0:
            export(model, vocab)  # checkpoint utilizável se o treino for cortado
        if step % 200 == 0:
            hl = evaluate(model, held, batches=16)
            print(f"[gen] passo {step}/{steps} loss {loss:.3f} "
                  f"held-out {hl:.3f} ppl {math.exp(hl):.1f} ({time.time()-t0:.0f}s)")

    held_loss = evaluate(model, held, batches=60)
    real_loss = evaluate(model, held_real, batches=60) if held_real else float("nan")
    synth_loss = evaluate(model, held_synth, batches=60) if held_synth else float("nan")
    size = export(model, vocab)
    print(f"[gen] FINAL held-out loss {held_loss:.3f} ppl {math.exp(held_loss):.1f} | "
          f"real ppl {math.exp(real_loss):.1f} | sintético ppl {math.exp(synth_loss):.1f}")
    print(f"[gen] asset {size:,} bytes, tempo {time.time()-t0:.0f}s")

    samples = []
    rng_g = np.random.default_rng(7)
    for topic, seed in [("social", []), ("motivacao", []), ("financas", []),
                        ("explicacao", []), ("geral", []),
                        ("financas", ["cartão"]), ("motivacao", ["guardar"])]:
        for _ in range(3):
            samples.append((topic, generate(model, vocab, inv, topic, seed, rng=rng_g)))
    for topic, s in samples:
        print(f"  [{topic}] {s}")

    lines = ["# Meu Bolso v13 — modelo generativo (GRU neural local)\n",
             f"- Arquitetura: embedding {EMB} -> GRU hidden {HID} -> vocabulário "
             f"{len(vocab):,} palavras; **{params:,} parâmetros**, int8 no asset "
             f"({size:,} bytes). Treino BPTT manual em NumPy (sem PyTorch no "
             f"ambiente), Adam, {steps} passos, batch {BATCH}, seq até {SEQ}.\n",
             f"- Corpus: {len(seqs):,} sequências {dict(origins)} "
             f"(reais disponíveis após filtro: {n_conv:,} respostas de conversa, "
             f"{n_texts:,} frases de texto; fontes/licenças em data/SOURCES.md).\n",
             f"- Held-out: {len(held):,} sequências nunca treinadas; perplexidade "
             f"geral **{math.exp(held_loss):.1f}**, só reais **{math.exp(real_loss):.1f}**, "
             f"só sintéticas **{math.exp(synth_loss):.1f}**.\n",
             "- Segurança: números viram `<num>` no treino e a geração no app "
             "descarta qualquer saída com dígito, repetição ou token especial; "
             "fatos/valores vêm das ferramentas internas. Não é LLM de "
             "conhecimento geral: é um LM pequeno de domínio.\n",
             "\n## Amostras geradas (temperatura 0,85, top-k 40)\n"]
    for topic, s in samples:
        lines.append(f"- [{topic}] {s}\n")
    with open(REPORT_PATH, "w", encoding="utf-8") as fh:
        fh.writelines(lines)
    print(f"[gen] relatório em {REPORT_PATH}")


if __name__ == "__main__":
    main()
