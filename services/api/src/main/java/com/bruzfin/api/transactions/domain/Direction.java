package com.bruzfin.api.transactions.domain;

import java.math.BigDecimal;

/** Saída (compra, pagamento) ou entrada (salário, reembolso). O valor do lançamento é sempre positivo. */
public enum Direction {
    OUT, IN;

    /** Quanto o lançamento soma no saldo da conta. */
    public BigDecimal signed(BigDecimal amount) {
        return this == IN ? amount : amount.negate();
    }
}
