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
  docker compose -p "${BACKUP_COMPOSE_PROJECT:-bruzfin-prod}" \
    --env-file "${BACKUP_COMPOSE_ENV_FILE}" -f "${BACKUP_COMPOSE_FILE}" "$@"
}

# Destino do backup (BACKUP_DESTINATION):
#   s3    (padrão) bucket privado por API S3 (Oracle Object Storage, Cloudflare R2...): BACKUP_S3_*
#   local pasta em outro disco ou pendrive (BACKUP_LOCAL_DIR). A pasta precisa ter o arquivo
#         .bruzfin-backup: se o disco não estiver montado, o backup falha em vez de gravar no disco errado.
# Nos dois casos o layout é <destino>/bruzfin-backup/{daily,weekly,monthly}/<data>/.
check_destination() {
  case "${BACKUP_DESTINATION:-s3}" in
    s3)
      require_env BACKUP_S3_ENDPOINT BACKUP_S3_BUCKET BACKUP_S3_ACCESS_KEY_ID BACKUP_S3_SECRET_ACCESS_KEY
      ;;
    local)
      require_env BACKUP_LOCAL_DIR
      if [[ ! -f "$BACKUP_LOCAL_DIR/.bruzfin-backup" ]]; then
        echo "erro: $BACKUP_LOCAL_DIR/.bruzfin-backup não existe (disco do backup não montado?)" >&2
        exit 1
      fi
      ;;
    *)
      echo "erro: BACKUP_DESTINATION deve ser s3 ou local" >&2
      exit 2
      ;;
  esac
}

# rclone num container, com o destino como remoto "backup:" e a pasta raiz em $BUCKET. As chaves do S3
# vão por variável de ambiente (nunca na linha de comando).
# $1: pasta local montada em /data; $2: script sh; o resto: argumentos dele.
rclone_sh() {
  local data_dir="$1" script="$2"
  shift 2
  local destination=()
  if [[ "${BACKUP_DESTINATION:-s3}" == local ]]; then
    destination=(-v "$BACKUP_LOCAL_DIR:/backup"
      -e RCLONE_CONFIG_BACKUP_TYPE=alias -e RCLONE_CONFIG_BACKUP_REMOTE=/backup -e BUCKET=bruzfin-backup)
  else
    destination=(-e RCLONE_CONFIG_BACKUP_TYPE=s3
      -e RCLONE_CONFIG_BACKUP_PROVIDER=Other
      -e RCLONE_CONFIG_BACKUP_ENDPOINT="$BACKUP_S3_ENDPOINT"
      -e RCLONE_CONFIG_BACKUP_REGION="${BACKUP_S3_REGION:-}"
      -e RCLONE_CONFIG_BACKUP_FORCE_PATH_STYLE=true
      -e RCLONE_CONFIG_BACKUP_NO_CHECK_BUCKET=true
      -e RCLONE_CONFIG_BACKUP_ACCESS_KEY_ID
      -e RCLONE_CONFIG_BACKUP_SECRET_ACCESS_KEY
      -e BUCKET="$BACKUP_S3_BUCKET")
  fi
  RCLONE_CONFIG_BACKUP_ACCESS_KEY_ID="${BACKUP_S3_ACCESS_KEY_ID:-}" \
  RCLONE_CONFIG_BACKUP_SECRET_ACCESS_KEY="${BACKUP_S3_SECRET_ACCESS_KEY:-}" \
    docker run --rm --network host --user "$(id -u):$(id -g)" \
      -v "$data_dir:/data" -e HOME=/tmp -e RCLONE_CONFIG=/dev/null \
      "${destination[@]}" \
      -e KEEP_DAILY="${BACKUP_KEEP_DAILY:-7}" \
      -e KEEP_WEEKLY="${BACKUP_KEEP_WEEKLY:-4}" \
      -e KEEP_MONTHLY="${BACKUP_KEEP_MONTHLY:-3}" \
      --entrypoint sh "$RCLONE_IMAGE" -euc "$script" rclone "$@"
}

# shellcheck disable=SC2034 # usado por backup.sh e restore.sh
DATABASES=(bruzfin keycloak)
