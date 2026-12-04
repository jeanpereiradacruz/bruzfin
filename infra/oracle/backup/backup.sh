#!/usr/bin/env bash
# Backup diário do PostgreSQL de produção (KAN-37), rodado pelo timer do systemd na VM.
#
# 1. pg_dump (formato custom) de cada banco, criptografado com age já na saída do pg_dump: o dump
#    aberto nunca vai para o disco. Só a chave pública fica na VM; a privada fica com o usuário.
# 2. Envio para o bucket privado do Object Storage (API S3): daily/<data>/; aos domingos também
#    weekly/<data>/ e no dia 1º também monthly/<data>/. O MANIFEST (sha256 de cada arquivo) vai por
#    último: pasta sem MANIFEST é backup incompleto e a restauração a ignora.
# 3. Retenção: 7 diários, 4 semanais e 3 mensais; os mais antigos são apagados.
#
# Qualquer falha encerra com código diferente de zero: o serviço fica "failed" no systemd e o erro
# aparece em `journalctl -u bruzfin-backup`. Nada de email.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source-path=SCRIPTDIR
source "$here/lib.sh"

require_env BACKUP_COMPOSE_FILE BACKUP_COMPOSE_ENV_FILE BACKUP_AGE_RECIPIENT \
  BACKUP_S3_ENDPOINT BACKUP_S3_BUCKET BACKUP_S3_ACCESS_KEY_ID BACKUP_S3_SECRET_ACCESS_KEY

# BACKUP_NOW (segundos desde 1970) só existe para o teste simular dias diferentes.
now="${BACKUP_NOW:-$(date -u +%s)}"
name="$(date -u -d "@$now" +%Y-%m-%dT%H%M%SZ)"
prefixes=(daily)
[[ "$(date -u -d "@$now" +%u)" == 7 ]] && prefixes+=(weekly)
[[ "$(date -u -d "@$now" +%d)" == 01 ]] && prefixes+=(monthly)

work="$(mktemp -d "${TMPDIR:-/tmp}/bruzfin-backup.XXXXXX")"
trap 'rm -rf "$work"' EXIT
mkdir "$work/$name"

for database in "${DATABASES[@]}"; do
  log "dump de $database"
  compose exec -T postgres pg_dump -U postgres --format=custom --compress=6 --dbname="$database" \
    | age --encrypt --recipient "$BACKUP_AGE_RECIPIENT" --output "$work/$name/$database.dump.age"
  # Um dump vazio indica falha silenciosa; um banco de verdade nunca fica abaixo disso.
  if [[ "$(stat -c %s "$work/$name/$database.dump.age")" -lt 1024 ]]; then
    echo "erro: dump de $database pequeno demais" >&2
    exit 1
  fi
done
(cd "$work/$name" && sha256sum -- *.dump.age > MANIFEST)

log "enviando $name para ${prefixes[*]}"
# shellcheck disable=SC2016 # o script roda no sh do container do rclone
rclone_sh "$work" '
  name="$1"; shift
  keep_for() { case "$1" in daily) echo "$KEEP_DAILY";; weekly) echo "$KEEP_WEEKLY";; monthly) echo "$KEEP_MONTHLY";; esac; }
  for prefix in "$@"; do
    rclone copy --exclude MANIFEST "/data/$name" "backup:$BUCKET/$prefix/$name"
    rclone copyto "/data/$name/MANIFEST" "backup:$BUCKET/$prefix/$name/MANIFEST"
    # Retenção: os nomes são datas UTC, então a ordem alfabética é a cronológica.
    old=$(rclone lsf --dirs-only "backup:$BUCKET/$prefix/" | sort -r | tail -n "+$(($(keep_for "$prefix") + 1))")
    for dir in $old; do
      echo "apagando $prefix/$dir"
      rclone purge "backup:$BUCKET/$prefix/$dir"
    done
  done
' "$name" "${prefixes[@]}"
log "backup $name concluído"
