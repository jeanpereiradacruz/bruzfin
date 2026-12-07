package com.bruzfin.api.accounts.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Valores em reais: no máximo 2 casas decimais e abaixo de R$ 1 trilhão (cabe com folga em NUMERIC(19,2)). */
public final class Amounts {

    public static final BigDecimal LIMIT = new BigDecimal("1000000000000");

    private Amounts() {
    }

    /** Valor com 2 casas; negativo permitido (saldo de conta pode ficar negativo). */
    public static BigDecimal of(BigDecimal value) {
        if (value == null || value.stripTrailingZeros().scale() > 2 || value.abs().compareTo(LIMIT) >= 0) {
            throw new AccountException(AccountException.Reason.INVALID_AMOUNT);
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
}
