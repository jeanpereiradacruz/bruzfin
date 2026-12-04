# Funções comuns ao deploy (KAN-36). Carregado por release.sh, deploy.sh e pelo teste.
# shellcheck shell=bash

DEPLOY_COMPOSE_DIR="${DEPLOY_COMPOSE_DIR:-/opt/bruzfin/infra/compose}"
DEPLOY_ENV_FILE="$DEPLOY_COMPOSE_DIR/.env"

log() {
  echo "[$(date -u +%H:%M:%S)] $*"
}

# Valor de uma variável do .env de produção (sem carregar o arquivo inteiro no ambiente).
env_value() {
  grep -E "^$1=" "$DEPLOY_ENV_FILE" | tail -n 1 | cut -d= -f2-
}

# Grava um valor no .env de produção, preservando o resto do arquivo e a permissão 600.
set_env_value() {
  local tmp
  tmp="$(mktemp "$DEPLOY_COMPOSE_DIR/.env.XXXXXX")"
  chmod 600 "$tmp"
  awk -v key="$1" -v value="$2" -F= '
    $1 == key { print key "=" value; found = 1; next }
    { print }
    END { if (!found) print key "=" value }
  ' "$DEPLOY_ENV_FILE" > "$tmp"
  mv "$tmp" "$DEPLOY_ENV_FILE"
}

# docker compose de produção. A tag das imagens vem de BRUZFIN_IMAGE_TAG no ambiente, quando definida
# (o ambiente vale mais que o .env), senão do .env.
compose() {
  local project=()
  [[ -n "${DEPLOY_COMPOSE_PROJECT:-}" ]] && project=(-p "$DEPLOY_COMPOSE_PROJECT")
  docker compose "${project[@]}" --project-directory "$DEPLOY_COMPOSE_DIR" \
    --env-file "$DEPLOY_ENV_FILE" -f "$DEPLOY_COMPOSE_DIR/docker-compose.prod.yml" "$@"
}

image() {
  echo "$(env_value BRUZFIN_IMAGE_REGISTRY)/bruzfin-$1:$2"
}

# A imagem existe localmente ou dá para baixar? (Publicação no GHCR ainda em andamento = não.)
image_available() {
  docker image inspect "$1" > /dev/null 2>&1 || docker pull -q "$1" > /dev/null 2>&1
}
