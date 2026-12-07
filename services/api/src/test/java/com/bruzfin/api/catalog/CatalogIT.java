package com.bruzfin.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.TestcontainersConfiguration;
import com.bruzfin.api.catalog.application.port.in.CategoryCommand;
import com.bruzfin.api.catalog.application.port.in.CategoryView;
import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.port.in.TagView;
import com.bruzfin.api.catalog.application.service.CategoryService;
import com.bruzfin.api.catalog.application.service.MerchantService;
import com.bruzfin.api.catalog.application.service.TagService;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import com.bruzfin.api.household.application.port.in.AcceptInviteUseCase;
import com.bruzfin.api.household.application.port.in.InviteMemberUseCase;
import com.bruzfin.api.household.domain.HouseholdException;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.support.KeycloakPkce;
import dasniko.testcontainers.keycloak.KeycloakContainer;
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

/** Cadastros de ponta a ponta com o PostgreSQL real: categorias padrão, unicidade, Row-Level Security e lar. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bruzfin.rate-limit.authenticated-capacity=1000"})
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
@DisplayName("Cadastros e Row-Level Security")
class CatalogIT {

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
    private CategoryService categories;

    @Autowired
    private MerchantService merchants;

    @Autowired
    private TagService tags;

    @Autowired
    private InviteMemberUseCase invite;

    @Autowired
    private AcceptInviteUseCase accept;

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

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CatalogException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Test
    @DisplayName("pela API, com token real: categorias padrão, estabelecimento com tags, contagem e exclusão com destino")
    void httpRoundTrip() {
        String token = new KeycloakPkce(keycloak.getAuthServerUrl()).accessToken(KeycloakPkce.TEST_USER);
        String bearer = "Bearer " + token;
        client.get().uri("/api/v1/me").header("Authorization", bearer).exchange().expectStatus().isOk();

        JsonNode list = KeycloakPkce.json(client.get().uri("/api/v1/categories").header("Authorization", bearer)
                .exchange().expectStatus().isOk().returnResult(String.class).getResponseBody());
        assertThat(list.size()).isGreaterThanOrEqualTo(11);
        String lazer = null;
        String alimentacao = null;
        for (JsonNode c : list) {
            if (c.get("name").asString().equals("Lazer")) {
                lazer = c.get("id").asString();
            }
            if (c.get("name").asString().equals("Alimentação")) {
                alimentacao = c.get("id").asString();
            }
        }

        client.post().uri("/api/v1/merchants").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Cine Arte","statementName":"CINE ARTE LTDA","categoryId":"%s","tags":["#Cinema"]}"""
                        .formatted(lazer))
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.tags[0]").isEqualTo("cinema");
        client.get().uri("/api/v1/tags").header("Authorization", bearer).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$[?(@.name == 'cinema')].usage").isEqualTo(1);

        client.delete().uri("/api/v1/categories/" + lazer).header("Authorization", bearer).exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.code").isEqualTo("catalog.replacement-required");
        client.delete().uri("/api/v1/categories/" + lazer + "?moveTo=" + alimentacao)
                .header("Authorization", bearer).exchange()
                .expectStatus().isNoContent();
        client.get().uri("/api/v1/merchants").header("Authorization", bearer).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$[?(@.name == 'Cine Arte')].categoryId").isEqualTo(alimentacao);
    }

    @Test
    @DisplayName("todos do lar veem e editam os mesmos cadastros; outro lar não vê nada")
    void sharedByHousehold() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        AccessScope stranger = household(1).getFirst();

        UUID food = category(me, "Alimentação");
        UUID leisure = category(me, "Lazer");
        assertThat(category(partner, "Alimentação")).as("o outro membro vê as mesmas categorias").isEqualTo(food);

        MerchantView padaria = as(me, () -> merchants.create(me, new MerchantCommand("Padaria", "PADARIA",
                food, List.of("padaria"))));
        MerchantView edited = as(partner, () -> merchants.update(partner, padaria.id(), new MerchantCommand(
                "Padaria Bom Grão", "PADARIA BOM GRAO", food, List.of("padaria", "cafe"))));

        assertThat(as(me, () -> merchants.list(me))).containsExactly(edited);
        assertThat(as(me, () -> tags.list(me))).extracting(TagView::name).containsExactlyInAnyOrder("padaria", "cafe");
        assertThat(as(stranger, () -> merchants.list(stranger))).isEmpty();
        assertThat(as(stranger, () -> tags.list(stranger))).isEmpty();
        fails(() -> run(stranger, () -> merchants.delete(stranger, padaria.id())), Reason.MERCHANT_NOT_FOUND);
        fails(() -> as(stranger, () -> merchants.create(stranger, new MerchantCommand("Loja", null,
                leisure, List.of()))), Reason.CATEGORY_NOT_FOUND);
    }

    @Test
    @DisplayName("nomes repetidos são recusados pelo banco, inclusive o nome no extrato sem acentos")
    void uniqueness() {
        AccessScope me = household(1).getFirst();
        UUID food = category(me, "Alimentação");
        as(me, () -> merchants.create(me, new MerchantCommand("Padaria", "Padaria Pão", food, List.of())));

        fails(() -> as(me, () -> merchants.create(me, new MerchantCommand("padaria", null, food, List.of()))),
                Reason.MERCHANT_NAME_TAKEN);
        fails(() -> as(me, () -> merchants.create(me, new MerchantCommand("Outra", "PADARIA PAO", food, List.of()))),
                Reason.STATEMENT_NAME_TAKEN);
        fails(() -> as(me, () -> categories.create(me, new CategoryCommand("ALIMENTAÇÃO", CategoryKind.EXPENSE,
                CategoryIcon.FOOD, null))), Reason.CATEGORY_NAME_TAKEN);
        as(me, () -> tags.create(me, "mercado"));
        fails(() -> as(me, () -> tags.create(me, "#Mercado")), Reason.TAG_NAME_TAKEN);
    }

    @Test
    @DisplayName("as categorias padrão aparecem uma vez só, mesmo com várias listagens")
    void defaultsOnce() {
        AccessScope me = household(1).getFirst();
        List<CategoryView> first = as(me, () -> categories.list(me));
        List<CategoryView> second = as(me, () -> categories.list(me));

        assertThat(second).isEqualTo(first);
        assertThat(first).extracting(CategoryView::kind).contains(CategoryKind.values());
    }

    @Test
    @DisplayName("Row-Level Security: SQL sem filtro não enxerga nem grava em outro lar")
    void rowLevelSecurity() {
        AccessScope me = household(1).getFirst();
        AccessScope stranger = household(1).getFirst();
        UUID clothes = category(me, "Vestuário");
        MerchantView loja = as(me, () -> merchants.create(me, new MerchantCommand("Loja", null,
                clothes, List.of("roupa"))));
        as(stranger, () -> categories.list(stranger));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        Integer seen = as(stranger, () -> tx.execute(s -> appJdbc.queryForObject(
                "select (select count(*) from merchant) + (select count(*) from tag) + (select count(*) from merchant_tag)"
                        + " + (select count(*) from category where household_id = ?)",
                Integer.class, me.householdId())));
        Integer deleted = as(stranger, () -> tx.execute(s ->
                appJdbc.update("delete from merchant where id = ?", loja.id())));
        assertThat(seen).isZero();
        assertThat(deleted).isZero();

        UUID strangerCategory = category(stranger, "Lazer");
        assertThatThrownBy(() -> as(me, () -> tx.execute(s -> appJdbc.update(
                "update merchant set category_id = ? where id = ?", strangerCategory, loja.id()))))
                .as("estabelecimento não aponta para categoria de outro lar")
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> as(stranger, () -> tx.execute(s -> appJdbc.update(
                "insert into tag (id, household_id, name, created_at) values (?, ?, 'x', now())",
                UUID.randomUUID(), me.householdId()))))
                .as("não grava em outro lar")
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("row-level security");
        Integer unscoped = tx.execute(s -> appJdbc.queryForObject("select count(*) from category", Integer.class));
        assertThat(unscoped).as("sem escopo, nada").isZero();
    }

    @Test
    @DisplayName("estabelecimentos criados no lar automático impedem trocar de lar; só as categorias padrão, não")
    void householdData() {
        AccessScope host = household(1).getFirst();
        AccessScope guest = household(1).getFirst();
        AccessScope busy = household(1).getFirst();
        as(guest, () -> categories.list(guest));
        UUID busyLeisure = category(busy, "Lazer");
        as(busy, () -> merchants.create(busy, new MerchantCommand("Loja", null, busyLeisure, List.of())));

        accept.accept(guest.userId(), invite.invite(host.userId()).code());
        String code = invite.invite(host.userId()).code();
        assertThatThrownBy(() -> accept.accept(busy.userId(), code))
                .isInstanceOfSatisfying(HouseholdException.class, e -> assertThat(e.reason())
                        .isEqualTo(HouseholdException.Reason.GUEST_HOUSEHOLD_NOT_EMPTY));
        assertThat(admin().queryForObject("select count(*) from category where household_id = ?", Integer.class,
                guest.householdId())).as("categorias do lar descartado saem junto").isZero();
    }
}
