#!/usr/bin/env bash
# Põe no ar as imagens de uma tag e confere se a produção está saudável (KAN-36). Não volta sozinho:
# quem chama (deploy.sh) decide o rollback.
#   release.sh <tag>
#
# Saudável = todos os serviços com healthcheck "healthy" (docker compose up --wait) e, pelo proxy:
# /healthz 200, emissor do realm igual ao endereço público e /api/v1/me pedindo login (401).
# Só depois disso a tag vai para o .env, que assim sempre guarda a última versão boa.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source-path=SCRIPTDIR
source "$here/lib.sh"

tag="${1:?uso: release.sh <tag>}"
[[ "$tag" =~ ^[A-Za-z0-9._-]+$ ]] || { echo "erro: tag inválida: $tag" >&2; exit 2; }

for name in api keycloak; do
  image_available "$(image "$name" "$tag")" || { echo "erro: imagem $(image "$name" "$tag") indisponível" >&2; exit 1; }
done

log "subindo a versão $tag"
BRUZFIN_PROXY_CONFIG_HASH="$(sha256sum "$DEPLOY_COMPOSE_DIR/nginx/bruzfin.conf" | cut -c1-16)"
export BRUZFIN_PROXY_CONFIG_HASH
if ! BRUZFIN_IMAGE_TAG="$tag" compose up -d --wait --wait-timeout "${DEPLOY_WAIT_SECONDS:-300}" --remove-orphans; then
  echo "erro: serviços não ficaram saudáveis com a versão $tag" >&2
  compose ps -a >&2 || true
  exit 1
fi

proxy="http://127.0.0.1:$(env_value BRUZFIN_PROXY_PORT)"
public="$(env_value BRUZFIN_PUBLIC_URL)"
healthy() {
  [[ "$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$proxy/healthz")" == 200 ]] || return 1
  [[ "$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$proxy/api/v1/me")" == 401 ]] || return 1
  [[ "$(curl -fs --max-time 5 "$proxy/realms/bruzfin/.well-known/openid-configuration" \
    | python3 -c 'import json, sys; print(json.load(sys.stdin)["issuer"])' 2> /dev/null)" == "$public/realms/bruzfin" ]]
}
# O nginx leva até 10 s para enxergar os IPs novos dos containers recriados.
for attempt in $(seq 1 15); do
  healthy && break
  if [[ "$attempt" == 15 ]]; then
    echo "erro: pelo proxy, a produção não respondeu como esperado (healthz 200, /api/v1/me 401, emissor $public/realms/bruzfin)" >&2
    exit 1
  fi
  sleep 2
done

set_env_value BRUZFIN_IMAGE_TAG "$tag"
log "versão $tag no ar e saudável"
