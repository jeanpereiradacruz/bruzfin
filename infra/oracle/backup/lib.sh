# Funções comuns ao backup e à restauração (KAN-37). Carregado por backup.sh e restore.sh.
# shellcheck shell=bash

RCLONE_IMAGE="rclone/rclone:1.71.2"

# Falta de configuração derruba o script antes de qualquer coisa.
require_env() {
  local name
  for name in "$@"; do
    if [[ -z "${!name:-}" ]]; then
      echo "erro: defina $name (veja backup.env.example)" >&2
      exit 2
    fi
  done
}

log() {
  echo "[$(date -u +%H:%M:%S)] $*"
}

# docker compose do ambiente de produção.
compose() {
  docker compose -p "${BACKUP_COMPOSE_PROJECT:-bruzfin}" \
    --env-file "${BACKUP_COMPOSE_ENV_FILE}" -f "${BACKUP_COMPOSE_FILE}" "$@"
}

# rclone num container, com o bucket como remoto "backup:". As chaves vão por variável de ambiente
# (nunca na linha de comando). $1: pasta local montada em /data; $2: script sh; o resto: argumentos dele.
rclone_sh() {
  local data_dir="$1" script="$2"
  shift 2
  RCLONE_CONFIG_BACKUP_ACCESS_KEY_ID="$BACKUP_S3_ACCESS_KEY_ID" \
  RCLONE_CONFIG_BACKUP_SECRET_ACCESS_KEY="$BACKUP_S3_SECRET_ACCESS_KEY" \
    docker run --rm --network host --user "$(id -u):$(id -g)" \
      -v "$data_dir:/data" -e HOME=/tmp \
      -e RCLONE_CONFIG_BACKUP_TYPE=s3 \
      -e RCLONE_CONFIG_BACKUP_PROVIDER=Other \
      -e RCLONE_CONFIG_BACKUP_ENDPOINT="$BACKUP_S3_ENDPOINT" \
      -e RCLONE_CONFIG_BACKUP_REGION="${BACKUP_S3_REGION:-}" \
      -e RCLONE_CONFIG_BACKUP_FORCE_PATH_STYLE=true \
      -e RCLONE_CONFIG_BACKUP_NO_CHECK_BUCKET=true \
      -e RCLONE_CONFIG_BACKUP_ACCESS_KEY_ID \
      -e RCLONE_CONFIG_BACKUP_SECRET_ACCESS_KEY \
      -e BUCKET="$BACKUP_S3_BUCKET" \
      -e KEEP_DAILY="${BACKUP_KEEP_DAILY:-7}" \
      -e KEEP_WEEKLY="${BACKUP_KEEP_WEEKLY:-4}" \
      -e KEEP_MONTHLY="${BACKUP_KEEP_MONTHLY:-3}" \
      --entrypoint sh "$RCLONE_IMAGE" -euc "$script" rclone "$@"
}

# Bancos copiados: o da API e o do Keycloak, cada um restaurado com o próprio dono.
# shellcheck disable=SC2034 # usado por backup.sh e restore.sh
DATABASES=(bruzfin keycloak)
