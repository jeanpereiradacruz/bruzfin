#!/usr/bin/env bash
# Gera o APK de produção do BruzFin (KAN-38), sem conta na Expo: expo prebuild + Gradle, na máquina.
#   apps/mobile/scripts/build-apk.sh
#
# Precisa de:
#   apps/mobile/.env.production   endereços públicos (veja .env.production.example; não vai para o git)
#   ~/.config/bruzfin/release/signing.env   chave de assinatura (scripts/create-release-key.sh)
# Sai em apps/mobile/dist/bruzfin-<versão>-<versionCode>.apk, já conferido: assinatura própria (não a de
# debug) e endereços de produção embutidos, sem localhost.
set -euo pipefail

mobile="$(cd "$(dirname "$0")/.." && pwd)"
signing="${BRUZFIN_SIGNING_ENV:-$HOME/.config/bruzfin/release/signing.env}"
env_file="$mobile/.env.production"

fail() { echo "erro: $*" >&2; exit 1; }
[[ -f "$env_file" ]] || fail "falta $env_file (copie de .env.production.example)"
[[ -f "$signing" ]] || fail "falta $signing (rode scripts/create-release-key.sh uma vez)"
[[ "$(stat -c %a "$signing")" == 600 ]] || fail "$signing deve ter permissão 600"

set -a
# shellcheck source=/dev/null
source "$env_file"
# shellcheck source=/dev/null
source "$signing"
set +a
for url in "${EXPO_PUBLIC_API_URL:-}" "${EXPO_PUBLIC_AUTH_ISSUER:-}"; do
  [[ "$url" == https://* ]] || fail "em produção os endereços precisam ser HTTPS (veio '$url')"
done
[[ -n "${EXPO_PUBLIC_AUTH_CLIENT_ID:-}" ]] || fail "defina EXPO_PUBLIC_AUTH_CLIENT_ID"

if [[ -n "$(git -C "$mobile" status --porcelain)" ]]; then
  echo "aviso: há mudanças não commitadas; o APK vai incluí-las" >&2
fi
BRUZFIN_VERSION_CODE="$(git -C "$mobile" rev-list --count HEAD)"
export BRUZFIN_VERSION_CODE NODE_ENV=production
version="$(node -p "require('$mobile/app.json').expo.version")"

echo "Gerando BruzFin $version (versionCode $BRUZFIN_VERSION_CODE) para $EXPO_PUBLIC_API_URL"
cd "$mobile"
pnpm exec expo prebuild --platform android --clean --no-install > /dev/null
# Celulares atuais são arm64; outras arquiteturas (ex.: x86_64 do emulador) só se pedidas, para o APK
# não levar código nativo de 4 processadores (BRUZFIN_APK_ABIS=arm64-v8a,x86_64).
(cd android && ./gradlew --quiet assembleRelease -PreactNativeArchitectures="${BRUZFIN_APK_ABIS:-arm64-v8a}")

apk="$mobile/android/app/build/outputs/apk/release/app-release.apk"
mkdir -p "$mobile/dist"
out="$mobile/dist/bruzfin-$version-$BRUZFIN_VERSION_CODE.apk"
cp "$apk" "$out"

# Conferências do APK gerado.
build_tools="$(find "${ANDROID_HOME:-$HOME/Android/Sdk}/build-tools" -maxdepth 1 -mindepth 1 | sort -V | tail -n 1)"
certs="$("$build_tools/apksigner" verify --print-certs "$out")"
grep -q 'Android Debug' <<< "$certs" && fail "o APK saiu assinado com a chave de debug"
bundle="$(unzip -p "$out" assets/index.android.bundle | strings)"
grep -qF "$EXPO_PUBLIC_API_URL" <<< "$bundle" || fail "o endereço da API não está embutido no app"
grep -qF "$EXPO_PUBLIC_AUTH_ISSUER" <<< "$bundle" || fail "o endereço do login não está embutido no app"
# As portas do ambiente local do BruzFin (API 8280, Keycloak 8180) não podem estar no app de produção.
grep -qE 'localhost:(8180|8280)' <<< "$bundle" && fail "o app de produção ainda tem os endereços de desenvolvimento"

echo "APK: $out"
echo "SHA-256 do arquivo: $(sha256sum "$out" | cut -d' ' -f1)"
echo "Assinatura (SHA-256 do certificado): $(grep -m1 'certificate SHA-256 digest' <<< "$certs" | sed 's/.*digest: //')"
