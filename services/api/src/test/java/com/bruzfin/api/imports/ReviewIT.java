package com.bruzfin.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.TestcontainersConfiguration;
import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.service.AccountService;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.service.CategoryService;
import com.bruzfin.api.catalog.application.service.MerchantService;
import com.bruzfin.api.imports.application.port.in.ConfirmCommand;
import com.bruzfin.api.imports.application.port.in.IncomingItem;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.AddResult;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.BulkResult;
import com.bruzfin.api.imports.application.service.ReviewService;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.Suggestion;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.port.in.TransactionView;
import com.bruzfin.api.transactions.application.service.TransactionService;
import com.bruzfin.api.transactions.domain.Direction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Fila "Para revisar" com o PostgreSQL real: sugestão, aprendizado, duplicidade entre origens e visibilidade. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("Fila \"Para revisar\" e Row-Level Security")
class ReviewIT {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 2);

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private ReviewService review;

    @Autowired
    private TransactionService entries;

    @Autowired
    private AccountService accounts;

    @Autowired
    private CategoryService categories;

    @Autowired
    private MerchantService merchants;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void clearScope() {
        AccessScopeHolder.clear();
    }

    private List<AccessScope> household(int members) {
        UUID household = UUID.randomUUID();
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(
                TestcontainersConfiguration.appJdbcUrl(postgres), postgres.getUsername(), postgres.getPassword()));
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

    private UUID category(AccessScope scope, String name) {
        return as(scope, () -> categories.list(scope)).stream().filter(c -> c.name().equals(name)).findFirst()
                .orElseThrow().id();
    }

    private AccountView account(AccessScope scope, Visibility visibility) {
        return as(scope, () -> accounts.create(scope, new AccountCommand(AccountType.CHECKING, "Conta " + visibility,
                visibility, true, BigDecimal.ZERO, null, null, null, null)));
    }

    private ReviewItem add(AccessScope scope, ReviewOrigin origin, AccountView account, String amount, LocalDate date,
            String text, String key) {
        AddResult result = as(scope, () -> review.add(scope, origin, List.of(
                new IncomingItem(account.id(), false, new BigDecimal(amount), date, text, key))));
        return result.created().isEmpty() ? null : result.created().getFirst();
    }

    @Test
    @DisplayName("sugere pelo nome no extrato, aprende com a confirmação e não repete o mesmo aviso")
    void suggestAndLearn() {
        AccessScope me = household(1).getFirst();
        UUID food = category(me, "Alimentação");
        UUID transport = category(me, "Transporte");
        MerchantView bakery = as(me, () -> merchants.create(me, new MerchantCommand("Padaria Bom Grão",
                "PADARIA BOM GRAO", food, List.of("padaria"))));
        AccountView shared = account(me, Visibility.SHARED);

        ReviewItem purchase = add(me, ReviewOrigin.NOTIFICATION, shared, "45.90", DAY,
                "Compra aprovada de R$ 45,90 em PADARIA BOM GRAO", "n-1");
        assertThat(purchase.suggestion()).isEqualTo(
                new Suggestion(Suggestion.Source.STATEMENT, bakery.id(), food, List.of("padaria")));
        assertThat(add(me, ReviewOrigin.NOTIFICATION, shared, "45.90", DAY, "repetida", "n-1"))
                .as("mesmo aviso").isNull();

        UUID entryId = as(me, () -> review.confirm(me, purchase.id(), null));
        TransactionView entry = as(me, () -> entries.get(me, entryId));
        assertThat(entry.description()).isEqualTo("Padaria Bom Grão");
        assertThat(entry.merchantId()).isEqualTo(bakery.id());
        assertThat(entry.categoryId()).isEqualTo(food);
        assertThat(entry.tags()).containsExactly("padaria");
        assertThat(entry.amount()).isEqualByComparingTo("45.90");
        assertThatThrownBy(() -> as(me, () -> review.confirm(me, purchase.id(), null)))
                .isInstanceOfSatisfying(ImportsException.class,
                        e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.ALREADY_DECIDED));

        ReviewItem ride = add(me, ReviewOrigin.NOTIFICATION, shared, "32.00", DAY, "Compra de R$ 32,00 em MOBI*VIAGEM",
                "n-2");
        assertThat(ride.suggestion().source()).isEqualTo(Suggestion.Source.NONE);
        assertThatThrownBy(() -> as(me, () -> review.confirm(me, ride.id(), null)))
                .isInstanceOfSatisfying(ImportsException.class,
                        e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.CATEGORY_REQUIRED));
        as(me, () -> review.confirm(me, ride.id(), new ConfirmCommand(null, transport, List.of("uber"), null)));

        ReviewItem nextRide = add(me, ReviewOrigin.NOTIFICATION, shared, "18.50", DAY.plusDays(5),
                "Compra de R$ 18,50 em MOBI*VIAGEM", "n-3");
        assertThat(nextRide.suggestion()).as("aprendeu com a confirmação anterior").isEqualTo(
                new Suggestion(Suggestion.Source.HISTORY, null, transport, List.of("uber")));
        assertThat(as(me, () -> review.pending(me))).extracting(ReviewItem::id).containsExactly(nextRide.id());
    }

    @Test
    @DisplayName("duplicidade entre manual, notificação e arquivo, cada original com um par só")
    void duplicates() {
        AccessScope me = household(1).getFirst();
        UUID food = category(me, "Alimentação");
        AccountView shared = account(me, Visibility.SHARED);

        UUID manual = as(me, () -> entries.create(me, new TransactionCommand(shared.id(), Direction.OUT,
                new BigDecimal("80.00"), "Mercado", null, food, DAY, List.of()))).id();
        ReviewItem notified = add(me, ReviewOrigin.NOTIFICATION, shared, "80.00", DAY.plusDays(1), "MERCADO X", "a");
        assertThat(notified.duplicateEntryId()).isEqualTo(manual);
        ReviewItem secondPurchase = add(me, ReviewOrigin.NOTIFICATION, shared, "80.00", DAY.plusDays(1), "MERCADO X",
                "b");
        assertThat(secondPurchase.duplicate()).as("o manual já tem par: é outra compra").isFalse();

        ReviewItem fromFile = add(me, ReviewOrigin.FILE, shared, "80.00", DAY, "MERCADO X LTDA", "f-1");
        assertThat(fromFile.duplicateItemId()).as("mesma compra do aviso pendente").isEqualTo(secondPurchase.id());
        ReviewItem otherFileRow = add(me, ReviewOrigin.FILE, shared, "80.00", DAY, "MERCADO X LTDA", "f-2");
        assertThat(otherFileRow.duplicate()).isFalse();
        assertThat(add(me, ReviewOrigin.FILE, shared, "80.00", DAY.plusDays(10), "MERCADO X LTDA", "f-3").duplicate())
                .as("longe demais").isFalse();

        as(me, () -> review.confirm(me, otherFileRow.id(), new ConfirmCommand(null, food, null, null)));
        ReviewItem withSuggestion = add(me, ReviewOrigin.FILE, shared, "12.00", DAY, "MERCADO X LTDA", "f-4");
        assertThat(withSuggestion.suggestion().categoryId()).isEqualTo(food);

        BulkResult bulk = as(me, () -> review.confirmAll(me,
                List.of(notified.id(), withSuggestion.id(), secondPurchase.id())));
        assertThat(bulk.confirmed()).containsExactly(withSuggestion.id());
        assertThat(bulk.skipped()).containsExactly(notified.id(), secondPurchase.id());

        as(me, () -> {
            review.ignore(me, notified.id());
            return null;
        });
        assertThat(as(me, () -> review.pending(me))).extracting(ReviewItem::id).doesNotContain(notified.id());
    }

    @Test
    @DisplayName("item de conta privada só o dono vê, nem pela RLS; conta de outro membro é recusada")
    void visibility() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        AccountView partnersOwn = account(partner, Visibility.PRIVATE);
        AccountView shared = account(me, Visibility.SHARED);

        ReviewItem hers = add(partner, ReviewOrigin.NOTIFICATION, partnersOwn, "99.00", DAY, "LOJA", "p-1");
        ReviewItem ours = add(partner, ReviewOrigin.NOTIFICATION, shared, "10.00", DAY, "PADARIA", "p-2");

        assertThat(as(me, () -> review.pending(me))).extracting(ReviewItem::id).containsExactly(ours.id());
        assertThat(as(partner, () -> review.pending(partner))).extracting(ReviewItem::id)
                .containsExactlyInAnyOrder(hers.id(), ours.id());
        Integer seen = as(me, () -> new TransactionTemplate(transactionManager).execute(status ->
                jdbc.queryForObject("select count(*) from review_item where id = ?", Integer.class, hers.id())));
        assertThat(seen).isZero();
        assertThatThrownBy(() -> add(me, ReviewOrigin.NOTIFICATION, partnersOwn, "1.00", DAY, "X", "m-1"))
                .isInstanceOfSatisfying(ImportsException.class,
                        e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.ACCOUNT_NOT_FOUND));
        assertThatThrownBy(() -> as(me, () -> review.confirm(me, hers.id(), null)))
                .isInstanceOfSatisfying(ImportsException.class,
                        e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.ITEM_NOT_FOUND));
    }
}
