#!/usr/bin/env bash
# Sobe o proxy nginx de produção com serviços falsos, roda o teste e desmonta (KAN-35).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
compose=(docker compose -f "$here/compose.yml")
trap '"${compose[@]}" down --remove-orphans > /dev/null 2>&1 || true' EXIT

"${compose[@]}" up -d --quiet-pull
"${compose[@]}" exec -T proxy nginx -t
for _ in $(seq 1 30); do
  curl -fs http://127.0.0.1:18090/healthz > /dev/null && break
  sleep 1
done
python3 -I "$here/test_proxy.py" http://127.0.0.1:18090
