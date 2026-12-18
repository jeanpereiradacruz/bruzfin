package com.bruzfin.api.insights.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Um lançamento reduzido ao que se soma; {@code shared} diz se veio de conta compartilhada. */
public record Movement(boolean income, BigDecimal amount, UUID categoryId, boolean shared) {

    public Movement {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(categoryId, "categoryId");
    }

    @Override
    public String toString() {
        return "Movement[income=" + income + "]";
    }
}
