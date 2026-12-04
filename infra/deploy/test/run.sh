#!/usr/bin/env bash
# Teste do deploy automático (KAN-36), no CI (depois do smoke test) e na máquina local:
#   infra/deploy/test/run.sh     (precisa das imagens local/bruzfin-api:teste e local/bruzfin-keycloak:teste)
#
# Numa cópia do compose de produção (projeto próprio, valores de prod-test/test.env):
# 1. versão nova boa (com mudança no nginx): entra no ar, vai para o .env e o proxy pega a configuração nova;
# 2. versão quebrada (API não sobe): volta sozinho para a anterior, que segue saudável, e marca a falha;
# 3. a mesma versão quebrada de novo: não é tentada, e o deploy segue acusando erro;
# 4. versão ainda não publicada: espera, sem mexer em nada.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
deploy_dir="$(dirname "$here")"
compose_src="$(cd "$deploy_dir/../compose" && pwd)"
work="$(mktemp -d "${TMPDIR:-/tmp}/bruzfin-deploy-test.XXXXXX")"
failures=0

cp -r "$compose_src/docker-compose.prod.yml" "$compose_src/nginx" "$compose_src/postgres" "$work/"
sed 's/^BRUZFIN_IMAGE_TAG=.*/BRUZFIN_IMAGE_TAG=teste/' "$compose_src/prod-test/test.env" > "$work/.env"
chmod 600 "$work/.env"

export DEPLOY_COMPOSE_DIR="$work"
export DEPLOY_COMPOSE_PROJECT=bruzfin-deploytest
export DEPLOY_STATE_DIR="$work/state"
export DEPLOY_WAIT_SECONDS=180
# shellcheck source-path=SCRIPTDIR/..
source "$deploy_dir/lib.sh"

cleanup() {
  local status=$?
  if [[ "$status" != 0 ]]; then compose ps -a || true; fi
  compose down -v --remove-orphans > /dev/null 2>&1 || true
  docker image rm -f local/bruzfin-api:nova local/bruzfin-keycloak:nova \
    local/bruzfin-api:quebrada local/bruzfin-keycloak:quebrada > /dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT

expect() {
  if [[ "$2" == "$3" ]]; then echo "ok    $1"; else echo "FALHA $1 (esperado: $3; veio: $2)"; failures=$((failures + 1)); fi
}
running_api_image() {
  docker inspect -f '{{.Config.Image}}' "$(compose ps -q api)"
}
runs=0
deploy() {
  runs=$((runs + 1))
  last_log="$work/deploy-$runs-$1.log"
  DEPLOY_TARGET_TAG="$1" "$deploy_dir/deploy.sh" > "$last_log" 2>&1
}

# "Versão nova": as mesmas imagens com outra tag. "Quebrada": a API sai na hora e nunca fica saudável.
docker tag local/bruzfin-api:teste local/bruzfin-api:nova
docker tag local/bruzfin-keycloak:teste local/bruzfin-keycloak:nova
printf 'FROM local/bruzfin-api:teste\nENTRYPOINT ["false"]\n' | docker build -q -t local/bruzfin-api:quebrada - > /dev/null
docker tag local/bruzfin-keycloak:teste local/bruzfin-keycloak:quebrada

"$deploy_dir/release.sh" teste > "$work/inicial.log" 2>&1 || { cat "$work/inicial.log"; exit 1; }
echo "ok    versão inicial no ar"

# 1. Versão nova boa, que também muda a configuração do proxy (nova rota /versao-nova).
sed -i 's|^    location = /healthz {|    location = /versao-nova {\n        return 204;\n    }\n\n    location = /healthz {|' \
  "$work/nginx/bruzfin.conf"
deploy nova && status=0 || status=$?
expect "versão nova: deploy termina com sucesso" "$status" 0
expect "versão nova: vai para o .env" "$(env_value BRUZFIN_IMAGE_TAG)" nova
expect "versão nova: API rodando com ela" "$(running_api_image)" local/bruzfin-api:nova
expect "versão nova: o proxy foi recriado com a configuração nova" \
  "$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$(env_value BRUZFIN_PROXY_PORT)/versao-nova")" 204

# 2. Versão quebrada: rollback automático.
deploy quebrada && status=0 || status=$?
expect "versão quebrada: deploy acusa erro" "$status" 1
expect "versão quebrada: o .env continua na anterior" "$(env_value BRUZFIN_IMAGE_TAG)" nova
expect "versão quebrada: a API voltou para a anterior" "$(running_api_image)" local/bruzfin-api:nova
expect "versão quebrada: a produção voltou saudável" \
  "$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$(env_value BRUZFIN_PROXY_PORT)/api/v1/me")" 401
expect "versão quebrada: o log explica o rollback" \
  "$(grep -c 'rollback para nova concluído' "$last_log")" 1
expect "versão quebrada: marcada como falha" "$(find "$DEPLOY_STATE_DIR" -name failed-quebrada | wc -l)" 1

# 3. A mesma versão quebrada de novo: nem tenta, mas segue visível como erro.
deploy quebrada && status=0 || status=$?
expect "versão que já falhou: não é tentada de novo e segue como erro" "$status" 1
expect "versão que já falhou: o log diz que não vai tentar" \
  "$(grep -c 'não será tentada de novo' "$last_log")" 1
expect "versão que já falhou: nada mudou" "$(running_api_image)" local/bruzfin-api:nova

# 4. Versão ainda não publicada.
deploy inexistente && status=0 || status=$?
expect "versão não publicada: espera sem erro" "$status" 0
expect "versão não publicada: o log diz que espera" \
  "$(grep -c 'ainda não publicadas' "$last_log")" 1
expect "versão não publicada: nada mudou" "$(env_value BRUZFIN_IMAGE_TAG)" nova

# Uma versão boa depois da falha limpa a marca.
docker tag local/bruzfin-api:teste local/bruzfin-api:quebrada
deploy teste && status=0 || status=$?
expect "versão boa depois da falha: entra e limpa as marcas" \
  "$status $(find "$DEPLOY_STATE_DIR" -name 'failed-*' | wc -l)" "0 0"
expect "o .env continua com permissão 600" "$(stat -c %a "$work/.env")" 600

if [[ "$failures" -gt 0 ]]; then
  for log_file in "$work"/deploy-*.log; do echo "== $log_file"; cat "$log_file"; done
  echo "$failures verificação(ões) falharam"
  exit 1
fi
echo "deploy ok"
