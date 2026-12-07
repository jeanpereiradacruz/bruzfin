package com.bruzfin.api.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.TestcontainersConfiguration;
import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.service.AccountService;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.catalog.application.port.in.CategoryCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.port.in.TagView;
import com.bruzfin.api.catalog.application.service.CategoryService;
import com.bruzfin.api.catalog.application.service.MerchantService;
import com.bruzfin.api.catalog.application.service.TagService;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.support.KeycloakPkce;
import com.bruzfin.api.transactions.adapter.in.module.EntryModuleAdapters;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.port.in.TransactionFilter;
import com.bruzfin.api.transactions.application.port.in.TransactionView;
import com.bruzfin.api.transactions.application.service.TransactionService;
import com.bruzfin.api.transactions.domain.Direction;
import com.bruzfin.api.transactions.domain.TransactionException;
import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** Lançamentos de ponta a ponta: saldo da conta, visibilidade herdada, Row-Level Security e cadastros. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bruzfin.rate-limit.authenticated-capacity=1000"})
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
@DisplayName("Lançamentos e Row-Level Security")
class TransactionsIT {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 2);
    private static final YearMonth MONTH = YearMonth.of(2026, 11);

    @Autowired
    private RestTestClient client;

    @Autowired
    private KeycloakContainer keycloak;

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private JdbcTemplate appJdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private TransactionService entries;

    @Autowired
    private AccountService accounts;

    @Autowired
    private CategoryService categories;

    @Autowired
    private MerchantService merchants;

    @Autowired
    private TagService tags;

    @Autowired
    private EntryModuleAdapters moduleAdapters;

    @AfterEach
    void clearScope() {
        AccessScopeHolder.clear();
    }

    private JdbcTemplate admin() {
        return new JdbcTemplate(new DriverManagerDataSource(
                TestcontainersConfiguration.appJdbcUrl(postgres), postgres.getUsername(), postgres.getPassword()));
    }

    private List<AccessScope> household(int members) {
        UUID household = UUID.randomUUID();
        JdbcTemplate admin = admin();
        admin.update("insert into household (id, name, created_at, updated_at) values (?, 'Lar', now(), now())",
                household);
        List<AccessScope> scopes = new ArrayList<>();
        for (int i = 0; i < members; i++) {
            UUID user = UUID.randomUUID();
            admin.update("insert into app_user (id, keycloak_sub, email, name, created_at, updated_at) "
                    + "values (?, ?, ?, 'Pessoa', now(), now())", user, "sub-" + user, user + "@bruzfin.local");
            admin.update("insert into household_member (household_id, user_id, role, joined_at) values (?, ?, ?, now())",
                    household, user, i == 0 ? "OWNER" : "MEMBER");
            scopes.add(new AccessScope(user, household));
        }
        return scopes;
    }

    private <T> T as(AccessScope scope, Supplier<T> action) {
        AccessScopeHolder.set(scope);
        try {
            return action.get();
        } finally {
            AccessScopeHolder.clear();
        }
    }

    private void run(AccessScope scope, Runnable action) {
        as(scope, () -> {
            action.run();
            return null;
        });
    }

    /** Não chamar dentro de {@link #as}: ao terminar, ela limpa o escopo de quem a chamou. */
    private UUID category(AccessScope scope, String name) {
        return as(scope, () -> categories.list(scope)).stream().filter(c -> c.name().equals(name)).findFirst()
                .orElseThrow().id();
    }

    private AccountView account(AccessScope scope, String name, Visibility visibility, String balance) {
        return as(scope, () -> accounts.create(scope, new AccountCommand(AccountType.CHECKING, name, visibility, true,
                new BigDecimal(balance), null, null, null, null)));
    }

    private BigDecimal balance(AccessScope scope, UUID accountId) {
        return as(scope, () -> accounts.get(scope, accountId)).currentBalance();
    }

    private TransactionView spend(AccessScope scope, UUID accountId, UUID categoryId, String amount, List<String> tags) {
        return as(scope, () -> entries.create(scope, new TransactionCommand(accountId, Direction.OUT,
                new BigDecimal(amount), "Compra", null, categoryId, DAY, tags)));
    }

    private List<TransactionView> month(AccessScope scope) {
        return as(scope, () -> entries.list(scope, new TransactionFilter(MONTH, null, null)));
    }

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(TransactionException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Test
    @DisplayName("pela API, com token real: lançar, listar o mês, corrigir e excluir, com o saldo da conta acompanhando")
    void httpRoundTrip() {
        String bearer = "Bearer " + new KeycloakPkce(keycloak.getAuthServerUrl()).accessToken(KeycloakPkce.TEST_USER);
        client.get().uri("/api/v1/me").header("Authorization", bearer).exchange().expectStatus().isOk();
        String accountId = json(client.post().uri("/api/v1/accounts").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"type":"CHECKING","name":"Conta E2E","visibility":"SHARED","includeInTotal":true,
                         "currentBalance":"1000.00"}""")
                .exchange().expectStatus().isCreated().returnResult(String.class).getResponseBody()).get("id").asString();
        String food = null;
        String salary = null;
        for (JsonNode c : json(client.get().uri("/api/v1/categories").header("Authorization", bearer).exchange()
                .expectStatus().isOk().returnResult(String.class).getResponseBody())) {
            if (c.get("name").asString().equals("Alimentação")) {
                food = c.get("id").asString();
            }
            if (c.get("name").asString().equals("Salário")) {
                salary = c.get("id").asString();
            }
        }

        String body = """
                {"accountId":"%s","direction":"OUT","amount":"%s","description":"Supermercado",
                 "categoryId":"%s","date":"2026-11-02","tags":["#Compras do Mês"]}""";
        String id = json(client.post().uri("/api/v1/transactions").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).body(body.formatted(accountId, "214.37", food))
                .exchange().expectStatus().isCreated().returnResult(String.class).getResponseBody()).get("id").asString();
        client.post().uri("/api/v1/transactions").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).body(body.formatted(accountId, "10", salary))
                .exchange().expectStatus().isBadRequest()
                .expectBody().jsonPath("$.code").isEqualTo("transaction.category-does-not-match");

        client.get().uri("/api/v1/transactions?month=2026-11&accountId=" + accountId).header("Authorization", bearer)
                .exchange().expectStatus().isOk()
                .expectBody()
                .jsonPath("$.length()").isEqualTo(1)
                .jsonPath("$[0].amount").isEqualTo("214.37")
                .jsonPath("$[0].tags[0]").isEqualTo("compras-do-mes");
        client.get().uri("/api/v1/accounts/" + accountId).header("Authorization", bearer).exchange()
                .expectBody().jsonPath("$.currentBalance").isEqualTo("785.63");

        client.put().uri("/api/v1/transactions/" + id).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).body(body.formatted(accountId, "300", food))
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.amount").isEqualTo("300.00");
        client.get().uri("/api/v1/accounts/" + accountId).header("Authorization", bearer).exchange()
                .expectBody().jsonPath("$.currentBalance").isEqualTo("700.00");

        client.delete().uri("/api/v1/transactions/" + id).header("Authorization", bearer).exchange()
                .expectStatus().isNoContent();
        client.get().uri("/api/v1/accounts/" + accountId).header("Authorization", bearer).exchange()
                .expectBody().jsonPath("$.currentBalance").isEqualTo("1000.00");
        // O usuário do Keycloak é o mesmo dos outros testes de API: não deixar a conta para eles.
        client.delete().uri("/api/v1/accounts/" + accountId).header("Authorization", bearer).exchange()
                .expectStatus().isNoContent();
    }

    @Test
    @DisplayName("saldo: entradas somam, saídas subtraem e corrigir o 'Saldo atual' mantém os lançamentos")
    void balance() {
        AccessScope me = household(1).getFirst();
        AccountView checking = account(me, "Corrente", Visibility.SHARED, "1000");
        UUID food = category(me, "Alimentação");
        UUID salary = category(me, "Salário");

        spend(me, checking.id(), food, "200", List.of());
        as(me, () -> entries.create(me, new TransactionCommand(checking.id(), Direction.IN, new BigDecimal("50.50"),
                "Reembolso", null, salary, DAY, List.of())));
        assertThat(balance(me, checking.id())).isEqualByComparingTo("850.50");

        as(me, () -> accounts.update(me, checking.id(), new AccountCommand(AccountType.CHECKING, "Corrente",
                Visibility.SHARED, true, new BigDecimal("900.00"), null, null, null, null)));
        assertThat(balance(me, checking.id())).as("o saldo digitado vale agora").isEqualByComparingTo("900.00");
        spend(me, checking.id(), food, "100", List.of());
        assertThat(balance(me, checking.id())).as("e os lançamentos seguintes continuam somando")
                .isEqualByComparingTo("800.00");
    }

    @Test
    @DisplayName("visibilidade herdada: conta 'Só minha' esconde os lançamentos, inclusive quando muda depois")
    void inheritsVisibility() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        AccessScope stranger = household(1).getFirst();
        UUID food = category(me, "Alimentação");
        AccountView shared = account(me, "Conjunta", Visibility.SHARED, "0");
        AccountView mine = account(me, "Minha", Visibility.PRIVATE, "0");

        TransactionView byPartner = spend(partner, shared.id(), food, "30", List.of());
        TransactionView secret = spend(me, mine.id(), food, "20", List.of());

        assertThat(month(partner)).extracting(TransactionView::id).containsExactly(byPartner.id());
        assertThat(month(me)).extracting(TransactionView::id).containsExactlyInAnyOrder(byPartner.id(), secret.id());
        assertThat(month(me)).filteredOn(t -> t.id().equals(byPartner.id())).extracting(TransactionView::createdByMe)
                .containsExactly(false);
        assertThat(month(stranger)).isEmpty();
        fails(() -> as(partner, () -> entries.get(partner, secret.id())), Reason.NOT_FOUND);
        fails(() -> spend(partner, mine.id(), food, "1", List.of()), Reason.ACCOUNT_NOT_FOUND);
        fails(() -> spend(stranger, shared.id(), category(stranger, "Alimentação"), "1", List.of()),
                Reason.ACCOUNT_NOT_FOUND);

        as(me, () -> accounts.update(me, shared.id(), new AccountCommand(AccountType.CHECKING, "Conjunta",
                Visibility.PRIVATE, true, BigDecimal.ZERO.subtract(new BigDecimal("30")), null, null, null, null)));
        assertThat(month(partner)).as("a conta ficou privada: o lançamento dela também").isEmpty();
        assertThat(month(me)).hasSize(2);
    }

    @Test
    @DisplayName("excluir categoria move todos os lançamentos (até os privados de outro membro); o tipo não muda mais")
    void categoryDeletion() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        UUID leisure = category(me, "Lazer");
        UUID food = category(me, "Alimentação");
        AccountView partnersOwn = account(partner, "Dela", Visibility.PRIVATE, "0");
        TransactionView hidden = spend(partner, partnersOwn.id(), leisure, "59", List.of());

        assertThatThrownBy(() -> as(me, () -> categories.update(me, leisure, new CategoryCommand("Lazer",
                CategoryKind.INCOME, CategoryIcon.FUN, null))))
                .as("o tipo não muda com lançamentos, mesmo que eu não os veja")
                .isInstanceOfSatisfying(CatalogException.class, e -> assertThat(e.reason())
                        .isEqualTo(CatalogException.Reason.CATEGORY_KIND_IN_USE));

        run(me, () -> categories.delete(me, leisure, food));

        assertThat(as(partner, () -> entries.get(partner, hidden.id())).categoryId()).isEqualTo(food);
        assertThat(month(me)).as("e eu continuo sem vê-lo").isEmpty();
    }

    @Test
    @DisplayName("excluir estabelecimento, tag ou conta: o lançamento perde o vínculo, perde a tag ou sai junto")
    void cascades() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        UUID food = category(me, "Alimentação");
        AccountView shared = account(me, "Conjunta", Visibility.SHARED, "0");
        MerchantView bakery = as(me, () -> merchants.create(me, new MerchantCommand("Padaria", null, food,
                List.of("padaria"))));
        TransactionView bread = as(partner, () -> entries.create(partner, new TransactionCommand(shared.id(),
                Direction.OUT, new BigDecimal("12"), "Padaria", bakery.id(), food, DAY, List.of("padaria", "cafe"))));

        run(me, () -> merchants.delete(me, bakery.id()));
        UUID cafe = as(me, () -> tags.list(me)).stream().filter(t -> t.name().equals("cafe")).map(TagView::id)
                .findFirst().orElseThrow();
        run(me, () -> tags.delete(me, cafe));
        TransactionView after = as(partner, () -> entries.get(partner, bread.id()));
        assertThat(after.merchantId()).isNull();
        assertThat(after.description()).isEqualTo("Padaria");
        assertThat(after.tags()).containsExactly("padaria");

        run(me, () -> accounts.delete(me, shared.id()));
        assertThat(month(partner)).isEmpty();
    }

    @Test
    @DisplayName("Row-Level Security: SQL sem filtro não vê nem grava lançamentos privados de outro membro")
    void rowLevelSecurity() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        UUID food = category(me, "Alimentação");
        AccountView mine = account(me, "Minha", Visibility.PRIVATE, "0");
        TransactionView secret = spend(me, mine.id(), food, "20", List.of("segredo"));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        Integer seen = as(partner, () -> tx.execute(s -> appJdbc.queryForObject(
                "select (select count(*) from transaction_entry) + (select count(*) from transaction_entry_tag)",
                Integer.class)));
        Integer changed = as(partner, () -> tx.execute(s -> appJdbc.update(
                "update transaction_entry set amount = 1 where id = ?", secret.id())));
        assertThat(seen).isZero();
        assertThat(changed).isZero();
        assertThatThrownBy(() -> as(partner, () -> tx.execute(s -> {
            appJdbc.queryForList("select set_config('app.category_scope', ?, true)", food.toString());
            return appJdbc.update("update transaction_entry set amount = 1 where id = ?", secret.id());
        })))
                .as("o escopo de categoria só deixa trocar a categoria, e só para a de destino")
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> as(partner, () -> tx.execute(s -> appJdbc.update("""
                insert into transaction_entry (id, household_id, account_id, visibility, owner_id, created_by, direction,
                    amount, description, category_id, occurred_on, created_at, updated_at)
                values (?, ?, ?, 'SHARED', ?, ?, 'OUT', 1, 'x', ?, current_date, now(), now())""",
                UUID.randomUUID(), me.householdId(), mine.id(), me.userId(), partner.userId(), food))))
                .as("não grava fingindo que a conta privada é compartilhada")
                .isInstanceOf(DataAccessException.class);
        Integer unscoped = tx.execute(s -> appJdbc.queryForObject("select count(*) from transaction_entry",
                Integer.class));
        assertThat(unscoped).as("sem escopo, nada").isZero();
    }

    @Test
    @DisplayName("lançamentos contam como dados do lar (com eles, o lar automático não é descartado num convite)")
    void householdData() {
        AccessScope busy = household(1).getFirst();
        AccessScope empty = household(1).getFirst();
        AccountView wallet = account(busy, "Carteira", Visibility.PRIVATE, "0");
        spend(busy, wallet.id(), category(busy, "Alimentação"), "5", List.of());
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThat(as(busy, () -> tx.<Boolean>execute(s -> moduleAdapters.hasData(busy.householdId()))).booleanValue()).isTrue();
        assertThat(as(empty, () -> tx.<Boolean>execute(s -> moduleAdapters.hasData(empty.householdId()))).booleanValue()).isFalse();
    }

    private static JsonNode json(String body) {
        return KeycloakPkce.json(body);
    }
}
