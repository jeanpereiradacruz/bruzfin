"""Teste do proxy nginx de produção (KAN-35) contra serviços falsos. Uso: python3 -I test_proxy.py <url>"""

import sys
import urllib.error
import urllib.request

BASE = sys.argv[1]
failures = []


def call(path, method="GET", client_ip="198.51.100.10"):
    request = urllib.request.Request(BASE + path, method=method, data=b"" if method == "POST" else None,
                                     headers={"X-Forwarded-For": client_ip, "X-Forwarded-Proto": "https"})
    try:
        with urllib.request.urlopen(request) as response:
            return response.status, response.headers, response.read().decode()
    except urllib.error.HTTPError as error:
        return error.code, error.headers, error.read().decode()


def check(description, condition):
    print(("ok    " if condition else "FALHA ") + description)
    if not condition:
        failures.append(description)


# Rotas: só a API, o login do realm bruzfin e o tema passam.
for path, expected in [
    ("/api/v1/me", "service=api"),
    ("/realms/bruzfin/.well-known/openid-configuration", "service=keycloak"),
    ("/realms/bruzfin/protocol/openid-connect/auth?client_id=x", "service=keycloak"),
    ("/resources/abc/login/bruzfin/index.js", "service=keycloak"),
]:
    status, _, body = call(path)
    check(f"{path} vai para {expected.split('=')[1]}", status == 200 and body.startswith(expected))

for path in ["/admin/", "/admin/master/console/", "/realms/master/protocol/openid-connect/auth",
             "/realms/bruzfin/account", "/realms/bruzfin/account/", "/metrics", "/health/ready",
             "/actuator/health", "/", "/realms/outro/x"]:
    check(f"{path} responde 404", call(path)[0] == 404)

# Cabeçalhos repassados: IP real do cliente (o que o Funnel avisa) e esquema original.
_, _, body = call("/api/v1/me", client_ip="203.0.113.7")
check("API recebe o IP real do cliente no X-Forwarded-For", "xff=203.0.113.7 " in body)
check("API recebe o IP real no X-Real-IP", "realip=203.0.113.7 " in body)
check("esquema original (https) chega aos serviços", "proto=https " in body)

# Cabeçalhos de segurança.
_, headers, _ = call("/api/v1/me")
check("API: HSTS", "max-age=31536000" in (headers.get("Strict-Transport-Security") or ""))
check("API: nosniff", headers.get("X-Content-Type-Options") == "nosniff")
check("API: X-Frame-Options DENY", headers.get("X-Frame-Options") == "DENY")
check("API: Cache-Control no-store", headers.get("Cache-Control") == "no-store")
_, headers, _ = call("/realms/bruzfin/.well-known/openid-configuration")
check("login: HSTS", "max-age=31536000" in (headers.get("Strict-Transport-Security") or ""))
check("login: nosniff", headers.get("X-Content-Type-Options") == "nosniff")
_, headers, _ = call("/qualquer")
check("sem versão do nginx no cabeçalho Server", headers.get("Server") == "nginx")

# Limite dos formulários: abrir a página não conta; 10 envios/min com rajada de 5 (o 7º já é 429).
pages = [call("/realms/bruzfin/login-actions/authenticate?x=1", client_ip="198.51.100.20")[0] for _ in range(12)]
check("abrir a página de login 12 vezes não é limitado", all(status == 200 for status in pages))
posts = [call("/realms/bruzfin/login-actions/authenticate", "POST", client_ip="198.51.100.20")[0] for _ in range(10)]
check(f"envios do login: os 6 primeiros passam e depois vem 429 (veio {posts})",
      posts[:6] == [200] * 6 and set(posts[6:]) == {429})
check("recuperar senha divide o mesmo limite do IP",
      call("/realms/bruzfin/login-actions/reset-credentials", "POST", client_ip="198.51.100.20")[0] == 429)
check("outro IP não é afetado",
      call("/realms/bruzfin/login-actions/authenticate", "POST", client_ip="198.51.100.21")[0] == 200)

# Endpoint de token: 30/min com rajada de 10 (o 12º já é 429).
tokens = [call("/realms/bruzfin/protocol/openid-connect/token", "POST", client_ip="198.51.100.30")[0]
          for _ in range(14)]
check(f"token: 11 passam e depois vem 429 (veio {tokens})", tokens[:11] == [200] * 11 and 429 in tokens[11:])

if failures:
    sys.exit(f"{len(failures)} verificação(ões) falharam")
print("proxy ok")
