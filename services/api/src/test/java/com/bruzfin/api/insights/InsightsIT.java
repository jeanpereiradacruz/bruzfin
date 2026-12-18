package com.bruzfin.api.insights;

import static org.assertj.core.api.Assertions.assertThat;

import com.bruzfin.api.TestcontainersConfiguration;
import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.service.AccountService;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.catalog.application.port.in.CategoryCommand;
import com.bruzfin.api.catalog.application.port.in.CategoryView;
import com.bruzfin.api.catalog.application.service.CategoryService;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import com.bruzfin.api.insights.application.service.SummaryService;
import com.bruzfin.api.insights.domain.CategorySpending;
import com.bruzfin.api.insights.domain.MonthSummary;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.service.TransactionService;
import com.bruzfin.api.transactions.domain.Direction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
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
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Resumo do mês com o PostgreSQL real: visibilidade, "Só eu", transferências e limites. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("Resumo do mês e Row-Level Security")
class InsightsIT {

    private static final YearMonth MONTH = YearMonth.of(2026, 11);

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private SummaryService summary;

    @Autowired
    private TransactionService entries;

    @Autowired
    private AccountService accounts;

    @Autowired
    private CategoryService categories;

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

    private CategoryView category(AccessScope scope, String name) {
        return as(scope, () -> categories.list(scope)).stream().filter(c -> c.name().equals(name)).findFirst()
                .orElseThrow();
    }

    private AccountView account(AccessScope scope, Visibility visibility) {
        return as(scope, () -> accounts.create(scope, new AccountCommand(AccountType.CHECKING, "Conta " + visibility,
                visibility, true, BigDecimal.ZERO, null, null, null, null)));
    }

    private void entry(AccessScope scope, AccountView account, Direction direction, UUID category, String amount,
            LocalDate date) {
        as(scope, () -> entries.create(scope, new TransactionCommand(account.id(), direction, new BigDecimal(amount),
                "Lançamento", null, category, date, List.of())));
    }

    private MonthSummary summary(AccessScope scope, SummaryScope filter) {
        return as(scope, () -> summary.summary(scope, MONTH, filter));
    }

    @Test
    @DisplayName("lar = contas compartilhadas, só eu = contas privadas próprias, sem transferências e com o alerta de 80%")
    void summary() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        AccessScope stranger = household(1).getFirst();
        CategoryView food = category(me, "Alimentação");
        as(me, () -> categories.update(me, food.id(), new CategoryCommand("Alimentação", CategoryKind.EXPENSE,
                CategoryIcon.FOOD, new BigDecimal("300.00"))));
        UUID salary = category(me, "Salário").id();
        UUID transfer = category(me, "Transferência / fatura").id();
        AccountView shared = account(me, Visibility.SHARED);
        AccountView partnersOwn = account(partner, Visibility.PRIVATE);
        AccountView myOwn = account(me, Visibility.PRIVATE);
        LocalDate day = MONTH.atDay(2);

        entry(me, shared, Direction.OUT, food.id(), "200.00", day);
        entry(partner, shared, Direction.OUT, food.id(), "50.00", day);
        entry(partner, shared, Direction.IN, salary, "8500.00", day);
        entry(me, shared, Direction.OUT, transfer, "616.27", day);
        entry(partner, partnersOwn, Direction.OUT, food.id(), "999.00", day);
        entry(me, myOwn, Direction.OUT, food.id(), "40.00", day);
        entry(me, shared, Direction.OUT, food.id(), "70.00", MONTH.plusMonths(1).atDay(1));

        MonthSummary household = summary(me, SummaryScope.HOUSEHOLD);
        assertThat(household.income()).isEqualByComparingTo("8500.00");
        assertThat(household.expense()).as("sem a transferência e sem contas privadas").isEqualByComparingTo("250.00");
        CategorySpending foodSpending = household.categories().getFirst();
        assertThat(foodSpending.limitPercent()).isEqualTo(83);
        assertThat(foodSpending.nearLimit()).isTrue();

        MonthSummary mine = summary(me, SummaryScope.MINE);
        assertThat(mine.income()).isEqualByComparingTo("0");
        assertThat(mine.expense()).as("só a conta privada do usuário").isEqualByComparingTo("40.00");

        assertThat(summary(partner, SummaryScope.HOUSEHOLD).expense()).isEqualByComparingTo("250.00");
        assertThat(summary(partner, SummaryScope.MINE).expense()).as("o privado do outro membro só aparece para ele")
                .isEqualByComparingTo("999.00");
        assertThat(summary(stranger, SummaryScope.HOUSEHOLD).expense()).isEqualByComparingTo("0");
    }
}
