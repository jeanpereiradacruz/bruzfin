#!/usr/bin/env bash
# Teste do backup e da restauração (KAN-37, KAN-39), no CI e na máquina local:
#   infra/oracle/backup/test/run.sh [s3|local] [systemd]
#     (padrão s3; precisa de docker e do age no PATH). Com "systemd" (CI, precisa de sudo), os backups
#     rodam por systemd-run com as mesmas opções de isolamento da unidade bruzfin-backup.service.
#
# Sobe o PostgreSQL do compose de produção (com o init real) e o destino: um "Object Storage" falso
# (rclone serve s3) ou uma pasta fazendo o papel do outro disco.
# Faz backups em 10 datas simuladas, confere a retenção 7/4/3, que nada aberto chega ao bucket, que backup
# com falha não deixa rastro, e restaura o mais novo num PostgreSQL recém-criado.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
backup_dir="$(dirname "$here")"
compose_dir="$(cd "$backup_dir/../../compose" && pwd)"
# No modo systemd o teste fica fora do /tmp, como o destino real (/var/backups): com PrivateTmp, o serviço
# não enxerga o /tmp da máquina.
if [[ "${2:-}" == systemd ]]; then work_base="$HOME"; else work_base="${TMPDIR:-/tmp}"; fi
work="$(mktemp -d "$work_base/bruzfin-backup-test.XXXXXX")"
s3_name="bruzfin-backuptest-s3"
failures=0

export BACKUP_COMPOSE_PROJECT=bruzfin-backuptest
export BACKUP_COMPOSE_FILE="$compose_dir/docker-compose.prod.yml"
export BACKUP_COMPOSE_ENV_FILE="$compose_dir/prod-test/test.env"
export BACKUP_DESTINATION="${1:-s3}"
via_systemd="${2:-}"
if [[ "$BACKUP_DESTINATION" == s3 ]]; then
  export BACKUP_S3_ENDPOINT=http://127.0.0.1:19100
  export BACKUP_S3_REGION=sa-saopaulo-1
  export BACKUP_S3_BUCKET=bruzfin-backup
  export BACKUP_S3_ACCESS_KEY_ID=chave-teste
  export BACKUP_S3_SECRET_ACCESS_KEY=segredo-teste
  bucket="$work/s3/bruzfin-backup"
else
  export BACKUP_LOCAL_DIR="$work/disco"
  bucket="$work/disco/bruzfin-backup"
fi
echo "destino: $BACKUP_DESTINATION"
export TMPDIR="$work"
export LC_ALL=C

# shellcheck source-path=SCRIPTDIR/..
source "$backup_dir/lib.sh"

cleanup() {
  compose down -v --remove-orphans > /dev/null 2>&1 || true
  docker rm -f "$s3_name" > /dev/null 2>&1 || true
  if [[ "$via_systemd" == systemd ]]; then sudo rm -rf "$work"; else rm -rf "$work"; fi
}
trap cleanup EXIT

expect() {
  if [[ "$2" == "$3" ]]; then echo "ok    $1"; else echo "FALHA $1 (esperado: $3; veio: $2)"; failures=$((failures + 1)); fi
}
# A verificação passa se o comando FALHAR (recusas e erros esperados).
refuses() {
  local description="$1"
  shift
  if "$@" > /dev/null 2>&1; then echo "FALHA $description (o comando não falhou)"; failures=$((failures + 1)); else echo "ok    $description"; fi
}
sql() { compose exec -T postgres psql -U "$1" -d "$2" -tAq -c "$3"; }

# Roda o backup.sh direto ou, no modo systemd, como a unidade instalada roda: mesmas opções de isolamento
# (PrivateTmp, StateDirectory, TMPDIR...) lidas do bruzfin-backup.service.
run_backup() {
  if [[ "$via_systemd" != systemd ]]; then
    "$backup_dir/backup.sh"
    return
  fi
  local properties=() line variable
  while IFS= read -r line; do properties+=(-p "$line"); done < <(
    grep -E '^(PrivateTmp|NoNewPrivileges|StateDirectory|StateDirectoryMode|Environment)=' \
      "$backup_dir/bruzfin-backup.service")
  local environment=()
  for variable in $(compgen -e | grep -E '^BACKUP_'); do environment+=(-E "$variable=${!variable}"); done
  sudo systemd-run --quiet --wait --pipe --collect "${properties[@]}" "${environment[@]}" \
    -E "PATH=$PATH" "$backup_dir/backup.sh"
}

# Chaves do teste: a pública fica no "VM", a privada só com quem restaura.
age-keygen -o "$work/chave-privada.txt" 2> /dev/null
BACKUP_AGE_RECIPIENT="$(age-keygen -y "$work/chave-privada.txt")"
export BACKUP_AGE_RECIPIENT

if [[ "$BACKUP_DESTINATION" == s3 ]]; then
  mkdir -p "$bucket"
  docker run -d --name "$s3_name" --user "$(id -u):$(id -g)" -p 127.0.0.1:19100:8080 -v "$work/s3:/data" \
    "$RCLONE_IMAGE" serve s3 --addr :8080 --auth-key "chave-teste,segredo-teste" /data > /dev/null
else
  # Disco do backup "desmontado": sem o .bruzfin-backup, o backup recusa gravar.
  mkdir -p "$BACKUP_LOCAL_DIR"
  compose up -d --wait postgres > /dev/null 2>&1
  refuses "disco do backup sem o .bruzfin-backup (não montado) é recusado" "$backup_dir/backup.sh"
  expect "e nada é gravado nele" "$(find "$BACKUP_LOCAL_DIR" -mindepth 1)" ""
  touch "$BACKUP_LOCAL_DIR/.bruzfin-backup"
fi

compose up -d --wait postgres > /dev/null 2>&1

# Dados de exemplo: tabela com dinheiro e RLS forçada (como nas migrations da API), uma tabela no Keycloak.
sql bruzfin bruzfin "
  CREATE TABLE lancamento (id uuid PRIMARY KEY, owner_id text NOT NULL, valor NUMERIC(19,2) NOT NULL);
  INSERT INTO lancamento VALUES
    ('0190a000-0000-7000-8000-000000000001', 'a', 12.34),
    ('0190a000-0000-7000-8000-000000000002', 'a', -56.78),
    ('0190a000-0000-7000-8000-000000000003', 'b', 1000000.01);
  ALTER TABLE lancamento ENABLE ROW LEVEL SECURITY;
  ALTER TABLE lancamento FORCE ROW LEVEL SECURITY;
  CREATE POLICY lancamento_dono ON lancamento USING (owner_id = current_setting('bruzfin.dono', true));"
sql keycloak keycloak "CREATE TABLE usuario (email text PRIMARY KEY); INSERT INTO usuario VALUES ('pessoa@bruzfin.test');"

# Backups em 10 datas (UTC 06:30): 1º de jan..abr (mensais), domingos 01/02, 01/03, 05, 12 e 19/04 (semanais).
for day in 2026-01-01 2026-02-01 2026-03-01 2026-04-01 2026-04-05 2026-04-12 2026-04-19 2026-04-20 2026-04-21 2026-04-22; do
  BACKUP_NOW="$(date -u -d "$day 06:30" +%s)" run_backup > "$work/backup-$day.log" 2>&1 \
    || { cat "$work/backup-$day.log"; echo "FALHA backup de $day"; exit 1; }
done
# No modo systemd os arquivos saem como root; o resto do teste mexe neles como o usuário do CI.
if [[ "$via_systemd" == systemd ]]; then sudo chown -R "$(id -u):$(id -g)" "$work"; fi
echo "ok    10 backups feitos${via_systemd:+ (pelo systemd)}"

listing() { find "$bucket/$1" -mindepth 1 -maxdepth 1 -printf '%f\n' | sort | cut -c1-10 | paste -sd ' '; }
newest="$bucket/daily/2026-04-22T063000Z"
expect "diários: os 7 mais novos" "$(listing daily)" \
  "2026-04-01 2026-04-05 2026-04-12 2026-04-19 2026-04-20 2026-04-21 2026-04-22"
expect "semanais: os 4 domingos mais novos" "$(listing weekly)" "2026-03-01 2026-04-05 2026-04-12 2026-04-19"
expect "mensais: os 3 mais novos" "$(listing monthly)" "2026-02-01 2026-03-01 2026-04-01"
expect "cada backup tem os dois dumps e o MANIFEST" \
  "$(find "$newest" -type f -printf '%f\n' | sort | paste -sd ' ')" "MANIFEST bruzfin.dump.age keycloak.dump.age"
expect "dumps criptografados com age" "$(head -c 21 "$newest/bruzfin.dump.age")" "age-encryption.org/v1"
refuses "nada aberto no bucket (sem PGDMP, sem os dados)" grep -rqaE "PGDMP|pessoa@bruzfin|lancamento" "$bucket"
expect "nenhum arquivo temporário sobra na máquina" "$(find "$work" -mindepth 1 -maxdepth 1 -name 'bruzfin-*')" ""
expect "listar mostra o backup mais novo primeiro" \
  "$("$backup_dir/restore.sh" --listar 2> /dev/null | head -n 1)" "daily/2026-04-22T063000Z"

# Falha visível: com o banco fora do ar, o backup sai com erro e não deixa pasta no bucket.
compose stop postgres > /dev/null 2>&1
refuses "backup com o banco fora do ar sai com erro" \
  env BACKUP_NOW="$(date -u -d "2026-04-23 06:30" +%s)" "$backup_dir/backup.sh"
expect "e não deixa backup incompleto no bucket" "$(find "$bucket" -name '2026-04-23*')" ""
compose up -d --wait postgres > /dev/null 2>&1

# Proteções da restauração.
export BACKUP_AGE_IDENTITY="$work/chave-privada.txt"
refuses "restaurar sem --confirmar é recusado" "$backup_dir/restore.sh"
age-keygen -o "$work/outra-chave.txt" 2> /dev/null
refuses "chave errada é recusada" env BACKUP_AGE_IDENTITY="$work/outra-chave.txt" "$backup_dir/restore.sh" --confirmar
expect "e o banco não foi tocado" "$(sql postgres bruzfin "SELECT count(*) FROM lancamento")" 3
tampered="$bucket/weekly/2026-04-19T063000Z/keycloak.dump.age"
cp "$tampered" "$work/original.age"
printf 'x' >> "$tampered"
refuses "arquivo adulterado é recusado pelo MANIFEST" "$backup_dir/restore.sh" --confirmar weekly/2026-04-19T063000Z
cp "$work/original.age" "$tampered"
refuses "nome de backup inválido é recusado" "$backup_dir/restore.sh" --confirmar "daily/../../x"

# Restauração num PostgreSQL limpo (volume novo, como numa VM nova).
compose down -v > /dev/null 2>&1
compose up -d --wait postgres > /dev/null 2>&1
expect "banco novo começa vazio" "$(sql postgres bruzfin "SELECT to_regclass('lancamento')")" ""
"$backup_dir/restore.sh" --confirmar > "$work/restore.log" 2>&1 \
  || { cat "$work/restore.log"; echo "FALHA restauração"; exit 1; }
echo "ok    restauração do diário mais novo"
expect "nenhum arquivo temporário sobra depois de listar e restaurar" "$(find "$work" -mindepth 1 -maxdepth 1 -name 'bruzfin-*')" ""
expect "lançamentos voltaram, com os valores exatos" \
  "$(sql postgres bruzfin "SELECT string_agg(valor::text, ',' ORDER BY id) FROM lancamento")" "12.34,-56.78,1000000.01"
expect "a tabela continua do papel bruzfin" \
  "$(sql postgres bruzfin "SELECT tableowner FROM pg_tables WHERE tablename = 'lancamento'")" bruzfin
expect "RLS forçada e a política voltaram" \
  "$(sql postgres bruzfin "SELECT relrowsecurity, relforcerowsecurity, (SELECT count(*) FROM pg_policies
       WHERE policyname = 'lancamento_dono') FROM pg_class WHERE relname = 'lancamento'")" "t|t|1"
expect "a RLS vale para o papel da API: sem dono, nada" "$(sql bruzfin bruzfin "SELECT count(*) FROM lancamento")" 0
expect "a RLS vale para o papel da API: dono a vê os 2 dele" \
  "$(sql bruzfin bruzfin "SET bruzfin.dono = 'a'; SELECT count(*) FROM lancamento")" 2
expect "banco do Keycloak voltou" "$(sql keycloak keycloak "SELECT email FROM usuario")" "pessoa@bruzfin.test"

if [[ "$failures" -gt 0 ]]; then
  echo "$failures verificação(ões) falharam"
  exit 1
fi
echo "backup ok"
