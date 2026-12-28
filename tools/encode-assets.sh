#!/usr/bin/env bash
# Uso do mantenedor: depois de trocar fonte, modelo ou ícone, rode isto
# para atualizar as cópias em base64 e os hashes em assets-encoded/.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

python3 - <<'PY'
import base64, hashlib, os

files = []
for folder in ("assets/fonts", "assets/model"):
    for name in sorted(os.listdir(folder)):
        files.append(f"{folder}/{name}")
for folder in sorted(os.listdir("res")):
    if folder.startswith("mipmap-") and folder != "mipmap-anydpi-v26":
        for name in sorted(os.listdir(f"res/{folder}")):
            files.append(f"res/{folder}/{name}")

lines = []
for path in files:
    data = open(path, "rb").read()
    out = f"assets-encoded/{path}.b64"
    os.makedirs(os.path.dirname(out), exist_ok=True)
    open(out, "wb").write(base64.encodebytes(data))
    lines.append(f"{hashlib.sha256(data).hexdigest()}  {path}")

open("assets-encoded/SHA256SUMS", "w", encoding="utf-8").write("\n".join(lines) + "\n")
print(f"{len(files)} arquivos codificados em assets-encoded/")
PY
