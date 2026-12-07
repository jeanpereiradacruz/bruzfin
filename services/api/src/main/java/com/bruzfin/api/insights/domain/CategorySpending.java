package com.bruzfin.api.insights.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Quanto saiu numa categoria no mês. Com limite mensal: o percentual usado (arredondado para baixo) e o alerta,
 * que acende a partir de 80% do limite.
 */
public record CategorySpending(UUID categoryId, String name, String icon, BigDecimal spent, BigDecimal monthlyLimit) {

    private static final BigDecimal ALERT_RATIO = new BigDecimal("0.80");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Percentual do limite já gasto, ou nulo sem limite. */
    public Integer limitPercent() {
        if (monthlyLimit == null) {
            return null;
        }
        return spent.multiply(HUNDRED).divide(monthlyLimit, 0, RoundingMode.DOWN).intValueExact();
    }

    /** Gastos chegaram a 80% do limite (inclui o limite estourado). */
    public boolean nearLimit() {
        return monthlyLimit != null && spent.compareTo(monthlyLimit.multiply(ALERT_RATIO)) >= 0;
    }

    public boolean overLimit() {
        return monthlyLimit != null && spent.compareTo(monthlyLimit) > 0;
    }

    @Override
    public String toString() {
        return "CategorySpending[categoryId=" + categoryId + "]";
    }
}
