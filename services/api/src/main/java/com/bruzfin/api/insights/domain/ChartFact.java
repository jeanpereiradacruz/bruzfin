package com.bruzfin.api.insights.domain;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Um lançamento reduzido ao que os gráficos somam e agrupam. */
public record ChartFact(boolean income, BigDecimal amount, UUID categoryId, UUID merchantId, UUID accountId,
        UUID createdBy, YearMonth month, List<String> tags) {

    public ChartFact {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(createdBy, "createdBy");
        Objects.requireNonNull(month, "month");
        tags = List.copyOf(tags);
    }

    @Override
    public String toString() {
        return "ChartFact[income=" + income + ", month=" + month + "]";
    }
}
