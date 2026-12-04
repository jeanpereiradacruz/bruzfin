#!/usr/bin/env bash
# Restaura um backup do PostgreSQL de produção (KAN-37). Apaga o conteúdo atual dos bancos.
#
#   restore.sh --confirmar [daily/<data> | weekly/<data> | monthly/<data>]    (padrão: o diário mais novo)
#   restore.sh --listar
#
# Precisa da chave PRIVADA do age em BACKUP_AGE_IDENTITY (arquivo). Ela não mora na VM: copie para lá só
# durante a restauração e apague depois (veja infra/README.md). O PostgreSQL alvo é o do compose de
# produção, com os papéis bruzfin e keycloak já criados pelo init (volume novo ou o atual).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source-path=SCRIPTDIR
source "$here/lib.sh"

require_env BACKUP_COMPOSE_FILE BACKUP_COMPOSE_ENV_FILE \
  BACKUP_S3_ENDPOINT BACKUP_S3_BUCKET BACKUP_S3_ACCESS_KEY_ID BACKUP_S3_SECRET_ACCESS_KEY

work="$(mktemp -d "${TMPDIR:-/tmp}/bruzfin-restore.XXXXXX")"
trap 'rm -rf "$work"' EXIT

list_complete() {
  # Só pastas com MANIFEST (backup completo), da mais nova para a mais antiga.
  # shellcheck disable=SC2016 # o script roda no sh do container do rclone
  rclone_sh "$work" '
    for prefix in daily weekly monthly; do
      rclone lsf --recursive --files-only --include "*/MANIFEST" "backup:$BUCKET/$prefix/" \
        | sed "s#/MANIFEST\$##; s#^#$prefix/#"
    done
  ' | sort -t/ -k2 -r
}

case "${1:-}" in
  --listar)
    list_complete
    exit 0
    ;;
  --confirmar) ;;
  *)
    echo "uso: $0 --confirmar [daily/<data>|weekly/<data>|monthly/<data>]  |  $0 --listar" >&2
    echo "A restauração APAGA o conteúdo atual dos bancos ${DATABASES[*]}." >&2
    exit 2
    ;;
esac
require_env BACKUP_AGE_IDENTITY
[[ -r "$BACKUP_AGE_IDENTITY" ]] || { echo "erro: não consigo ler $BACKUP_AGE_IDENTITY" >&2; exit 2; }

backup="${2:-}"
if [[ -z "$backup" ]]; then
  backup="$(list_complete | grep '^daily/' | head -n 1 || true)"
  [[ -n "$backup" ]] || { echo "erro: nenhum backup completo em daily/" >&2; exit 1; }
fi
[[ "$backup" =~ ^(daily|weekly|monthly)/[0-9TZ-]+$ ]] || { echo "erro: backup inválido: $backup" >&2; exit 2; }

log "baixando $backup"
# shellcheck disable=SC2016 # o script roda no sh do container do rclone
rclone_sh "$work" 'rclone copy "backup:$BUCKET/$1" /data/backup' "$backup"
[[ -f "$work/backup/MANIFEST" ]] || { echo "erro: $backup não tem MANIFEST (backup incompleto)" >&2; exit 1; }
(cd "$work/backup" && sha256sum --quiet --strict --check MANIFEST) \
  || { echo "erro: os arquivos de $backup não batem com o MANIFEST" >&2; exit 1; }
# Confere se a chave abre tudo ANTES de mexer no banco.
for database in "${DATABASES[@]}"; do
  age --decrypt --identity "$BACKUP_AGE_IDENTITY" "$work/backup/$database.dump.age" > /dev/null \
    || { echo "erro: a chave não abre $database.dump.age" >&2; exit 1; }
done

log "parando API e Keycloak"
compose stop api keycloak > /dev/null 2>&1 || true

for database in "${DATABASES[@]}"; do
  log "restaurando $database"
  # Banco recriado vazio, com o dono certo; o conteúdo é criado já como o papel dono (sem superusuário).
  compose exec -T postgres psql -v ON_ERROR_STOP=1 -U postgres -d postgres -q \
    -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$database' AND pid <> pg_backend_pid()" \
    -c "DROP DATABASE IF EXISTS $database" \
    -c "CREATE DATABASE $database OWNER $database" \
    -c "REVOKE ALL ON DATABASE $database FROM PUBLIC" > /dev/null
  age --decrypt --identity "$BACKUP_AGE_IDENTITY" "$work/backup/$database.dump.age" \
    | compose exec -T postgres pg_restore -U postgres --dbname="$database" --role="$database" \
        --no-owner --exit-on-error --single-transaction
done

log "subindo API e Keycloak"
compose start keycloak api > /dev/null 2>&1 || true
log "restauração de $backup concluída"
