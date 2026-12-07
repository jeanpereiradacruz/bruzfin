package com.bruzfin.api.insights.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Um lançamento reduzido ao que se soma. */
public record Movement(boolean income, BigDecimal amount, UUID categoryId, UUID createdBy) {

    public Movement {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(createdBy, "createdBy");
    }

    @Override
    public String toString() {
        return "Movement[income=" + income + "]";
    }
}
