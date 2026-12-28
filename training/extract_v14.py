#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Meu Bolso v14 — extração em escala das bases públicas licenciadas.

Lê os parquets em training/data/raw_v14/ (baixados do Hugging Face),
filtra português/qualidade/PII/toxicidade, deduplica por hash e grava:
  data/real_conversations_v14.jsonl  (pares user/assistant)
  data/real_texts_v14.jsonl          (parágrafos)
  data/extract_v14_stats.json        (contagens por fonte)
Requer pyarrow (PYTHONPATH=$HOME/.local/lib/python3.12/site-packages).
Licenças: ver data/SOURCES.md. Nenhum texto verbatim vai para o APK;
só derivados (BPE, embeddings, pesos).
"""
import hashlib
import json
import os
import re
import sys
import time
from collections import Counter

import pyarrow.parquet as pq

BASE = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.join(BASE, "data", "raw_v14")
OUT_CONV = os.path.join(BASE, "data", "real_conversations_v14.jsonl")
OUT_TEXT = os.path.join(BASE, "data", "real_texts_v14.jsonl")
STATS = os.path.join(BASE, "data", "extract_v14_stats.json")

PT_STOP = set("de a o que e do da em um para com não uma os no se na por mais as dos como mas foi ao ele das tem à seu sua ou ser quando muito há nos já está eu também só pelo pela até isso ela entre era depois sem mesmo aos ter seus quem nas me esse eles estão você tinha foram essa num nem suas meu às minha têm numa pelos elas havia seja qual será nós tenho lhe deles essas esses pelas este fosse dele tu te vocês vos lhes meus minhas teu tua teus tuas nosso nossa nossos nossas dela delas esta estes estas aquele aquela aqueles aquelas isto aquilo estou está estamos estão estive esteve estivemos estiveram".split())
EN_STOP = set("the of and to in is you that it he was for on are as with his they i at be this have from or one had by word but not what all were we when your can said there use an each which she do how their if will up other about out many then them these so some her would make like him into time has look two more write go see number no way could people my than first water been call who oil its now find long down day did get come made may part".split())
WORD_RE = re.compile(r"[a-zà-ÿ]+")
BAD_RE = re.compile(r"https?://|www\.|[\w.+-]+@[\w-]+\.[\w.]+|\b\d{3}\.\d{3}\.\d{3}-\d{2}\b|```|\b\d{4,5}-\d{4}\b")
TOXIC = ["porra", "caralho", "merda", "puta que", "viado", "macaco preto", "mata ele", "se mata"]
FINANCE = ["dinheiro", "gasto", "orçamento", "boleto", "pix", "mercado", "aluguel",
           "salário", "cartão", "fatura", "economia", "poupança", "investimento",
           "dívida", "juros", "conta", "preço", "compra", "venda", "banco"]


def is_pt(text):
    words = WORD_RE.findall(text.lower())
    if len(words) < 4:
        return False
    pt = sum(1 for w in words if w in PT_STOP)
    en = sum(1 for w in words if w in EN_STOP)
    return pt >= 2 and pt >= en


def clean(text):
    if not text:
        return ""
    t = text.replace("\r", " ")
    t = re.sub(r"\*\*([^*]+)\*\*", r"\1", t)
    t = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", t)
    t = t.replace("`", "")
    t = re.sub(r"[ \t]+", " ", t)
    t = re.sub(r"\n{3,}", "\n\n", t)
    return t.strip()


def truncate_sent(text, limit):
    if len(text) <= limit:
        return text
    cut = text[:limit]
    m = list(re.finditer(r"[.!?]\s", cut))
    if m and m[-1].start() > limit * 0.4:
        return cut[:m[-1].start() + 1].strip()
    return ""


def ok_text(t, lo, hi):
    if not (lo <= len(t) <= hi):
        return False
    if BAD_RE.search(t):
        return False
    low = t.lower()
    if any(x in low for x in TOXIC):
        return False
    symbols = sum(1 for c in t if not c.isalnum() and c not in " .,;:!?()%-–—'\"")
    if symbols / max(1, len(t)) > 0.08:
        return False
    return is_pt(t)


class Sink:
    def __init__(self, path, cap):
        self.fh = open(path, "w", encoding="utf-8")
        self.cap = cap
        self.n = 0
        self.tokens = 0
        self.seen = set()
        self.per_source = Counter()
        self.finance = 0

    def add(self, source, license_, obj, key_text):
        if self.n >= self.cap:
            return False
        h = hashlib.sha1(re.sub(r"\s+", " ", key_text.lower()).encode()).hexdigest()
        if h in self.seen:
            return False
        self.seen.add(h)
        obj = dict(obj)
        obj["source"] = source
        obj["license"] = license_
        self.fh.write(json.dumps(obj, ensure_ascii=False) + "\n")
        self.n += 1
        self.tokens += len(WORD_RE.findall(key_text.lower()))
        self.per_source[source] += 1
        low = key_text.lower()
        if any(w in low for w in FINANCE):
            self.finance += 1
        return True

    def full(self):
        return self.n >= self.cap

    def close(self):
        self.fh.close()


def pairs_from_messages(msgs):
    out = []
    last_user = None
    for m in msgs or []:
        role = m.get("role")
        content = clean(m.get("content") or "")
        if role == "user":
            last_user = content
        elif role == "assistant" and last_user:
            out.append((last_user, content))
            last_user = None
    return out


def add_pair(sink, source, license_, user, assistant):
    user = clean(user)
    assistant = truncate_sent(clean(assistant), 600)
    if not assistant:
        return
    if ok_text(user, 8, 400) and ok_text(assistant, 20, 600):
        sink.add(source, license_, {"user": user, "assistant": assistant},
                 user + " ||| " + assistant)


def process_messages_file(fname, source, license_, sink, stride=1, score_min=None):
    path = os.path.join(RAW, fname)
    if not os.path.exists(path):
        print(f"[skip] {fname} ausente")
        return 0
    pf = pq.ParquetFile(path)
    total = pf.metadata.num_rows
    read = 0
    idx = 0
    cols = [c for c in ("messages", "conversations", "instruct_score") if c in pf.schema_arrow.names]
    for batch in pf.iter_batches(batch_size=2000, columns=cols):
        for row in batch.to_pylist():
            idx += 1
            if stride > 1 and idx % stride != 0:
                continue
            read += 1
            if score_min is not None:
                s = row.get("instruct_score")
                if s is not None and s < score_min:
                    continue
            msgs = row.get("messages") or row.get("conversations")
            for u, a in pairs_from_messages(msgs):
                add_pair(sink, source, license_, u, a)
            if sink.full():
                print(f"[{source}] teto atingido")
                return total
        if idx % 100000 < 2000:
            print(f"[{source}] {idx:,}/{total:,} linhas, mantidos {sink.n:,}")
    print(f"[{source}] fim: {total:,} linhas no arquivo, lidas {read:,}, mantidos {sink.n:,}")
    return total


def main():
    t0 = time.time()
    conv = Sink(OUT_CONV, cap=320_000)
    texts = Sink(OUT_TEXT, cap=160_000)
    rows_total = {}

    # Gigaverbo general: 2 shards baixados (~824 mil linhas), stride 2
    conv.cap = 110_000
    rows_total["gigaverbo0"] = process_messages_file(
        "gigaverbo.parquet", "Polygl0t/gigaverbo-v2-sft (general)", "apache-2.0",
        conv, stride=2, score_min=3.0)
    conv.cap = 220_000
    rows_total["gigaverbo2"] = process_messages_file(
        "gigaverbo2.parquet", "Polygl0t/gigaverbo-v2-sft (general)", "apache-2.0",
        conv, stride=2, score_min=3.0)
    # Aira português: todas as 50 mil conversas
    conv.cap = 265_000
    rows_total["aira"] = process_messages_file(
        "aira.parquet", "nicholasKluge/instruct-aira-dataset-v3 (portuguese)",
        "apache-2.0", conv)
    # Wiki-Chat-PT: todas
    conv.cap = 295_000
    rows_total["wikichat"] = process_messages_file(
        "wikichat.parquet", "Antonio23AI/Wiki-Chat-PT", "cc-by-sa-4.0", conv)
    conv.cap = 320_000
    # Orca-math: teto menor (domínio estreito)
    path = os.path.join(RAW, "orca.parquet")
    if os.path.exists(path):
        pf = pq.ParquetFile(path)
        rows_total["orca"] = pf.metadata.num_rows
        before = conv.n
        idx = 0
        for batch in pf.iter_batches(batch_size=2000):
            for row in batch.to_pylist():
                idx += 1
                if idx % 2:
                    continue
                add_pair(conv, "rhaymison/orca-math-portuguese-64k", "apache-2.0",
                         row.get("question") or "", row.get("answer") or "")
                if conv.n - before >= 25_000 or conv.full():
                    break
            if conv.n - before >= 25_000 or conv.full():
                break
        print(f"[orca] mantidos {conv.n - before:,}")
    # Wikipédia pt: parágrafos
    path = os.path.join(RAW, "wikipedia1.parquet")
    if os.path.exists(path):
        pf = pq.ParquetFile(path)
        rows_total["wikipedia"] = pf.metadata.num_rows
        idx = 0
        for batch in pf.iter_batches(batch_size=1000, columns=["text"]):
            for row in batch.to_pylist():
                idx += 1
                if idx % 2:
                    continue
                body = row.get("text") or ""
                body = re.split(r"\n\s*(Ver também|Referências|Ligações externas|Bibliografia)\b", body)[0]
                for para in body.split("\n"):
                    para = truncate_sent(clean(para), 900)
                    if para and ok_text(para, 140, 900):
                        texts.add("wikimedia/wikipedia (20231101.pt)",
                                  "cc-by-sa-3.0/gfdl", {"text": para}, para)
                        break  # 1 parágrafo por artigo: diversidade > volume
                if texts.full():
                    break
            if idx % 50000 < 1000:
                print(f"[wikipedia] {idx:,}/{rows_total['wikipedia']:,}, mantidos {texts.n:,}")
            if texts.full():
                break
        print(f"[wikipedia] mantidos {texts.n:,}")

    conv.close()
    texts.close()
    stats = {
        "rows_in_files": rows_total,
        "conversations_kept": conv.n,
        "conversation_tokens_words": conv.tokens,
        "conversations_per_source": dict(conv.per_source),
        "conversations_finance_keyword": conv.finance,
        "texts_kept": texts.n,
        "text_tokens_words": texts.tokens,
        "texts_per_source": dict(texts.per_source),
        "total_items": conv.n + texts.n,
        "total_tokens_words": conv.tokens + texts.tokens,
        "seconds": round(time.time() - t0, 1),
    }
    with open(STATS, "w", encoding="utf-8") as fh:
        json.dump(stats, fh, ensure_ascii=False, indent=2)
    print(json.dumps(stats, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
