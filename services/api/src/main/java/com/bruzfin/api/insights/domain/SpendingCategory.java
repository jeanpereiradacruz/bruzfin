package com.bruzfin.api.insights.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Categoria como o resumo precisa dela: o tipo decide em que total o lançamento entra. */
public record SpendingCategory(UUID id, String name, String icon, Kind kind, BigDecimal monthlyLimit) {

    public enum Kind {
        EXPENSE, INCOME, TRANSFER
    }

    public SpendingCategory {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
    }
}
