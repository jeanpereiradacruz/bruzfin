package com.bruzfin.api.insights.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Resumo do mês")
class MonthSummaryTest {

    private static final YearMonth MONTH = YearMonth.of(2026, 11);
    private static final boolean SHARED = true;
    private static final boolean PRIVATE = false;
    private static final SpendingCategory FOOD = category("Alimentação", SpendingCategory.Kind.EXPENSE, "400.00");
    private static final SpendingCategory FUN = category("Lazer", SpendingCategory.Kind.EXPENSE, null);
    private static final SpendingCategory HEALTH = category("Saúde", SpendingCategory.Kind.EXPENSE, "100.00");
    private static final SpendingCategory SALARY = category("Salário", SpendingCategory.Kind.INCOME, null);
    private static final SpendingCategory TRANSFER = category("Transferência", SpendingCategory.Kind.TRANSFER, null);
    private static final List<SpendingCategory> ALL = List.of(FOOD, FUN, HEALTH, SALARY, TRANSFER);

    private static SpendingCategory category(String name, SpendingCategory.Kind kind, String limit) {
        return new SpendingCategory(UUID.randomUUID(), name, "OTHER", kind, limit == null ? null : new BigDecimal(limit));
    }

    private static Movement out(SpendingCategory c, String amount, boolean shared) {
        return new Movement(false, new BigDecimal(amount), c.id(), shared);
    }

    private static Movement in(SpendingCategory c, String amount, boolean shared) {
        return new Movement(true, new BigDecimal(amount), c.id(), shared);
    }

    private static final List<Movement> MOVEMENTS = List.of(
            out(FOOD, "214.37", PRIVATE), out(FOOD, "100.00", SHARED), out(FUN, "59.00", PRIVATE), out(HEALTH, "80.00", SHARED),
            in(SALARY, "8500.00", SHARED), out(TRANSFER, "616.27", PRIVATE), in(TRANSFER, "616.27", PRIVATE));

    @Test
    @DisplayName("lar: só contas compartilhadas, ignora 'Não conta nos gastos' e ordena as categorias pelo gasto")
    void household() {
        MonthSummary s = MonthSummary.of(MONTH, SummaryScope.HOUSEHOLD, MOVEMENTS, ALL);

        assertThat(s.income()).isEqualByComparingTo("8500.00");
        assertThat(s.expense()).isEqualByComparingTo("180.00");
        assertThat(s.balance()).isEqualByComparingTo("8320.00");
        assertThat(s.categories()).extracting(CategorySpending::name).containsExactly("Alimentação", "Saúde");
        assertThat(s.categories().getFirst().spent()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("só eu: apenas as contas privadas do usuário")
    void mine() {
        MonthSummary s = MonthSummary.of(MONTH, SummaryScope.MINE, MOVEMENTS, ALL);

        assertThat(s.income()).isEqualByComparingTo("0");
        assertThat(s.expense()).isEqualByComparingTo("273.37");
        assertThat(s.balance()).isEqualByComparingTo("-273.37");
        assertThat(s.categories()).extracting(CategorySpending::name).containsExactly("Alimentação", "Lazer");
    }

    @Test
    @DisplayName("limite: percentual para baixo e alerta a partir de 80%; sem limite, nada")
    void limits() {
        List<Movement> shared = MOVEMENTS.stream()
                .map(m -> new Movement(m.income(), m.amount(), m.categoryId(), SHARED)).toList();
        MonthSummary s = MonthSummary.of(MONTH, SummaryScope.HOUSEHOLD, shared, ALL);
        CategorySpending food = s.categories().get(0);
        CategorySpending health = s.categories().get(1);
        CategorySpending fun = s.categories().get(2);

        assertThat(food.limitPercent()).isEqualTo(78);
        assertThat(food.nearLimit()).isFalse();
        assertThat(health.limitPercent()).isEqualTo(80);
        assertThat(health.nearLimit()).isTrue();
        assertThat(health.overLimit()).isFalse();
        assertThat(fun.limitPercent()).isNull();
        assertThat(fun.nearLimit()).isFalse();
        assertThat(new CategorySpending(HEALTH.id(), "Saúde", "OTHER", new BigDecimal("100.01"),
                new BigDecimal("100")).overLimit()).isTrue();
    }

    @Test
    @DisplayName("mês vazio: tudo zero, com duas casas")
    void empty() {
        MonthSummary s = MonthSummary.of(MONTH, SummaryScope.HOUSEHOLD, List.of(), ALL);

        assertThat(s.income().toPlainString()).isEqualTo("0.00");
        assertThat(s.balance().toPlainString()).isEqualTo("0.00");
        assertThat(s.categories()).isEmpty();
    }
}
