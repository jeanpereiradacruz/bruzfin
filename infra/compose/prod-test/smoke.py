"""Smoke test da pilha de produção (KAN-34), pelo proxy, como o app enxerga.

Uso: python3 -I smoke.py <url-publica> <email> <senha>
Confere as rotas do proxy, faz o login Authorization Code + PKCE do app e chama /api/v1/me com o token.
"""

import base64
import hashlib
import html
import http.cookiejar
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request

BASE, EMAIL, PASSWORD = sys.argv[1], sys.argv[2], sys.argv[3]
REDIRECT = "bruzfin://auth/callback"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


jar = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar), NoRedirect)
failures = []


def call(url, data=None, headers=None):
    # O Keycloak 26 marca os cookies como Secure; no teste o acesso é por HTTP (em produção, HTTPS).
    for cookie in jar:
        cookie.secure = False
    try:
        response = opener.open(urllib.request.Request(url, data=data, headers=headers or {}))
        return response.status, response.headers, response.read().decode()
    except urllib.error.HTTPError as error:
        return error.code, error.headers, error.read().decode()


def check(description, condition):
    print(("ok    " if condition else "FALHA ") + description)
    if not condition:
        failures.append(description)


# Rotas do proxy: só login e API passam; console de admin, métricas e o resto não.
for path, expected in [
    ("/healthz", 200),
    ("/realms/bruzfin/.well-known/openid-configuration", 200),
    ("/api/v1/me", 401),
    ("/admin/", 404),
    ("/admin/master/console/", 404),
    ("/actuator/health", 404),
    ("/realms/master/.well-known/openid-configuration", 404),
    ("/realms/bruzfin/account/", 404),
    ("/metrics", 404),
    ("/qualquer-coisa", 404),
]:
    status = call(BASE + path)[0]
    check(f"{path} responde {expected} (veio {status})", status == expected)

discovery = json.loads(call(BASE + "/realms/bruzfin/.well-known/openid-configuration")[2])
check("emissor é o endereço público", discovery["issuer"] == BASE + "/realms/bruzfin")

# Login do app: Authorization Code + PKCE (S256).
verifier = base64.urlsafe_b64encode(os.urandom(40)).rstrip(b"=").decode()
challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
query = urllib.parse.urlencode({
    "client_id": "bruzfin-mobile", "redirect_uri": REDIRECT, "response_type": "code", "scope": "openid",
    "state": "smoke", "code_challenge": challenge, "code_challenge_method": "S256",
})
status, _, page = call(f"{BASE}/realms/bruzfin/protocol/openid-connect/auth?{query}")
# O tema BruzFin desenha a página no navegador: o endereço do formulário vem no kcContext.
match = re.search(r'id="kc-form-login"[^>]*action="([^"]+)"', page) or re.search(r'"loginAction":\s*"([^"]+)"', page)
check("página de login abre pelo proxy", status == 200 and match is not None)
if match:
    action = html.unescape(match.group(1)).replace("\\/", "/")
    check("formulário de login aponta para o endereço público", action.startswith(BASE + "/realms/bruzfin/"))
    status, headers, _ = call(action, urllib.parse.urlencode({"username": EMAIL, "password": PASSWORD}).encode())
    location = headers.get("Location", "") if headers else ""
    check("login volta para o app com o código", location.startswith(REDIRECT) and "code=" in location)
    if "code=" in location:
        code = urllib.parse.parse_qs(urllib.parse.urlparse(location).query)["code"][0]
        status, _, body = call(f"{BASE}/realms/bruzfin/protocol/openid-connect/token", urllib.parse.urlencode({
            "grant_type": "authorization_code", "client_id": "bruzfin-mobile", "code": code,
            "redirect_uri": REDIRECT, "code_verifier": verifier,
        }).encode())
        check("troca do código por token", status == 200)
        token = json.loads(body).get("access_token", "") if status == 200 else ""
        status, _, body = call(BASE + "/api/v1/me", headers={"Authorization": f"Bearer {token}"})
        check(f"API aceita o token em /api/v1/me (veio {status})",
              status == 200 and json.loads(body).get("email") == EMAIL)

if failures:
    sys.exit(f"{len(failures)} verificação(ões) falharam")
print("smoke test ok")
