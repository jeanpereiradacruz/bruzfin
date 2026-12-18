package com.bruzfin.api.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.TestcontainersConfiguration;
import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.service.AccountService;
import com.bruzfin.api.accounts.domain.AccountException;
import com.bruzfin.api.accounts.domain.AccountException.Reason;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.household.application.port.in.AcceptInviteUseCase;
import com.bruzfin.api.household.application.port.in.InviteMemberUseCase;
import com.bruzfin.api.household.domain.HouseholdException;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.support.KeycloakPkce;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.math.BigDecimal;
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

/**
 * Contas de ponta a ponta com o PostgreSQL real: regra de visibilidade nas consultas e na Row-Level Security
 * (o usuário da API não é superusuário), e as restrições da conta que paga a fatura.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bruzfin.rate-limit.authenticated-capacity=1000"})
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
@DisplayName("Contas, visibilidade e Row-Level Security")
class AccountsIT {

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
    private AccountService accounts;

    @Autowired
    private InviteMemberUseCase invite;

    @Autowired
    private AcceptInviteUseCase accept;

    @AfterEach
    void clearScope() {
        AccessScopeHolder.clear();
    }

    /** Conexão de superusuário, só para preparar dados por fora da RLS. */
    private JdbcTemplate admin() {
        return new JdbcTemplate(new DriverManagerDataSource(
                TestcontainersConfiguration.appJdbcUrl(postgres), postgres.getUsername(), postgres.getPassword()));
    }

    /** Lar com os usuários dados (o primeiro é o dono), criado por fora da API. */
    private List<AccessScope> household(int members) {
        UUID household = UUID.randomUUID();
        JdbcTemplate admin = admin();
        admin.update("insert into household (id, name, created_at, updated_at) values (?, 'Lar', now(), now())",
                household);
        List<AccessScope> scopes = new java.util.ArrayList<>();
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

    /** Roda como o usuário: a transação abre com ele e o lar dele na RLS, como numa requisição. */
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

    private static AccountCommand checking(Visibility visibility) {
        return new AccountCommand(AccountType.CHECKING, "Conta", visibility, true, new BigDecimal("100.10"), null,
                null, null, null);
    }

    private static AccountCommand card(Visibility visibility, UUID payer) {
        return new AccountCommand(AccountType.CREDIT_CARD, "Cartão", visibility, true, null, new BigDecimal("3000"),
                5, 12, payer);
    }

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AccountException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Test
    @DisplayName("pela API, com token real: cria, lista, altera e exclui; valores em texto decimal")
    void httpRoundTrip() {
        String token = new KeycloakPkce(keycloak.getAuthServerUrl()).accessToken(KeycloakPkce.TEST_USER);
        client.get().uri("/api/v1/me").header("Authorization", "Bearer " + token).exchange().expectStatus().isOk();

        String created = client.post().uri("/api/v1/accounts").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"type":"CHECKING","name":"Conta corrente","visibility":"SHARED","includeInTotal":true,
                         "currentBalance":"5420.18"}""")
                .exchange()
                .expectStatus().isCreated()
                .returnResult(String.class).getResponseBody();
        JsonNode account = KeycloakPkce.json(created);
        String id = account.get("id").asString();
        assertThat(account.get("currentBalance").asString()).isEqualTo("5420.18");
        assertThat(account.get("ownedByMe").asBoolean()).isTrue();

        client.get().uri("/api/v1/accounts").header("Authorization", "Bearer " + token).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$[0].id").isEqualTo(id).jsonPath("$[0].name").isEqualTo("Conta corrente");

        client.put().uri("/api/v1/accounts/" + id).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"type":"SAVINGS","name":"Poupança","visibility":"PRIVATE","includeInTotal":false,
                         "currentBalance":"-12.5"}""")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.currentBalance").isEqualTo("-12.50").jsonPath("$.type").isEqualTo("SAVINGS");

        client.delete().uri("/api/v1/accounts/" + id).header("Authorization", "Bearer " + token).exchange()
                .expectStatus().isNoContent();
        client.get().uri("/api/v1/accounts/" + id).header("Authorization", "Bearer " + token).exchange()
                .expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("account.not-found");
    }

    @Test
    @DisplayName("cada um vê as compartilhadas do lar e as próprias; outro lar não vê nada")
    void visibility() {
        List<AccessScope> home = household(2);
        AccessScope owner = home.get(0);
        AccessScope member = home.get(1);
        AccessScope stranger = household(1).getFirst();

        AccountView shared = as(owner, () -> accounts.create(owner, checking(Visibility.SHARED)));
        AccountView mine = as(owner, () -> accounts.create(owner, checking(Visibility.PRIVATE)));

        assertThat(as(owner, () -> accounts.list(owner))).extracting(AccountView::id)
                .containsExactly(shared.id(), mine.id());
        assertThat(as(member, () -> accounts.list(member))).extracting(AccountView::id).containsExactly(shared.id());
        assertThat(as(stranger, () -> accounts.list(stranger))).isEmpty();
        fails(() -> as(member, () -> accounts.get(member, mine.id())), Reason.NOT_FOUND);
        fails(() -> as(member, () -> accounts.update(member, shared.id(), checking(Visibility.PRIVATE))),
                Reason.VISIBILITY_OWNER_ONLY);
    }

    @Test
    @DisplayName("Row-Level Security: SQL sem filtro só enxerga o que a regra permite e não grava fora dela")
    void rowLevelSecurity() {
        List<AccessScope> home = household(2);
        AccessScope owner = home.get(0);
        AccessScope member = home.get(1);
        AccessScope stranger = household(1).getFirst();
        AccountView mine = as(owner, () -> accounts.create(owner, checking(Visibility.PRIVATE)));
        AccountView shared = as(owner, () -> accounts.create(owner, checking(Visibility.SHARED)));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        List<UUID> memberSees = as(member, () -> tx.execute(s ->
                appJdbc.queryForList("select id from account", UUID.class)));
        assertThat(memberSees).containsExactly(shared.id());
        Integer strangerSees = as(stranger, () -> tx.execute(s ->
                appJdbc.queryForObject("select count(*) from account", Integer.class)));
        Integer memberUpdated = as(member, () -> tx.execute(s ->
                appJdbc.update("update account set name = 'x' where id = ?", mine.id())));
        Integer strangerDeleted = as(stranger, () -> tx.execute(s ->
                appJdbc.update("delete from account where id = ?", shared.id())));
        assertThat(strangerSees).isZero();
        assertThat(memberUpdated).as("membro não altera a privada do dono").isZero();
        assertThat(strangerDeleted).as("outro lar não exclui").isZero();

        assertThatThrownBy(() -> as(member, () -> tx.execute(s -> appJdbc.update(
                "update account set visibility = 'PRIVATE' where id = ?", shared.id()))))
                .as("membro não toma a conta compartilhada para si")
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> as(stranger, () -> tx.execute(s -> appJdbc.update("""
                        insert into account (id, household_id, owner_id, type, name, visibility, include_in_total,
                            opening_balance, created_at, updated_at)
                        values (?, ?, ?, 'CASH', 'x', 'SHARED', true, 0, now(), now())""",
                UUID.randomUUID(), owner.householdId(), stranger.userId()))))
                .as("não grava em outro lar")
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("row-level security");
        Integer unscoped = tx.execute(s -> appJdbc.queryForObject("select count(*) from account", Integer.class));
        assertThat(unscoped).as("sem escopo, nada").isZero();
    }

    @Test
    @DisplayName("conta que paga o cartão privado de outro membro não some para ele nem é excluída")
    void payerOfSomeoneElsesCard() {
        List<AccessScope> home = household(2);
        AccessScope owner = home.get(0);
        AccessScope member = home.get(1);
        AccountView payer = as(owner, () -> accounts.create(owner, checking(Visibility.SHARED)));
        AccountView card = as(member, () -> accounts.create(member, card(Visibility.PRIVATE, payer.id())));

        assertThat(as(owner, () -> accounts.list(owner))).extracting(AccountView::id)
                .as("o dono da conta não vê o cartão privado").containsExactly(payer.id());
        fails(() -> as(owner, () -> accounts.update(owner, payer.id(), checking(Visibility.PRIVATE))),
                Reason.PAYS_SOMEONE_ELSES_CARD);
        fails(() -> run(owner, () -> accounts.delete(owner, payer.id())), Reason.PAYS_A_CARD);
        assertThat(as(owner, () -> accounts.get(owner, payer.id())).visibility()).isEqualTo(Visibility.SHARED);

        run(member, () -> accounts.delete(member, card.id()));
        run(owner, () -> accounts.delete(owner, payer.id()));
        assertThat(as(owner, () -> accounts.list(owner))).isEmpty();
    }

    @Test
    @DisplayName("conta privada paga cartão privado do mesmo dono; tornar a conta compartilhada atualiza o cartão")
    void privatePayerCascade() {
        AccessScope owner = household(1).getFirst();
        AccountView payer = as(owner, () -> accounts.create(owner, checking(Visibility.PRIVATE)));
        AccountView card = as(owner, () -> accounts.create(owner, card(Visibility.PRIVATE, payer.id())));
        fails(() -> as(owner, () -> accounts.update(owner, card.id(), card(Visibility.SHARED, payer.id()))),
                Reason.PAYMENT_ACCOUNT_NOT_SHARED);

        as(owner, () -> accounts.update(owner, payer.id(), checking(Visibility.SHARED)));
        AccountView sharedCard = as(owner, () -> accounts.update(owner, card.id(), card(Visibility.SHARED, payer.id())));
        assertThat(sharedCard.visibility()).isEqualTo(Visibility.SHARED);
        assertThat(admin().queryForObject("select payment_visibility from account where id = ?", String.class,
                card.id())).isEqualTo("SHARED");
    }

    @Test
    @DisplayName("cartão sem conta pagadora; pôr e tirar a conta pagadora depois")
    void cardWithoutPayer() {
        AccessScope owner = household(1).getFirst();
        AccountView card = as(owner, () -> accounts.create(owner, card(Visibility.SHARED, null)));
        assertThat(card.paymentAccountId()).isNull();

        AccountView payer = as(owner, () -> accounts.create(owner, checking(Visibility.SHARED)));
        assertThat(as(owner, () -> accounts.update(owner, card.id(), card(Visibility.SHARED, payer.id())))
                .paymentAccountId()).isEqualTo(payer.id());
        assertThat(as(owner, () -> accounts.update(owner, card.id(), card(Visibility.SHARED, null)))
                .paymentAccountId()).isNull();
        assertThat(admin().queryForObject(
                "select count(*) from account where id = ? and payment_visibility is null and payment_owner_id is null",
                Integer.class, card.id())).isOne();
        run(owner, () -> accounts.delete(owner, payer.id()));
    }

    @Test
    @DisplayName("quem já tem contas no lar automático não troca de lar por convite")
    void accountsBlockLeavingHousehold() {
        AccessScope host = household(1).getFirst();
        AccessScope guest = household(1).getFirst();
        as(guest, () -> accounts.create(guest, checking(Visibility.PRIVATE)));

        String code = invite.invite(host.userId()).code();
        assertThatThrownBy(() -> accept.accept(guest.userId(), code))
                .isInstanceOfSatisfying(HouseholdException.class, e -> assertThat(e.reason())
                        .isEqualTo(HouseholdException.Reason.GUEST_HOUSEHOLD_NOT_EMPTY));
    }
}
