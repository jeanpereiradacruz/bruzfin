# @bruzfin/mobile

App Android do BruzFin: Expo SDK 58, React Native 0.88 (New Architecture), Expo Router, Unistyles 3.

## Estrutura

```
src/
  app/              # rotas do Expo Router (arquivos finos que só exportam telas)
  presentation/     # telas, componentes e tema (Unistyles + @bruzfin/design-tokens)
  infrastructure/   # adapters: login (expo-auth-session), API (orval), config, FLAG_SECURE
  composition/      # composition root: liga casos de uso do @bruzfin/core aos adapters
```

## Pré-requisitos para rodar no Android

- Node 24 e pnpm 12 (ver README da raiz)
- **JDK 17** (`JAVA_HOME` apontando para ele)
- Android SDK em `~/Android/Sdk` com: **Platform 37**, **Build-Tools 37.0.0**, **NDK 27.1.12297006** e um emulador (ou celular com depuração USB)
- Variáveis de ambiente:

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
```

## Comandos

```bash
pnpm android        # gera o projeto nativo, compila e instala o dev build no emulador
pnpm start          # inicia o Metro para o dev build já instalado
pnpm test           # testes (Jest + React Native Testing Library)
pnpm typecheck
pnpm check:deps     # confere se as versões batem com o Expo SDK
```

A pasta `android/` é gerada pelo `expo prebuild` e não é versionada; toda configuração nativa fica no `app.json` e em config plugins.

## Login (OAuth2 + PKCE)

- "Entrar" e "Criar conta" abrem a página do BruzFin no Keycloak pelo navegador seguro do sistema
  (Custom Tabs), com Authorization Code + PKCE (S256) e validação de `state`. O app nunca vê a senha.
  "Criar conta" usa `prompt=create` (cadastro direto).
- O retorno chega por `bruzfin://auth/callback` (`scheme` do app.json); `src/app/+native-intent.tsx`
  impede o router de tratar esse link como rota.
- Depois do login o app chama `GET /api/v1/me`; só com o perfil confirmado a sessão é criada e a guarda
  de rotas (`Stack.Protected` em `src/app/_layout.tsx`) leva ao Início.
- Configuração por `EXPO_PUBLIC_*` (ver `.env.example`). Em desenvolvimento, sem `.env`, vale o ambiente
  local; em release todas são obrigatórias e HTTPS.

## Sessão segura

- Tokens e perfil ficam cifrados no **Android Keystore** (`expo-secure-store`,
  `src/infrastructure/storage/secureStorage.ts`); nunca em AsyncStorage nem em logs. Ao reabrir o app,
  a splash espera a sessão ser restaurada e, se o access token venceu, ele é renovado antes.
- O cliente HTTP pede o token ao `SessionManager` (`@bruzfin/core`) em cada requisição: falta menos de
  1 minuto para vencer → renova antes; resposta 401 → renova e repete **uma** vez. Várias requisições
  ao mesmo tempo geram uma única renovação (o Keycloak rotaciona o refresh e recusa o reuso).
- Refresh recusado (revogado ou sessão expirada) → volta à tela de entrada com "Sua sessão expirou".
- **Sair** (Configurações, pelo avatar no Início) apaga os tokens do aparelho e encerra a sessão no
  Keycloak (logout com o refresh token). Sem internet, apaga do mesmo jeito e revoga depois.
- **Bloqueio opcional** com biometria ou PIN do aparelho (`expo-local-authentication`), ligado nas
  Configurações: pede ao abrir o app e ao voltar depois de 5 minutos em segundo plano. A tela de
  bloqueio fica sobre o conteúdo; o `FLAG_SECURE` já esconde a prévia nos apps recentes.

Rodando local no emulador ou celular (USB):

```bash
docker compose -f infra/compose/docker-compose.yml up -d                     # Keycloak em :8180
(cd services/api && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local)  # API em :8280
adb reverse tcp:8280 tcp:8280 && adb reverse tcp:8180 tcp:8180 && adb reverse tcp:8281 tcp:8281  # localhost do aparelho → máquina
pnpm start                                                                    # Metro em :8281
```

As portas 8080 e 8081 ficam livres para outras aplicações: a API usa 8280 (`BRUZFIN_API_PORT` muda) e o
Metro 8281. O dev build já sai com a porta do Metro embutida (`pnpm android` = `expo run:android --port 8281`);
um dev build antigo, feito com a 8081, precisa ser refeito.

Usuários de teste: `usuario@bruzfin.local` e `convidado@bruzfin.local`, senha `Teste1234`. Errar a senha 5 vezes bloqueia a conta por
alguns minutos (proteção contra força bruta do realm).

## Lar

Configurações → **Lar**: nome do lar (editável), membros e papel de cada um, **código de convite**
(48 horas, uso único, compartilhado pelo menu do Android) e **entrar em outro lar** com um código
(só aparece enquanto o usuário está sozinho no lar dele). Telas falam com o `HouseholdService` do
core; a API é chamada pelo `ApiHouseholdGateway`. Ao entrar ou renomear, o lar guardado na sessão
(Keystore) é atualizado.

## Contas e cartões

Aba **Contas** (`AccountsScreen`): um card por conta ou cartão. A conta mostra o saldo atual; o cartão
mostra o limite e o próximo fechamento ("Fecha em 10/11"; dia 31 em mês curto vira o último dia,
calculado no `@bruzfin/core`). O "+" e o toque num card abrem o formulário (`/conta` e
`/conta?id=...`, `AccountFormScreen`):

- tipo, nome, saldo atual (conta) ou limite, dias de fechamento e vencimento e a conta que paga a
  fatura (cartão), **visibilidade** (Compartilhada · Só minha) e "Somar no saldo da tela Início";
- o formulário só oferece para pagar a fatura as contas que todos que veem o cartão também veem;
  editando, conta não vira cartão e só quem criou muda a visibilidade (regras da API);
- valores digitados em pt-BR viram centavos (`Money`) e vão para a API como texto decimal, sem float;
  `validateAccountForm` (core) mostra o erro no campo antes de ir à rede;
- excluir pede confirmação. A lista de lançamentos de cada conta chega na fase 6.

## Leitura offline

Com o servidor fora do ar (sem internet ou o computador da produção desligado), o app mostra o que já tinha
carregado, com o aviso **"Sem conexão · atualizado hoje às 15:42"**.

- `infrastructure/offline/offlineFetch.ts`: o `fetch` do cliente da API guarda as respostas 200 das consultas
  (`/me`, `/household`, `/accounts`, `/transactions`, `/summary`, `/charts`, `/review`, `/categories`, `/merchants`,
  `/tags`) por usuário
  e endereço. Sem resposta em 15 s, erro de rede ou 502/503/504 do proxy, devolve a última guardada e avisa o
  `ConnectionMonitor` (core). Gravações nunca usam o cache: falham como antes.
- `EncryptedResponseCache`: um arquivo por resposta em `<documentos do app>/offline-cache`, cifrado com
  **AES-256-GCM** (`expo-crypto`), o endereço como dado autenticado e o nome do arquivo como SHA-256 do endereço.
  A chave fica no SecureStore (Keystore). Nada em texto aberto, nada em log.
- Sair, excluir a conta ou sessão expirada apaga os arquivos e a chave (`clearOfflineDataOnSessionEnd`).
- Enquanto offline, o app testa o servidor a cada 20 s e ao voltar para o primeiro plano; quando ele responde, o
  aviso some e as telas abertas recarregam.
- Sem conexão, salvar e excluir ficam desabilitados com explicação (`PrimaryButton`, `DangerTextButton`, conta).
  Lançar offline fica para depois.
- A sessão não cai por falta de conexão: só quando o Keycloak recusa a renovação (`invalid_grant`).
- E2E em `.maestro/offline.yaml` (modo avião).

## Início e lista do mês

- **Início** (`HomeScreen`): mês com ‹ › (não passa do mês atual), filtro **Lar · Só eu**, saldo do mês com
  entradas ▲ e saídas ▼ (vindos de `GET /api/v1/summary`, sem "Não conta nos gastos"), aviso dentro do app para
  categoria com 80% ou mais do limite, as 5 categorias com mais gasto e os 4 últimos lançamentos. "Só eu" usa o
  `scope=MINE` da API e mostra só os lançamentos que o usuário fez.
- **Aba Contas** (`MonthTransactions`): abaixo do carrossel, os lançamentos do mês agrupados por dia ("Hoje, 2
  nov."), com filtro **Saídas · Entradas · Todas**, contagem e total. Tocar num lançamento abre a edição.
- `useRemote` recarrega ao voltar para a tela (outro membro do lar pode ter lançado algo) e descarta respostas
  atrasadas de um mês anterior. Valores sempre com sinal e seta, nunca só cor.

## Lançamentos

O **+** da barra de abas abre `/nova-compra` (`TransactionFormScreen`); a mesma tela corrige um lançamento com
`/nova-compra?id=...` e aceita `accountId` e `direction=IN` para já vir preenchida.

- Seletor **▼ Saída · ▲ Entrada**, valor, estabelecimento (ou origem), categoria, conta, data e tags.
- Digitar o estabelecimento sugere os cadastrados (sem diferenciar acentos); escolher um preenche a categoria e as
  tags padrão dele, que continuam editáveis. Editar o nome depois solta o vínculo com o cadastro.
- Saída mostra as categorias de Saídas e "Não conta nos gastos"; entrada, as de Entradas e "Não conta nos
  gastos". Trocar a direção solta a categoria que não serve mais.
- Data: **Hoje**, **Ontem** ou digitada como `02/11/2026` (validada, até um ano à frente).
- `validateTransactionForm` (core) mostra o erro em cada campo antes de ir à rede; o valor vira centavos (`Money`)
  e vai para a API como texto decimal positivo. Excluir pede confirmação ("O saldo da conta será recalculado").
- Sem nenhuma conta, a tela convida a cadastrar a primeira. E2E em `.maestro/transactions.yaml`.

## Cadastros

Aba **Cadastros** (`RegistryScreen`), com seletor Categorias · Estabelecimentos · Tags. Tudo é do lar:
os membros veem e editam os mesmos cadastros, recarregados sempre que a aba volta a ficar visível.

- **Categorias** agrupadas por tipo: ▼ Saídas, ▲ Entradas e **Não conta nos gastos** (transferência
  entre contas e pagamento de fatura, que ficam fora dos totais e dos gráficos). A API cria as categorias
  padrão no primeiro acesso. O formulário (`/categoria`, `CategoryFormScreen`) tem nome, tipo, ícone e
  limite mensal opcional (só Saídas). Excluir pede a categoria que recebe os estabelecimentos e
  lançamentos; a única categoria de um tipo não pode ser excluída.
- **Estabelecimentos** (`/estabelecimento`, `MerchantFormScreen`): nome, nome no extrato (para a
  importação reconhecer), categoria e tags padrão (digitadas ou tocando nas sugestões do lar).
- **Tags**: criar e renomear na própria linha; o nome é normalizado como na API (`#Compras do Mês` vira
  `compras-do-mes`). Excluir esconde a tag e mostra **Desfazer** por 5 segundos; só depois a exclusão vai
  para a API (ou na hora, se a pessoa sair da aba).
- Os formulários usam as peças de `components/form.tsx` (as mesmas do formulário de conta) e validam no
  `@bruzfin/core` antes de ir à rede. E2E em `.maestro/registry.yaml`.

## E2E (Maestro)

```bash
maestro test .maestro      # cadastro, login, recuperar senha, cancelamento, continuar logado, sair e contas; precisa do ambiente local e do dev build
```

- Os fluxos abrem o app pelos subfluxos de `.maestro/subflows/`, que conectam o dev build ao Metro em
  `localhost:8281` pelo link do dev client (a porta não é a padrão, então o launcher não acha o servidor sozinho).
- O cadastro (`signup.yaml`) lê o link de confirmação no Mailpit (`http://localhost:8025`): o Keycloak
  local precisa estar mandando email para o Mailpit (padrão do `.env.example`), não para o Brevo.
- Recuperar senha (`reset-password.yaml`) também lê o link no Mailpit e cria antes um usuário novo pelo
  admin do Keycloak local (`KEYCLOAK_ADMIN_USER`/`KEYCLOAK_ADMIN_PASSWORD`, padrão `admin`/`admin-local`;
  outros valores: `maestro test -e KEYCLOAK_ADMIN_PASSWORD=... .maestro`), para não trocar a senha do
  usuário de teste.
- Se o Custom Tab do login ficar em branco no emulador (log do Chrome com `GrContext creation failed`),
  suba o emulador com renderização por software: `emulator -avd <nome> -gpu swiftshader_indirect`.

## Segurança

- `FLAG_SECURE` ligado (`expo-screen-capture`): sem prints, gravação de tela ou prévia na lista de apps recentes.
- `allowBackup: false`: os dados do app não vão para o backup do Google.
- Para tirar prints durante o desenvolvimento (testes visuais), inicie o Metro com
  `EXPO_PUBLIC_ALLOW_SCREEN_CAPTURE=1 pnpm start`. A exceção só vale em build de desenvolvimento.

## APK de produção (KAN-38)

O APK é gerado na própria máquina, sem conta na Expo: `expo prebuild` + Gradle.

**Uma vez só:**

1. Crie a chave de assinatura com `scripts/create-release-key.sh`. Ela fica fora do repositório, em `~/.config/bruzfin/release/` (`bruzfin-release.p12` + `signing.env`, com permissão 600).
   - **Guarde os dois arquivos no gerenciador de senhas.** O `.p12` vai em base64: `base64 -w0 bruzfin-release.p12`.
   - Sem essa chave, o Android recusa atualizar o app instalado: seria preciso desinstalar e instalar de novo.
2. Copie `.env.production.example` para `.env.production` (não vai para o git) e preencha com o endereço público do Funnel.

**A cada versão:**

```bash
apps/mobile/scripts/build-apk.sh   # gera apps/mobile/dist/bruzfin-<versão>-<versionCode>.apk
```

- O `versionCode` é o número de commits da branch, então cada build novo é aceito como atualização.
- A assinatura de release vem de `plugins/with-release-signing.js`. Ele lê a chave do ambiente na hora do build e nunca usa a chave de debug.
- O script confere o APK antes de entregar:
  - assinatura própria, e não a de debug;
  - endereços de produção embutidos;
  - nenhum `localhost`.

  O `src/infrastructure/config/env.ts` também recusa endereço sem HTTPS em release.
- **Instalar no celular:** passe o `.apk` para o celular (cabo, Google Drive ou Telegram) e abra. Na primeira vez, o Android pede para permitir a instalação desse app de origem. Com cabo: `adb install -r dist/bruzfin-….apk`.

## Importar e "Para revisar"

- Tela `/importar` (Contas → "Importar extrato e revisar compras", ou o aviso "n compras para revisar" no Início).
- O extrato (.csv, .xlsx, .xls, .ofx, até 2 MB) é escolhido com `expo-document-picker`
  (`infrastructure/files/pickStatementFile.ts`, injetado como `pickFile`) e enviado em multipart. A API mostra
  como leu o arquivo; sem cabeçalho reconhecido, o usuário escolhe as colunas de data, descrição e valor.
- Tudo vai para a fila "Para revisar": **Adicionar** (com a sugestão, ou escolhendo a categoria quando não há),
  **Ignorar** e **Adicionar todos com sugestão** (deixa de fora os que parecem repetidos). Offline, a fila só
  aparece para leitura.

## Dica de build

`pnpm android` compila só para a arquitetura do aparelho conectado. Rodando o Gradle direto,
use `./gradlew installDebug -PreactNativeArchitectures=x86_64` (emulador) ou `arm64-v8a` (celular)
para não compilar o código nativo para 4 arquiteturas.
