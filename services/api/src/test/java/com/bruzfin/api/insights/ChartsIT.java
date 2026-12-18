package com.bruzfin.api.insights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.TestcontainersConfiguration;
import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.service.AccountService;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.catalog.application.port.in.CategoryView;
import com.bruzfin.api.catalog.application.service.CategoryService;
import com.bruzfin.api.insights.application.port.in.ChartCommand;
import com.bruzfin.api.insights.application.service.ChartService;
import com.bruzfin.api.insights.domain.Chart;
import com.bruzfin.api.insights.domain.ChartConfig;
import com.bruzfin.api.insights.domain.ChartData;
import com.bruzfin.api.insights.domain.ChartGrouping;
import com.bruzfin.api.insights.domain.ChartPeriod;
import com.bruzfin.api.insights.domain.ChartResult;
import com.bruzfin.api.insights.domain.ChartSeries;
import com.bruzfin.api.insights.domain.ChartType;
import com.bruzfin.api.insights.domain.InsightsException;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Gráficos com o PostgreSQL real: gráficos de cada usuário, padrão na primeira vez e números com a visibilidade. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("Gráficos e Row-Level Security")
class ChartsIT {

    private static final YearMonth MONTH = YearMonth.of(2026, 11);

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private ChartService charts;

    @Autowired
    private TransactionService entries;

    @Autowired
    private AccountService accounts;

    @Autowired
    private CategoryService categories;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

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

    private AccountView account(AccessScope scope, String name, Visibility visibility) {
        return as(scope, () -> accounts.create(scope, new AccountCommand(AccountType.CHECKING, name, visibility, true,
                BigDecimal.ZERO, null, null, null, null)));
    }

    private void entry(AccessScope scope, AccountView account, Direction direction, UUID category, String amount,
            LocalDate date, List<String> tags) {
        as(scope, () -> entries.create(scope, new TransactionCommand(account.id(), direction, new BigDecimal(amount),
                "Lançamento", null, category, date, tags)));
    }

    private static ChartConfig november(ChartType type, ChartData data, ChartGrouping groupBy) {
        return new ChartConfig(type, data, groupBy, ChartPeriod.CUSTOM, MONTH, MONTH);
    }

    @Test
    @DisplayName("cada usuário tem os seus; os padrão vêm uma vez só; outro membro não vê nem pela RLS")
    void chartsPerUser() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);

        List<Chart> first = as(me, () -> charts.list(me));
        assertThat(first).extracting(Chart::name).containsExactly("Gastos por categoria", "Entradas x saídas");
        Chart mine = as(me, () -> charts.create(me, new ChartCommand("Lazer por tag",
                november(ChartType.BAR, ChartData.OUT, ChartGrouping.TAG))));
        assertThat(mine.position()).isEqualTo(2);

        assertThat(as(partner, () -> charts.list(partner))).extracting(Chart::name)
                .containsExactly("Gastos por categoria", "Entradas x saídas");
        assertThatThrownBy(() -> as(partner, () -> charts.update(partner, mine.id(), new ChartCommand("Meu agora",
                mine.config())))).isInstanceOf(InsightsException.class);
        Integer visible = as(partner, () -> new TransactionTemplate(transactionManager).execute(status ->
                jdbc.queryForObject("select count(*) from chart where id = ?", Integer.class, mine.id())));
        assertThat(visible).as("RLS esconde o gráfico de outro membro").isZero();

        List<Chart> reordered = as(me, () -> charts.reorder(me,
                List.of(mine.id(), first.get(1).id(), first.get(0).id())));
        assertThat(reordered).extracting(Chart::name).containsExactly("Lazer por tag", "Entradas x saídas",
                "Gastos por categoria");

        for (Chart c : reordered) {
            as(me, () -> {
                charts.delete(me, c.id());
                return null;
            });
        }
        assertThat(as(me, () -> charts.list(me))).as("excluídos não voltam").isEmpty();
    }

    @Test
    @DisplayName("Lar = contas compartilhadas, Só eu = privadas próprias, sem transferência, por categoria e por tag")
    void data() {
        List<AccessScope> home = household(2);
        AccessScope me = home.get(0);
        AccessScope partner = home.get(1);
        UUID food = category(me, "Alimentação").id();
        UUID fun = category(me, "Lazer").id();
        UUID salary = category(me, "Salário").id();
        UUID transfer = category(me, "Transferência / fatura").id();
        AccountView shared = account(me, "Conta da casa", Visibility.SHARED);
        AccountView partnersOwn = account(partner, "Conta privada", Visibility.PRIVATE);
        AccountView myOwn = account(me, "Meu cartão", Visibility.PRIVATE);
        LocalDate day = MONTH.atDay(2);

        entry(me, shared, Direction.OUT, food, "200.00", day, List.of("mercado"));
        entry(partner, shared, Direction.OUT, fun, "50.00", day, List.of());
        entry(partner, shared, Direction.IN, salary, "8500.00", day, List.of());
        entry(me, shared, Direction.OUT, transfer, "616.27", day, List.of());
        entry(partner, partnersOwn, Direction.OUT, food, "999.00", day, List.of("mercado"));
        entry(me, myOwn, Direction.OUT, food, "30.00", day, List.of());
        entry(me, myOwn, Direction.OUT, transfer, "100.00", day, List.of());

        ChartResult byCategory = as(me, () -> charts.data(me,
                november(ChartType.DONUT, ChartData.OUT, ChartGrouping.CATEGORY), SummaryScope.HOUSEHOLD));
        assertThat(byCategory.series()).extracting(ChartSeries::label).containsExactly("Alimentação", "Lazer");
        assertThat(byCategory.series().getFirst().total()).as("sem contas privadas").isEqualByComparingTo("200.00");

        ChartResult mineOnly = as(me, () -> charts.data(me,
                november(ChartType.BAR, ChartData.IN_OUT, ChartGrouping.NONE), SummaryScope.MINE));
        assertThat(mineOnly.series().get(0).total()).isEqualByComparingTo("0");
        assertThat(mineOnly.series().get(1).total()).as("só a conta privada, sem a transferência").isEqualByComparingTo("30.00");

        ChartResult byTag = as(partner, () -> charts.data(partner,
                november(ChartType.BAR, ChartData.OUT, ChartGrouping.TAG), SummaryScope.HOUSEHOLD));
        assertThat(byTag.series()).extracting(ChartSeries::label).containsExactly("#mercado", "Sem tag");
        assertThat(byTag.series().getFirst().total()).isEqualByComparingTo("200.00");

        ChartResult othersOwn = as(partner, () -> charts.data(partner,
                november(ChartType.DONUT, ChartData.OUT, ChartGrouping.ACCOUNT), SummaryScope.MINE));
        assertThat(othersOwn.series()).extracting(ChartSeries::label).containsExactly("Conta privada");
        assertThat(othersOwn.series().getFirst().total()).isEqualByComparingTo("999.00");
    }

    @Test
    @DisplayName("sem lar ainda: recusa")
    void householdNotReady() {
        AccessScope lonely = new AccessScope(UUID.randomUUID(), null);
        assertThatThrownBy(() -> charts.list(lonely)).isInstanceOf(InsightsException.class);
    }
}
