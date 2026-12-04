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
- **ARM**: todas as imagens publicam `amd64` e `arm64`, então a mesma pilha roda num computador comum ou numa VM ARM.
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
- **Reenvio**: o "Enviar de novo" da verificação de email espera **2 min** entre envios. A recuperação de senha não tem limite próprio no Keycloak. Na nuvem, ela fica atrás do limite de requisições do nginx (ver "Proxy e Tailscale Funnel").
- O `KeycloakEmailIT` sobe Keycloak e Mailpit e confere o envio e as validades.

## Continuar com Google (KAN-27)

O app não fala com o Google: o botão "Continuar com Google" das telas de login e cadastro leva ao Keycloak, que faz o login no Google (provedor `google` do realm) e devolve o mesmo token de sempre para o app.

- **Primeiro acesso** com um email novo: a conta é criada sozinha, com o email já confirmado (o Google confirma) e sem senha.
- **Email que já tem conta BruzFin**: o Keycloak mostra "Essa conta já existe". A pessoa escolhe unir as contas e prova que é dona dela, pelo link enviado ao email (vale 30 min) ou entrando com a senha ("Prefiro entrar com a senha"). Só então o Google fica vinculado.
- Escopos só `openid email profile`, que não exigem verificação do app pelo Google. O token do Google não é guardado.
- Sem as variáveis no `.env`, o provedor fica desligado e o botão não aparece.

**Criar o cliente OAuth (uma vez, grátis):**

1. Em https://console.cloud.google.com, crie um projeto (ex.: `BruzFin`).
2. Em _Google Auth Platform → Branding_, preencha o nome do app (`BruzFin`) e o email de suporte. Em _Audience_, escolha **External**. Enquanto o app estiver em **Testing**, só entram as contas listadas em _Test users_ (até 100). Para liberar qualquer conta Google, use **Publish app**: com esses escopos básicos, não há revisão do Google.
3. Em _Clients → Create client_, escolha **Web application** e adicione em _Authorized redirect URIs_:
   `http://localhost:8180/realms/bruzfin/broker/google/endpoint`
   (na nuvem, o mesmo caminho no domínio HTTPS do Keycloak, na fase 3).
4. Copie o _Client ID_ e o _Client secret_ para o `.env`:

   ```
   BRUZFIN_GOOGLE_ENABLED=true
   BRUZFIN_GOOGLE_CLIENT_ID=<client id>
   BRUZFIN_GOOGLE_CLIENT_SECRET=<client secret>
   ```
5. Rode `docker compose -f infra/compose/docker-compose.yml up -d keycloak`. Como o realm já existe, o import não cria o provedor. Crie-o em _Identity providers → Google_, no console, com o client id e o secret, **Trust email** ligado e _First login flow_ `first broker login`. Outra opção é recriar o banco do Keycloak (veja acima).

No emulador, o Chrome alcança o Keycloak em `localhost:8180` pelo `adb reverse`, então o redirect do Google funciona como no computador.

O `KeycloakGoogleIT` confere a configuração do provedor. Como não dá para testar contra o Google de verdade, ele usa um segundo realm no papel do Google, com as mesmas opções, para testar a conta nova e os dois jeitos de unir com uma conta existente.

## Produção (KAN-34)

A máquina de produção (uma VM ou, por enquanto, o computador do usuário: ver abaixo) roda o `compose/docker-compose.prod.yml`. Ele usa as mesmas peças do ambiente local, com estas diferenças:

- **Imagens próprias** no GHCR, com a tag do commit:
  - `bruzfin-api` (`services/api/Dockerfile`): o `.jar` é compilado fora do Docker, e a imagem roda num JRE 25 com usuário sem root e o perfil `prod`.
  - `bruzfin-keycloak` (`images/keycloak/Dockerfile`): tema BruzFin e realm embutidos, com `kc.sh build` para subir com `start --optimized`. Os usuários de teste ficam de fora.
- **Portas só em `127.0.0.1`:** o proxy nginx, que o Tailscale Funnel publica, e o console de admin do Keycloak, que só se alcança por túnel SSH (ver abaixo).
- **Endereços:** o Keycloak usa `BRUZFIN_PUBLIC_URL` como emissor e nos links dos emails. A API exige esse emissor, mas busca as chaves do token direto no Keycloak, pela rede interna (`BRUZFIN_AUTH_JWK_SET_URI`).
- Sem Mailpit: o email sai pelo Brevo.
- **Projeto próprio** (`bruzfin-prod`), com containers, rede e volumes separados do ambiente de desenvolvimento (`bruzfin`). Os dois podem rodar juntos na mesma máquina.
- Cada serviço tem limite de memória: cerca de 6 GB no total, e uns 1,5 GB em uso real. Os logs giram em 5 × 10 MB.
- Segredos só no `.env` da máquina de produção: copie de `compose/.env.prod.example`.

Para testar na máquina, com valores descartáveis de `compose/prod-test/test.env`:

```bash
pnpm --filter @bruzfin/keycloak-theme build:jar
(cd services/api && ./mvnw -DskipTests package)
docker build -t local/bruzfin-api:teste services/api
docker build -f infra/images/keycloak/Dockerfile -t local/bruzfin-keycloak:teste infra
infra/compose/prod-test/run.sh   # sobe, roda o smoke test e desmonta
```

O smoke test (`prod-test/smoke.py`) confere as rotas do proxy e que o realm não tem usuários de teste. Depois faz o login PKCE do app e chama `/api/v1/me` com o token. O workflow **Imagens** roda o mesmo teste em todo PR que mexe na API ou na infra.

### No computador do usuário (KAN-39, provisório)

Enquanto não há VM na nuvem, a produção roda no computador do usuário, ao lado do ambiente de desenvolvimento. O app só funciona com o computador ligado. Os dados ficam no volume `bruzfin-prod_postgres-data` e no backup.

1. **Tailscale:** instale (`curl -fsSL https://tailscale.com/install.sh | sh`), rode `sudo tailscale up` e faça login. Depois ligue o Funnel como descrito em "Proxy e Tailscale Funnel".
2. **Cópia só para a produção**, separada da pasta de desenvolvimento. Assim, trocar de branch no desenvolvimento não mexe no que está no ar:

   ```bash
   sudo git clone https://github.com/jeanpereiradacruz/bruzfin.git /opt/bruzfin
   sudo chown -R "$USER" /opt/bruzfin
   ```

3. **Imagens:** vêm do GHCR, publicadas pelo workflow **Imagens** a cada merge na `main` (ver "Deploy automático"). Para testar uma versão local antes do merge, compile com a tag `local`:

   ```bash
   cd /opt/bruzfin && tag=$(git rev-parse --short=12 HEAD)
   pnpm install --frozen-lockfile && pnpm --filter @bruzfin/keycloak-theme build:jar
   (cd services/api && ./mvnw -DskipTests package)
   docker build -t local/bruzfin-api:$tag services/api
   docker build -f infra/images/keycloak/Dockerfile -t local/bruzfin-keycloak:$tag infra
   ```

4. **`.env`:** copie `infra/compose/.env.prod.example` para `infra/compose/.env`, com `chmod 600`, e preencha:
   - `BRUZFIN_IMAGE_REGISTRY=ghcr.io/jeanpereiradacruz` e `BRUZFIN_IMAGE_TAG=<12 primeiros caracteres do commit>`, ou `local` para imagens compiladas na máquina;
   - `BRUZFIN_PUBLIC_URL` com o endereço do Funnel;
   - senhas novas, geradas com `openssl rand`;
   - Brevo e Google: os mesmos do desenvolvimento. No Google Cloud, acrescente o redirect `<BRUZFIN_PUBLIC_URL>/realms/bruzfin/broker/google/endpoint`.
5. **Subir:** `cd /opt/bruzfin/infra/compose && docker compose -f docker-compose.prod.yml up -d --wait`.
6. **Ao ligar o computador**, tudo volta sozinho: o Docker está habilitado no boot (`systemctl is-enabled docker`), os containers têm `restart: unless-stopped` e o Funnel fica ligado.
7. **Parar** sem perder dados: `docker compose -f docker-compose.prod.yml stop`. **Nunca use `down -v`**, porque ele apaga os volumes.
8. **Backup:** destino `local` num outro disco ou pendrive (ver "Backup"). Se o computador estragar, o mesmo backup restaura tudo numa VM ou em outro computador.

### Deploy automático (KAN-36)

Funciona por **pull**: nenhuma chave de acesso à máquina fica no GitHub.

1. A cada merge na `main`, o workflow **Imagens** testa e publica as imagens no GHCR: `ghcr.io/jeanpereiradacruz/bruzfin-api` e `bruzfin-keycloak`, para `amd64` e `arm64`, com a tag dos 12 primeiros caracteres do commit, além de `main`, SBOM e proveniência.
2. Na máquina de produção, o timer `bruzfin-deploy` roda `deploy/deploy.sh` a cada 5 minutos, com o usuário da máquina, sem root:
   - vê se a `main` mudou (`git fetch` em `/opt/bruzfin`);
   - se as imagens desse commit ainda não estão no GHCR, espera o próximo ciclo;
   - faz o checkout do commit e roda `deploy/release.sh`, que sobe as imagens e confere os healthchecks e, pelo proxy, `/healthz`, `/api/v1/me` (401) e o emissor;
   - **se não ficar saudável, volta sozinho** para o commit e as imagens anteriores. A versão fica marcada como falha e não é tentada de novo, e o serviço fica `failed` até chegar uma versão nova na `main`.
3. O `.env` guarda sempre a última versão boa (`BRUZFIN_IMAGE_TAG`).

**Migrations:** o rollback volta só as imagens, não o banco. Por isso, toda migration do Flyway precisa funcionar também com a versão anterior da API (expandir agora, contrair num deploy seguinte).

O teste `deploy/test/run.sh` roda no workflow **Imagens**, depois do smoke test. Ele cobre versão nova, versão quebrada com rollback, versão que já falhou e versão ainda não publicada.

**Instalação** (uma vez, na máquina de produção):

1. Os pacotes do GHCR nascem privados. Depois do primeiro merge com o workflow de publicação, em https://github.com/jeanpereiradacruz?tab=packages, abra `bruzfin-api` e `bruzfin-keycloak` → **Package settings** → **Change visibility** → **Public**. As imagens não têm segredos: senhas e chaves vêm do `.env`.
2. No `.env` de produção, use `BRUZFIN_IMAGE_REGISTRY=ghcr.io/jeanpereiradacruz`.
3. Instale o timer, rodando com o seu usuário (do grupo `docker`):

   ```bash
   sed "s/^User=.*/User=$USER/" /opt/bruzfin/infra/deploy/bruzfin-deploy.service \
     | sudo tee /etc/systemd/system/bruzfin-deploy.service > /dev/null
   sudo cp /opt/bruzfin/infra/deploy/bruzfin-deploy.timer /etc/systemd/system/
   sudo systemctl daemon-reload && sudo systemctl enable --now bruzfin-deploy.timer
   ```

4. Acompanhe com `systemctl status bruzfin-deploy` e `journalctl -u bruzfin-deploy -n 30`.

### Proxy e Tailscale Funnel (KAN-35)

O endereço público é `https://<maquina>.<tailnet>.ts.net`, sem domínio próprio e sem porta aberta na máquina. O Funnel termina o HTTPS (certificado do Tailscale) e entrega ao nginx em `127.0.0.1:8380`. O nginx (`compose/nginx/bruzfin.conf`) faz o seguinte:

- **Rotas:** `/api/` vai para a API. `/realms/bruzfin/` e `/resources/` vão para o Keycloak. Todo o resto recebe 404, inclusive `/admin`, `/realms/master`, o console de conta (`/realms/bruzfin/account`) e as métricas.
- **Limites por IP**, com 429 ao passar:

  | Rota                                                                               | Limite                                                            |
  | ---------------------------------------------------------------------------------- | ----------------------------------------------------------------- |
  | Envios de login, cadastro, recuperar senha e nova senha (`login-actions`, só POST) | 10/min, rajada de 5                                               |
  | Endpoint de token (troca do código e renovação)                                    | 30/min, rajada de 10                                              |
  | Demais páginas do login e tema                                                     | 10/s, rajada de 20 a 40                                           |
  | API                                                                                | 20/s, rajada de 40. O limite por usuário fica no Bucket4j da API. |

- **IP real:** o nginx confia no `X-Forwarded-For` que o Funnel manda. Só o Funnel alcança a porta, e os limites usam esse IP.
- **Cabeçalhos:** HSTS, `nosniff` e `Referrer-Policy: no-referrer` em tudo. Na API também vão `X-Frame-Options: DENY` e `Cache-Control: no-store`. Nas páginas de login, o Keycloak manda a CSP e o `X-Frame-Options` dele. O nginx não mostra a versão.

Teste do proxy com serviços falsos (roda no workflow **Imagens**, antes do build):

```bash
infra/compose/nginx/test/run.sh
```

Ligar o Funnel na máquina de produção (uma vez, depois do `tailscale up`):

1. No admin do Tailscale, em **DNS**, ative **MagicDNS** e **HTTPS Certificates**.
2. Em **Access controls**, permita o Funnel para a máquina. O próprio comando abaixo mostra o link que libera isso.
3. Na máquina, rode `sudo tailscale funnel --bg 8380`. Ele continua ligado depois de reiniciar. Confira com `tailscale funnel status`.
4. Coloque o endereço mostrado em `BRUZFIN_PUBLIC_URL`, no `.env` de produção.

**Console de admin do Keycloak:** ele não passa pelo Funnel. Na própria máquina, abra `http://localhost:8480/admin`. De fora, abra um túnel SSH pelo Tailscale com `ssh -L 8480:127.0.0.1:8480 <usuario>@<maquina>` e acesse o mesmo endereço.

## Backup (KAN-37)

Todo dia às 03:30 (Brasília), o timer `bruzfin-backup` roda `oracle/backup/backup.sh` na máquina de produção:

1. Faz `pg_dump` dos bancos `bruzfin` e `keycloak`, **criptografado com [age](https://age-encryption.org) na saída do `pg_dump`**. O dump aberto nunca vai para o disco. Na máquina de produção fica só a chave **pública**.
2. Envia para o destino (`BACKUP_DESTINATION`):
   - `s3`: um bucket **privado** por API S3, como o Oracle Object Storage (20 GB grátis);
   - `local`: uma pasta em **outro disco ou pendrive**. A pasta precisa ter o arquivo `.bruzfin-backup`; sem ele (disco não montado), o backup falha em vez de gravar no disco errado.

   Nos dois casos, a estrutura é a mesma:
   - `daily/<data>/` todo dia;
   - `weekly/<data>/` também aos domingos;
   - `monthly/<data>/` também no dia 1º.

   O `MANIFEST` (sha256 de cada arquivo) vai por último. Um backup sem ele está incompleto e não é usado.
3. Mantém 7 diários, 4 semanais e 3 mensais, e apaga os mais antigos.

Falhas aparecem em `systemctl status bruzfin-backup` (estado `failed`) e em `journalctl -u bruzfin-backup`. Não há email de aviso.

O teste `oracle/backup/test/run.sh [s3|local]` roda no workflow **Imagens** para os dois destinos, e também localmente (precisa do `age`). Ele faz backups em 10 datas simuladas e confere a retenção, a criptografia e a falha com o banco fora do ar. Depois restaura num PostgreSQL novo e confere os valores, o dono das tabelas e a RLS.

### Chave do backup (uma vez, guardada fora da máquina de produção)

```bash
age-keygen -o bruzfin-backup.key   # mostra a chave pública: age1...
```

- Guarde **`bruzfin-backup.key`** (a privada) no gerenciador de senhas e numa cópia offline, como um pendrive. **Sem ela não há como restaurar**, e ela não deve ficar na nuvem.
- A chave pública (`age1...`) vai no `BACKUP_AGE_RECIPIENT`.

### Instalação na máquina de produção

1. **Destino:**
   - `local`: monte o outro disco ou pendrive (montagem automática no boot, pelo `/etc/fstab` ou pelo gerenciador de discos), crie a pasta e marque-a com `sudo touch <pasta>/.bruzfin-backup`;
   - `s3` (Oracle): crie o bucket `bruzfin-backup` em Object Storage (já nasce privado) e anote o _namespace_. Em Perfil, vá em **Customer secret keys**, gere uma chave e anote a _access key_ e a _secret_, que só aparece uma vez.
2. Na máquina:

```bash
sudo apt-get install -y age
sudo install -d -m 700 /etc/bruzfin
sudo install -m 600 /opt/bruzfin/infra/oracle/backup/backup.env.example /etc/bruzfin/backup.env
sudo nano /etc/bruzfin/backup.env   # chave pública e destino (pasta local ou bucket S3)
sudo cp /opt/bruzfin/infra/oracle/backup/bruzfin-backup.{service,timer} /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now bruzfin-backup.timer
sudo systemctl start bruzfin-backup && journalctl -u bruzfin-backup -n 20   # primeiro backup agora
```

### Restaurar

A restauração **apaga o conteúdo atual** dos bancos. Ela para a API e o Keycloak durante o processo e sobe os dois no fim.

```bash
scp bruzfin-backup.key <usuario>@<maquina>:/tmp/   # só durante a restauração
ssh <usuario>@<maquina>
set -a; source /etc/bruzfin/backup.env; set +a
export BACKUP_AGE_IDENTITY=/tmp/bruzfin-backup.key
/opt/bruzfin/infra/oracle/backup/restore.sh --listar                         # backups completos, o mais novo primeiro
/opt/bruzfin/infra/oracle/backup/restore.sh --confirmar                      # o diário mais novo
/opt/bruzfin/infra/oracle/backup/restore.sh --confirmar monthly/<data>       # ou um específico
shred -u /tmp/bruzfin-backup.key
```

Antes de mexer no banco, o script confere o `MANIFEST` e se a chave abre todos os arquivos. Numa máquina nova, suba antes só o PostgreSQL (`docker compose ... up -d postgres`) para o init criar os papéis `bruzfin` e `keycloak`.

## Parar

```bash
docker compose -f infra/compose/docker-compose.yml down      # para (mantém os dados)
docker compose -f infra/compose/docker-compose.yml down -v   # para e APAGA os dados
```
