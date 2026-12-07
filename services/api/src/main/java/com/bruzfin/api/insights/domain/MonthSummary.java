package com.bruzfin.api.insights.domain;

import java.math.BigDecimal;
import java.text.Collator;
import java.time.YearMonth;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Resumo do mês: entradas (categorias de Entradas), saídas (categorias de Saídas) e o saldo entre elas, mais os
 * gastos por categoria do maior para o menor. Lançamentos em categorias "Não conta nos gastos" (transferência entre
 * contas, pagamento de fatura) não entram em nada.
 */
@ValueObject
public record MonthSummary(YearMonth month, SummaryScope scope, BigDecimal income, BigDecimal expense,
        List<CategorySpending> categories) {

    private static final Collator PT_BR = Collator.getInstance(Locale.of("pt", "BR"));

    public MonthSummary {
        Objects.requireNonNull(month, "month");
        Objects.requireNonNull(scope, "scope");
        categories = List.copyOf(categories);
    }

    public BigDecimal balance() {
        return income.subtract(expense);
    }

    /** Soma os lançamentos visíveis; com "Só eu", apenas os lançados por {@code userId}. */
    public static MonthSummary of(YearMonth month, SummaryScope scope, UUID userId, Collection<Movement> movements,
            Collection<SpendingCategory> categories) {
        Map<UUID, SpendingCategory> byId = categories.stream()
                .collect(Collectors.toMap(SpendingCategory::id, Function.identity()));
        BigDecimal income = BigDecimal.ZERO.setScale(2);
        BigDecimal expense = BigDecimal.ZERO.setScale(2);
        Map<UUID, BigDecimal> spent = new HashMap<>();
        for (Movement m : movements) {
            if (scope == SummaryScope.MINE && !m.createdBy().equals(userId)) {
                continue;
            }
            SpendingCategory category = byId.get(m.categoryId());
            if (category == null || category.kind() == SpendingCategory.Kind.TRANSFER) {
                continue;
            }
            if (m.income() && category.kind() == SpendingCategory.Kind.INCOME) {
                income = income.add(m.amount());
            } else if (!m.income() && category.kind() == SpendingCategory.Kind.EXPENSE) {
                expense = expense.add(m.amount());
                spent.merge(category.id(), m.amount(), BigDecimal::add);
            }
        }
        List<CategorySpending> perCategory = spent.entrySet().stream()
                .map(e -> {
                    SpendingCategory c = byId.get(e.getKey());
                    return new CategorySpending(c.id(), c.name(), c.icon(), e.getValue(), c.monthlyLimit());
                })
                .sorted(Comparator.comparing(CategorySpending::spent).reversed()
                        .thenComparing(CategorySpending::name, PT_BR))
                .toList();
        return new MonthSummary(month, scope, income, expense, perCategory);
    }
}
