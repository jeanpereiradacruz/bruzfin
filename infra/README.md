# infra

- `compose/` — Docker Compose do ambiente local (KAN-19). A versão da nuvem vem na fase 3 (KAN-6).
- `keycloak-theme/` — tema de login com Keycloakify. Ticket **KAN-23**.

## Ambiente local

```bash
cp infra/compose/.env.example infra/compose/.env   # só na primeira vez
docker compose -f infra/compose/docker-compose.yml up -d
docker compose -f infra/compose/docker-compose.yml ps    # todos devem ficar "healthy" (~1 min)
```

Depois, a API: `cd services/api && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local`.

| Serviço    | Imagem                             | Na máquina                          | Para que serve                                                  |
| ---------- | ---------------------------------- | ----------------------------------- | --------------------------------------------------------------- |
| PostgreSQL | `postgres:18.6-alpine`             | `localhost:5432`                    | bancos `bruzfin` (API) e `keycloak`                             |
| Valkey     | `valkey/valkey:8.1.11-alpine`      | `localhost:6379`                    | cache e rate limit (com senha)                                  |
| Kafka      | `apache/kafka:4.3.2`               | `localhost:9092`                    | eventos (KRaft, 1 broker; outros containers usam `kafka:19092`) |
| Keycloak   | `quay.io/keycloak/keycloak:26.8.2` | http://localhost:8180               | login (console admin com usuário/senha do `.env`)               |
| Mailpit    | `axllent/mailpit:v1.33.0`          | http://localhost:8025 (SMTP `1025`) | caixa de email local                                            |

- **Portas só em `127.0.0.1`**: nada fica exposto na rede.
- **Bancos separados**: o script `compose/postgres/init/01-databases.sh` cria os usuários `bruzfin` e `keycloak`, cada um dono só do seu banco e **sem superusuário**. Isso importa porque superusuário ignora a Row-Level Security. O script só roda quando o volume é criado pela primeira vez.
- **Senhas**: vêm do `.env`, que não é versionado. Se faltar alguma, o compose para com erro. Os valores do `.env.example` são os mesmos padrões do profile `local` da API.
- **ARM**: todas as imagens publicam `amd64` e `arm64`, as mesmas que vão rodar na VM ARM da Oracle.
- **Kafka**: `auto.create.topics.enable=false`. Os tópicos serão criados explicitamente pela API.
- Os dados ficam nos volumes `bruzfin_postgres-data`, `bruzfin_valkey-data` e `bruzfin_kafka-data`.

## Keycloak (realm `bruzfin`)

- O realm fica versionado em `compose/keycloak/bruzfin-realm.json` e é importado na primeira subida (`--import-realm`). O mesmo arquivo é testado pela API no `KeycloakRealmIT`.
- Valores de cada ambiente usam placeholders `${VAR:padrão}` no JSON, preenchidos pelas variáveis `BRUZFIN_*` do `.env` (hoje, o SMTP).
- **Só no local**: `compose/keycloak/dev/bruzfin-users-0.json` cria os usuários de teste `usuario@bruzfin.local` e `convidado@bruzfin.local` (senha `Teste1234`; o segundo serve para testar convites). A nuvem não monta esse arquivo.
- Regras principais: cliente público `bruzfin-mobile` com Authorization Code + **PKCE S256** obrigatório (password grant e implicit desligados), audience `bruzfin-api`, access token de 5 min, refresh com rotação (reusar um refresh revoga a sessão), senha com 8+ caracteres, letras e números, bloqueio temporário após 5 falhas, idioma pt-BR e emails pelo Mailpit (ou Brevo, veja abaixo).
- **Emulador Android**: rode `adb reverse tcp:8180 tcp:8180`. Assim o app também usa `http://localhost:8180`, e o issuer do token fica igual para o app e a API.
- **Tema BruzFin** (`infra/keycloak-theme`, KAN-23): gere o `.jar` com `pnpm --filter @bruzfin/keycloak-theme build:jar` e reinicie o Keycloak. O realm usa `loginTheme` e `emailTheme` = `bruzfin`; sem o `.jar`, vale o tema padrão.
- **Mudou o realm?** O import não sobrescreve um realm existente. No local, recrie só o banco do Keycloak (apaga usuários de teste e sessões, não toca no banco da API):

```bash
C="docker compose -f infra/compose/docker-compose.yml"
$C stop keycloak
$C exec -T postgres psql -U postgres -c "DROP DATABASE keycloak" -c "CREATE DATABASE keycloak OWNER keycloak" -c "REVOKE ALL ON DATABASE keycloak FROM PUBLIC"
$C up -d keycloak
```

## Email de sistema (KAN-22)

O Keycloak só manda dois emails: verificação de cadastro e recuperação de senha. Não há email de aviso nem de marketing.

- **Local (padrão)**: tudo vai para o Mailpit, em http://localhost:8025.
- **Brevo** (plano grátis, 300 emails/dia): no `.env`, comente o bloco do Mailpit e preencha o bloco do Brevo, que já está no `.env.example`. Use o host `smtp-relay.brevo.com`, a porta `587` com STARTTLS, o login SMTP e a chave SMTP. Depois rode `docker compose ... up -d keycloak`. Como o realm já existe, o import não reaplica o SMTP: troque também em _Realm settings → Email_ no console, ou recrie o banco do Keycloak (veja acima). A chave fica só no `.env`.
- O remetente (`BRUZFIN_SMTP_FROM`) precisa estar verificado em _Brevo → Senders_. Sem domínio próprio, o remetente é um email pessoal verificado, e a entrega pode cair no spam. Com domínio, configure SPF, DKIM e DMARC no DNS seguindo o Brevo.
- **Validade dos links** (realm): recuperação de senha **30 min**, verificação de email **12 h**. Os dois só podem ser usados uma vez.
- **Reenvio**: o "Enviar de novo" da verificação de email espera **2 min** entre envios. A recuperação de senha não tem limite próprio no Keycloak. Na nuvem, ela fica atrás de um limite de requisições no Cloudflare (fase 3).
- O `KeycloakEmailIT` sobe Keycloak e Mailpit e confere o envio e as validades.

## Parar

```bash
docker compose -f infra/compose/docker-compose.yml down      # para (mantém os dados)
docker compose -f infra/compose/docker-compose.yml down -v   # para e APAGA os dados
```
