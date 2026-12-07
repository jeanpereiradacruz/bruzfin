#!/usr/bin/env bash
# Cria, UMA vez, a chave que assina os APKs de produção (KAN-38). Fica fora do repositório:
#   ~/.config/bruzfin/release/bruzfin-release.p12   (chave, PKCS12)
#   ~/.config/bruzfin/release/signing.env           (senha e alias, lidos pelo build-apk.sh)
#
# Guarde os dois no gerenciador de senhas. Sem essa chave, o Android não aceita atualizar o app
# instalado: seria preciso desinstalar (e perder os dados locais) para instalar uma versão nova.
set -euo pipefail

dir="${BRUZFIN_RELEASE_DIR:-$HOME/.config/bruzfin/release}"
store="$dir/bruzfin-release.p12"
if [[ -e "$store" ]]; then
  echo "A chave já existe em $store; não vou sobrescrever." >&2
  exit 1
fi

umask 077
mkdir -p "$dir"
password="$(head -c 32 /dev/urandom | base64 | tr -d '/+=' | cut -c1-32)"
keytool -genkeypair -storetype PKCS12 -keystore "$store" -alias bruzfin -keyalg RSA -keysize 4096 \
  -validity 10000 -dname "CN=BruzFin, O=BruzFin" -storepass "$password" -keypass "$password" > /dev/null 2>&1
cat > "$dir/signing.env" <<SIGNING
BRUZFIN_RELEASE_STORE_FILE=$store
BRUZFIN_RELEASE_STORE_PASSWORD=$password
BRUZFIN_RELEASE_KEY_ALIAS=bruzfin
BRUZFIN_RELEASE_KEY_PASSWORD=$password
SIGNING
echo "Chave criada em $store"
echo "Impressão digital (SHA-256), para conferir APKs:"
keytool -list -keystore "$store" -storepass "$password" -alias bruzfin 2> /dev/null | grep -oE 'SHA-256\): .*|[0-9A-F:]{95}' | head -1
