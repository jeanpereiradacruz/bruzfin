# services/api

API do BruzFin: **Java 25** + **Spring Boot 4.1** (Maven), monólito modular com **Spring Modulith 2.1** e arquitetura hexagonal.

## Estrutura

Cada subpacote direto de `com.bruzfin.api` é um módulo (Spring Modulith). Dentro de cada módulo:

```
<modulo>/
  domain/                  # modelo puro (records, value objects) — sem Spring, JPA ou Jackson
  application/
    port/in/               # casos de uso oferecidos (interfaces)
    port/out/              # o que o módulo precisa de fora (repositórios, publicadores)
    service/               # implementação dos casos de uso — sem Spring (só @Transactional)
  adapter/
    in/web/                # controllers REST + DTOs
    out/persistence/       # entidades JPA e repositórios
    out/messaging/         # Kafka
    config/                # @Configuration que liga casos de uso e adapters
```

O módulo `about` (`GET /api/v1/about`) é o exemplo de referência. Módulos atuais:

| Módulo | O que faz |
|---|---|
| `identity` | usuário da API, criado no primeiro acesso a partir do token (`GET /api/v1/me`); publica `UserProvisioned` e preenche o escopo de acesso de cada requisição |
| `household` | lar (monitoramento de conta compartilhado): lar automático, membros, convites (`/api/v1/household`) |
| `accounts` | contas e cartões do lar, Compartilhada ou Só minha (`/api/v1/accounts`); expõe `AccountDirectory` e soma ao saldo o que vier de `AccountMovements`; implementa `HouseholdDataProbe` |
| `catalog` | cadastros do lar: categorias, estabelecimentos e tags (`/api/v1/categories`, `/merchants`, `/tags`); expõe `CatalogDirectory` e pede a `CategoryEntries` os lançamentos de cada categoria; implementa `HouseholdDataProbe` |
| `transactions` | lançamentos: compras e entradas (`/api/v1/transactions`); implementa `AccountMovements` (saldo das contas), `CategoryEntries` e `HouseholdDataProbe` |
| `imports` | importação de extrato (`/api/v1/imports`) e fila "Para revisar" (`/api/v1/review`): sugestão, duplicidade e confirmação; usa `AccountDirectory`, `CatalogDirectory`, `TransactionQueries` e `TransactionRecorder` |
| `insights` | resumo do mês (`/api/v1/summary`) e gráficos do usuário (`/api/v1/charts`); lê `TransactionQueries`, `CatalogDirectory` e `AccountDirectory` |
| `about` | nome e versão da API |
| `platform` | técnico, sem regra de negócio: segurança (Resource Server), rate limit, OpenAPI, health check do Kafka, transações com Row-Level Security |
| `shared` | núcleo compartilhado (aberto): `UuidV7`, escopo de acesso (`AccessScope`) |

Os módulos conversam pela API pública (o pacote raiz de cada um) e por eventos: `household` ouve o
`UserProvisioned` da identidade e implementa `HouseholdMembership`, que a identidade usa no `/me`.
A identidade não conhece o módulo do lar. Do mesmo jeito, `transactions` depende de `accounts` e `catalog`,
e nunca o contrário: contas e cadastros declaram interfaces (`AccountMovements`, `CategoryEntries`) que os
lançamentos implementam.

## Segurança

- **OAuth2 Resource Server**: toda rota exige access token do realm `bruzfin`, exceto `/actuator/health/**` (e `/v3/api-docs` quando `bruzfin.security.public-api-docs=true`, ligado só no profile `local`).
- Valida assinatura (JWKS do Keycloak, com cache), validade (tolerância de 60 s), emissor (`bruzfin.security.issuer-uri` / `BRUZFIN_AUTH_ISSUER_URI`, obrigatório) e audience `bruzfin-api`.
- Exige `email_verified=true`, `sub` e `email` no token: sem token **401**, email não confirmado **403**. Erros em Problem Details (RFC 9457), sem stack trace e sem ecoar o token.
- Sem sessão, sem CSRF (só Bearer), CORS desligado até existir o web (`bruzfin.security.cors-allowed-origins`), CSP `default-src 'none'`.
- **Rate limit** (Bucket4j no Valkey): 120 req/min por usuário e 30 req/min por IP sem token; excesso responde **429** com `Retry-After`. Se o Valkey cair, as requisições passam e o problema vai para o log (fail-open).

## Lar e Row-Level Security

- No primeiro acesso a identidade grava o usuário e publica `UserProvisioned` na mesma transação
  (registro de eventos do Modulith). O módulo do lar cria "Lar de <primeiro nome>" logo depois do
  commit, ainda na mesma requisição; se falhar, a publicação fica pendente e é reenviada ao reiniciar.
- Convite: código de 8 caracteres (Crockford Base32, `SecureRandom`), guardado só como SHA-256,
  48 horas e uso único; gerar outro invalida o anterior. Ao aceitar, o lar automático do convidado é
  descartado se ele estiver sozinho e sem dados (módulos com dados implementam `HouseholdDataProbe`);
  senão o aceite é recusado. 5 códigos errados em 15 minutos bloqueiam o usuário por esse tempo
  (contador no Valkey; sem Valkey o aceite falha).
- Erros do lar vêm em Problem Details com `code` estável (`household.invite-expired`, ...).
- **RLS**: `household`, `household_member`, `household_invite`, `account`, `category`, `merchant`, `tag`,
  `merchant_tag`, `transaction_entry` e `transaction_entry_tag` têm `FORCE ROW LEVEL SECURITY`.
  Cada transação informa `app.user_id` e `app.household_id` com `SET LOCAL`: o
  `RowLevelSecurityTransactionManager` faz isso a partir do `AccessScopeHolder` (preenchido depois
  da autenticação), e os casos de uso do lar também o fazem pela porta `DataScope`. Sem escopo,
  nenhuma linha dessas tabelas aparece. A API precisa conectar com um usuário **sem superusuário**
  (superusuário ignora a RLS); os testes de integração usam um assim.

## Contas e cartões

- Tipos: conta corrente, poupança, dinheiro (com **saldo atual**) e cartão de crédito (limite, dia de
  fechamento, dia de vencimento e conta que paga a fatura). Conta não vira cartão nem o contrário.
- **Visibilidade**: `SHARED` (todos do lar veem e editam) ou `PRIVATE` (só o dono). Só o dono troca a
  visibilidade. A regra `household_id = meu lar AND (visibility = 'SHARED' OR owner_id = eu)` está no
  SQL do `JdbcAccountRepository` e na política de RLS da tabela `account` (migração V4).
- Quem vê o cartão precisa ver a conta que paga a fatura: cartão compartilhado só é pago por conta
  compartilhada, e conta privada só paga cartão privado do mesmo dono. O cartão guarda uma cópia da
  visibilidade e do dono da conta pagadora, presa por chave estrangeira com `ON UPDATE CASCADE`; como
  chaves estrangeiras ignoram a RLS, a restrição `account_payment_visible_ck` recusa até a mudança feita
  por quem não enxerga o cartão (cartão "Só minha" de outro membro). Conta que paga cartão não é excluída.
- Valores em reais como texto decimal na API (`"5420.18"`), `NUMERIC(19,2)`/`BigDecimal` no banco e
  no domínio; até 50 contas e cartões visíveis por usuário. Erros com `code` estável (`account.pays-a-card`, ...).
- O DETAIL de uma restrição violada traz a linha inteira: fica fora das exceções
  (`logServerErrorDetail=false` no driver) e do log do PostgreSQL (`log_error_verbosity=terse` no compose).

## Cadastros (categorias, estabelecimentos e tags)

- Tudo é do lar: todos os membros veem e editam. A RLS (migração V5) filtra por `household_id`, e as chaves
  estrangeiras compostas `(id, household_id)` impedem um estabelecimento de apontar para categoria ou tag de
  outro lar.
- **Categoria**: tipo `EXPENSE` (Saídas), `INCOME` (Entradas) ou `TRANSFER` (Não conta nos gastos: transferência
  entre contas e pagamento de fatura, fora dos totais e dos gráficos), ícone de uma lista fixa e limite mensal
  opcional (só Saídas). O lar recebe as **categorias padrão na primeira listagem** (`ON CONFLICT DO NOTHING`
  para listagens simultâneas). Excluir exige `moveTo` (outra categoria do mesmo tipo), que recebe os
  estabelecimentos; sempre sobra uma categoria de cada tipo. Até 100 por lar.
- **Estabelecimento**: nome, nome no extrato (a importação compara pela forma sem acentos e em maiúsculas,
  única no lar), categoria e até 10 tags padrão; tags novas são criadas junto. Até 2.000 por lar.
- **Tag**: minúsculas sem acento, números e hífens (`#Compras do Mês` vira `compras-do-mes`), com a contagem de
  usos. Excluir tira a tag dos estabelecimentos; o "Desfazer" do app só envia a exclusão depois do prazo. Até 500.
- Nomes únicos no lar sem diferenciar maiúsculas (índices únicos; a violação vira `catalog.*-name-taken`).
- Estabelecimentos e tags contam como dados do lar no convite; as categorias padrão, não.
- Excluir uma categoria move também os lançamentos dela; o tipo de uma categoria com lançamentos não muda
  (`catalog.category-kind-in-use`).

## Lançamentos

- Compra (`OUT`) ou entrada (`IN`): valor positivo, descrição (estabelecimento ou origem), estabelecimento
  cadastrado opcional, categoria, conta, data e até 10 tags (criadas no lar se faltarem). Saída só com categoria
  de Saídas ou "Não conta nos gastos"; entrada só com Entradas ou "Não conta nos gastos". Guarda quem lançou.
- **Visibilidade herdada da conta**: o lançamento guarda uma cópia da visibilidade e do dono da conta, presa
  por chave estrangeira composta com `ON UPDATE CASCADE`. Tornar a conta "Só minha" esconde os lançamentos dela
  na hora. Mesma regra no SQL do `JdbcTransactionRepository` e na RLS (migração V6). Qualquer pessoa que vê o
  lançamento pode corrigi-lo ou excluí-lo.
- **Saldo**: o saldo atual da conta é o saldo guardado mais as entradas e menos as saídas. Corrigir o "Saldo
  atual" no formulário guarda a diferença, e os lançamentos seguintes continuam somando. Cartão não tem saldo.
- Excluir a conta exclui os lançamentos dela; excluir um estabelecimento mantém o lançamento (com a descrição)
  sem o vínculo; excluir uma tag a tira dos lançamentos.
- Mover os lançamentos de uma categoria excluída alcança também os de contas privadas de outros membros: só
  durante essa operação a API define `app.category_scope` (origem) e `app.category_target` (destino), e as
  políticas `transaction_entry_category_move*` liberam apenas essas linhas, só para trocar para o destino.
- Lista por mês (`?month=AAAA-MM`, filtros de conta e direção), do mais recente para o mais antigo, até 2.000.

## Resumo do mês

- `GET /api/v1/summary?month=AAAA-MM&scope=HOUSEHOLD|MINE`: **Lar** soma tudo o que o usuário vê; **Só eu**,
  só o que ele lançou. Entradas = lançamentos em categorias de Entradas; saídas = em categorias de Saídas;
  saldo = entradas − saídas. Categorias "Não conta nos gastos" ficam fora de tudo.
- Gastos por categoria do maior para o menor, com o limite mensal, o percentual usado (arredondado para baixo),
  `nearLimit` a partir de 80% (o aviso dentro do app) e `overLimit` acima do limite.
- O resumo não tem tabelas: lê `TransactionQueries` (todos os lançamentos visíveis do mês, sem o limite de 2.000 da
  lista) e `CatalogDirectory` na mesma transação, com a RLS do usuário.

## Gráficos

- Cada usuário tem os **seus** gráficos (tabela `chart`, migração V7): nem os outros membros do lar veem. A RLS é
  `household_id = meu lar AND owner_id = eu`. Na primeira visita entram dois padrão ("Gastos por categoria" em
  rosca no mês e "Entradas x saídas" em barras nos últimos 6 meses); `chart_board` lembra que já entraram, para não
  voltarem depois que o usuário excluir todos. Até 20 por usuário.
- Configuração (`ChartConfig`): tipo `BAR`/`LINE`/`DONUT`, dados `OUT`/`IN`/`IN_OUT`/`BALANCE`, agrupar por
  `NONE`/`CATEGORY`/`MERCHANT`/`TAG`/`ACCOUNT`, período `THIS_MONTH`/`LAST_6_MONTHS`/`THIS_YEAR`/`CUSTOM` (até 24
  meses). Recusadas: saldo agrupado ou em rosca, entradas x saídas agrupadas, rosca sem grupos.
- `GET /api/v1/charts/data` calcula na hora (`ChartResult`) com `TransactionQueries.between`, as categorias, os
  estabelecimentos e as contas visíveis: um valor por mês em cada série, os 5 maiores grupos e o resto em "Outros".
  "Não conta nos gastos" fica de fora e "Só eu" usa quem lançou, como no resumo. Por tag, um lançamento com duas
  tags conta nas duas; sem tag vai para "Sem tag". O mês atual é o de São Paulo.

## Fila "Para revisar"

- Tudo o que vem de arquivo do banco ou de notificação do celular entra na tabela `review_item` (migração V8) e só
  vira lançamento quando alguém confirma (`POST /api/v1/review/{id}/confirm`, pelo mesmo caso de uso da tela,
  via `TransactionRecorder`). O item herda a visibilidade e o dono da conta, com a mesma regra e RLS dos lançamentos.
- **Sugestão** (Chain of Responsibility, `SuggestionRule`): (1) um estabelecimento cujo nome no extrato (ou nome)
  aparece no texto como palavras inteiras (`Merchant.foundIn`, no catálogo), se a categoria dele serve para a
  direção; (2) a última confirmação com o mesmo texto, comparado sem acentos, números nem "R$"
  (`BankText.key`); (3) nenhuma, e o usuário escolhe a categoria.
- **Duplicidade** entre as três origens: mesma conta, direção e valor, até 3 dias de diferença. Primeiro um
  lançamento que ainda não seja "o original" de outro item; senão um item pendente de outra origem ainda sem par.
  Cada original tem um par só: duas compras iguais no mesmo dia continuam sendo duas. Duplicados ficam de fora do
  "adicionar todos".
- O mesmo aviso ou linha (mesma origem e `sourceKey`) não entra duas vezes: `fingerprint` = SHA-256 da origem e da
  chave, único por lar mesmo nas linhas que a RLS esconde.

## Importação de extrato

- `POST /api/v1/imports/preview` mostra como o arquivo foi lido (colunas, 5 linhas, colunas reconhecidas);
  `POST /api/v1/imports?accountId=…` põe as compras na fila "Para revisar" (multipart, campo `file`, até 2 MB).
- O formato vem do conteúdo, não do nome (Strategy em `adapter/out/file`): `.xlsx`/`.xls` (Apache POI, primeira
  aba, com limite contra *zip bomb*), OFX 1 e 2 (lido por expressões, sem parser XML: nada de DTD nem entidades) e,
  por último, CSV (separador `;`, `,` ou tabulação; UTF-8 ou Windows-1252). PDF é recusado.
- Planilhas: o cabeçalho é procurado nas 30 primeiras linhas ("Data", "Histórico"/"Descrição"/"title",
  "Valor"/"amount"); sem ele, o app manda `dateColumn`, `descriptionColumn` e `amountColumn`. Valores como
  `1.234,56`, `-45,90`, `(12,30)`, `45.90`; datas `02/11/2026`, `2026-11-02`, `20261102`.
- Sinal: negativo é saída. Em planilha de **cartão**, positivo é compra (`positiveIsExpense` muda isso).
- Ficam de fora: linhas sem data ou valor, `SALDO…` e valores zerados. Reenviar o mesmo arquivo não repete nada:
  a chave é o `FITID` do OFX ou, nas planilhas, data + valor + texto + a ordem entre linhas iguais.

## Regras verificadas no build

- **ArchUnit** (`HexagonalArchitectureTest`): domínio puro; aplicação sem adapters e sem framework; adapters de entrada e saída independentes; controllers só em `adapter.in.web`; entidades JPA só em `adapter.out.persistence`. Cada regra também é testada contra um exemplo com violações (`com.bruzfin.archfixture`), para garantir que ela realmente pega o erro.
- **Spring Modulith** (`ModularityTest`): módulos sem ciclos e só pela API pública.
- Compilação com `-Xlint:all -Werror`.

## Comandos

```bash
./mvnw verify                      # compila, testes unitários, arquitetura e integração
./mvnw spring-boot:run -Dspring-boot.run.profiles=local   # precisa do Docker Compose (infra/README.md)
```

- Testes de integração (`*IT`) usam **Testcontainers** com Keycloak 26 (mesmo realm do compose), PostgreSQL 18, Valkey 8 e Kafka 4, nas mesmas versões do compose (`TestcontainersConfiguration`), e precisam de Docker. Sem Docker eles são pulados. Os tokens são obtidos pelo mesmo fluxo do app (Authorization Code + PKCE, `KeycloakPkce`).
- **Contrato OpenAPI**: o `BruzfinApiApplicationIT` compara o `/v3/api-docs` com `packages/api-client/openapi.json`. Mudou a API? `./mvnw verify -Dbruzfin.openapi.update=true` e depois `pnpm --filter @bruzfin/api-client generate`.
- O profile `local` lê `BRUZFIN_DB_*`, `BRUZFIN_VALKEY_*` e `BRUZFIN_KAFKA_BOOTSTRAP_SERVERS`. Os padrões batem com o `infra/compose/.env.example`.
- O profile `prod` (imagem Docker, `infra/compose/docker-compose.prod.yml`) não tem valores padrão: se faltar alguma variável, a API não sobe. Ele também lê `BRUZFIN_AUTH_ISSUER_URI`, que é o emissor público, e `BRUZFIN_AUTH_JWK_SET_URI`, de onde vêm as chaves do token pela rede interna do Keycloak. A imagem é montada a partir do `.jar`: `./mvnw -DskipTests package && docker build -t bruzfin-api .`
- O Maven Wrapper baixa o Maven 3.10.0 e confere o SHA-256 da distribuição.

## Endpoints

| Rota | Descrição |
|---|---|
| `GET /api/v1/me` | perfil do usuário autenticado (criado no primeiro acesso), com o lar e o papel (`OWNER`/`MEMBER`) |
| `GET /api/v1/household` | lar do usuário com os membros |
| `PATCH /api/v1/household` | troca o nome do lar |
| `POST /api/v1/household/invites` | gera um código de convite (201) |
| `POST /api/v1/household/invites/accept` | entra no lar do código |
| `GET /api/v1/accounts` | contas e cartões que o usuário vê, na ordem de criação |
| `POST /api/v1/accounts` | cria conta ou cartão (201 com `Location`) |
| `GET/PUT/DELETE /api/v1/accounts/{id}` | lê, altera ou exclui (204); a privada de outro membro responde 404 |
| `GET/POST /api/v1/categories` | categorias do lar (cria as padrão no primeiro acesso) / cria |
| `PUT /api/v1/categories/{id}` · `DELETE …?moveTo=` | altera / exclui movendo para outra do mesmo tipo |
| `GET/POST /api/v1/merchants` · `PUT/DELETE /api/v1/merchants/{id}` | estabelecimentos com categoria e tags padrão |
| `GET/POST /api/v1/tags` · `PUT/DELETE /api/v1/tags/{id}` | tags com contagem de uso |
| `GET /api/v1/transactions?month=AAAA-MM` · `POST` | lançamentos do mês (filtros `accountId`, `direction`) / lança |
| `GET/PUT/DELETE /api/v1/transactions/{id}` | lê, corrige ou exclui um lançamento |
| `GET /api/v1/summary?month=AAAA-MM&scope=` | resumo do mês (Lar · Só eu) para a tela Início |
| `GET/POST /api/v1/charts` · `PUT/DELETE /api/v1/charts/{id}` | gráficos do usuário (cria os padrão no primeiro acesso) |
| `PUT /api/v1/charts/order` | nova ordem dos gráficos |
| `GET /api/v1/charts/data?type=&data=&groupBy=&period=&from=&to=&scope=` | números de um gráfico ou da prévia (Lar · Só eu) |
| `GET /api/v1/review` | itens pendentes da fila "Para revisar" que o usuário vê |
| `POST /api/v1/review/notifications` | compra lida numa notificação do banco (201; 204 se o aviso já veio) |
| `POST /api/v1/review/{id}/confirm` · `POST /api/v1/review/{id}/ignore` | vira lançamento (com correções) / descarta |
| `POST /api/v1/review/confirm` | adiciona vários com a sugestão; sem categoria e duplicados ficam |
| `POST /api/v1/imports/preview` · `POST /api/v1/imports` | prévia do extrato / põe as compras em "Para revisar" |
| `GET /api/v1/about` | nome e versão da API |
| `GET /actuator/health` | health check (com probes `liveness`/`readiness`); no profile `local` mostra `db`, `redis` (Valkey) e `kafka` |
| `GET /v3/api-docs` | contrato OpenAPI (usado pelo orval para gerar o cliente do app); sem token só no profile `local` |

## Banco

Migrações Flyway em `src/main/resources/db/migration`. `V1` cria a tabela `event_publication` do registro de eventos do Spring Modulith (Transactional Outbox); `V2` cria `app_user` (id UUIDv7, `keycloak_sub` único, email, nome); `V3` cria o lar, os membros e os convites com as políticas de RLS e dá um lar a quem já existia; `V4` cria as contas e cartões; `V5` os cadastros (categorias, estabelecimentos, tags); `V6` os lançamentos; `V7` os gráficos de cada usuário; `V8` a fila "Para revisar". O Hibernate só valida o schema (`ddl-auto: validate`).
