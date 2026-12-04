#!/usr/bin/env bash
# Sobe o docker-compose.prod.yml com as imagens locais (local/bruzfin-api:teste e local/bruzfin-keycloak:teste),
# roda o smoke test pelo proxy e desmonta tudo (KAN-34). Usado no CI e na máquina local:
#   infra/compose/prod-test/run.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
compose=(docker compose -p bruzfin-prodtest --env-file "$here/test.env" -f "$here/../docker-compose.prod.yml")
email="smoke@bruzfin.test"
password="Smoke12345"

cleanup() {
  if [[ "${1:-0}" != 0 ]]; then
    "${compose[@]}" ps
    "${compose[@]}" logs --tail=80 keycloak api proxy || true
  fi
  "${compose[@]}" down -v --remove-orphans > /dev/null 2>&1 || true
}
trap 'cleanup $?' EXIT

"${compose[@]}" config --quiet
"${compose[@]}" up -d --wait --wait-timeout 300

# Usuário do teste criado por dentro (o console de admin não passa pelo proxy).
kcadm=("${compose[@]}" exec -T keycloak /opt/keycloak/bin/kcadm.sh)
"${kcadm[@]}" config credentials --server http://localhost:8080 --realm master \
  --user admin --password admin-teste > /dev/null
"${kcadm[@]}" create users -r bruzfin -s "username=$email" -s "email=$email" -s firstName=Smoke \
  -s lastName=Teste -s enabled=true -s emailVerified=true > /dev/null
"${kcadm[@]}" set-password -r bruzfin --username "$email" --new-password "$password"

users=$("${kcadm[@]}" get users -r bruzfin --fields username | grep -c '"username"')
if [[ "$users" != 1 ]]; then
  echo "FALHA o realm de produção não deveria trazer usuários de teste (encontrados: $((users - 1)))"
  exit 1
fi

python3 -I "$here/smoke.py" "http://localhost:18080" "$email" "$password"
