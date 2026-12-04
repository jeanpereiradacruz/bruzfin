#!/usr/bin/env bash
# Deploy automático por pull (KAN-36), rodado pelo timer bruzfin-deploy a cada 5 minutos na máquina de
# produção, com o usuário dela (sem root; precisa estar no grupo docker).
#
# 1. Vê o último commit da main (git fetch na cópia de produção, /opt/bruzfin).
# 2. Se as imagens desse commit ainda não estão no GHCR (CI rodando ou falhou), espera o próximo ciclo.
# 3. Põe o commit e as imagens no ar (release.sh). Se não ficar saudável, VOLTA para o commit e as
#    imagens anteriores e marca a versão como falha: ela não é tentada de novo, e o serviço fica "failed"
#    (systemctl status / journalctl -u bruzfin-deploy) até chegar uma versão nova na main.
#
# DEPLOY_TARGET_TAG (só para o teste) pula o git e usa a tag informada.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source-path=SCRIPTDIR
source "$here/lib.sh"

# Tudo dentro de main(): o bash lê a função inteira antes de executar, então o git checkout abaixo (que
# troca este próprio arquivo) não atrapalha o script em andamento.
main() {
  repo="${DEPLOY_REPO_DIR:-/opt/bruzfin}"
  state="${DEPLOY_STATE_DIR:-${XDG_STATE_HOME:-$HOME/.local/state}/bruzfin-deploy}"
  mkdir -p "$state"
  exec 9> "$state/lock"
  flock -n 9 || { log "outro deploy em andamento"; exit 0; }

  use_git=true
  if [[ -n "${DEPLOY_TARGET_TAG:-}" ]]; then
    use_git=false
    target_tag="$DEPLOY_TARGET_TAG"
  else
    git -C "$repo" fetch --quiet origin main
    target_commit="$(git -C "$repo" rev-parse origin/main)"
    target_tag="${target_commit:0:12}"
  fi
  current_tag="$(env_value BRUZFIN_IMAGE_TAG)"

  [[ "$target_tag" == "$current_tag" ]] && exit 0

  if [[ -e "$state/failed-$target_tag" ]]; then
    echo "a versão $target_tag falhou antes e não será tentada de novo; no ar: $current_tag" >&2
    exit 1
  fi

  for name in api keycloak; do
    if ! image_available "$(image "$name" "$target_tag")"; then
      log "imagens da versão $target_tag ainda não publicadas; no ar: $current_tag"
      exit 0
    fi
  done

  log "atualizando de $current_tag para $target_tag"
  if [[ "$use_git" == true ]]; then
    previous_commit="$(git -C "$repo" rev-parse HEAD)"
    git -C "$repo" checkout --quiet --detach "$target_commit"
  fi

  if "$here/release.sh" "$target_tag"; then
    rm -f "$state"/failed-*
    log "deploy de $target_tag concluído"
    exit 0
  fi

  touch "$state/failed-$target_tag"
  echo "erro: a versão $target_tag não ficou saudável; voltando para $current_tag" >&2
  if [[ "$use_git" == true ]]; then
    git -C "$repo" checkout --quiet --detach "$previous_commit"
  fi
  if "$here/release.sh" "$current_tag"; then
    echo "rollback para $current_tag concluído" >&2
  else
    echo "ERRO GRAVE: o rollback para $current_tag também falhou" >&2
  fi
  exit 1
}

main "$@"
