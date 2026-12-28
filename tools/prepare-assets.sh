#!/usr/bin/env bash
# Restaura os assets binários (fonte Sora, pesos do modelo e PNGs do
# launcher) a partir das cópias em base64 de assets-encoded/.
#
# Por que base64? O envio inicial ao GitHub foi feito por um caminho que
# só aceita arquivos de texto. Guardar os binários codificados garante que
# um clone tenha tudo que o build precisa, sem depender de download.
# Depois de decodificar, cada arquivo é conferido contra o SHA-256
# registrado em assets-encoded/SHA256SUMS.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

command -v python3 >/dev/null || { echo "python3 é necessário para decodificar os assets." >&2; exit 1; }

python3 - <<'PY'
import base64, hashlib, os, sys

ok = True
for line in open("assets-encoded/SHA256SUMS", encoding="utf-8"):
    expected, path = line.split()
    encoded = f"assets-encoded/{path}.b64"
    data = base64.b64decode(open(encoded, "rb").read())
    digest = hashlib.sha256(data).hexdigest()
    if digest != expected:
        print(f"hash não bate: {path}", file=sys.stderr)
        ok = False
        continue
    os.makedirs(os.path.dirname(path), exist_ok=True)
    # Só escreve se mudou, para não sujar o cache do build à toa.
    if not os.path.exists(path) or open(path, "rb").read() != data:
        open(path, "wb").write(data)
    print(f"ok {path}")
sys.exit(0 if ok else 1)
PY
