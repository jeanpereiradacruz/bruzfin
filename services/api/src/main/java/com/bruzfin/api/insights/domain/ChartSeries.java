package com.bruzfin.api.insights.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Uma série do gráfico: um valor por mês (na ordem de {@link ChartResult#months()}) e o total do período.
 *
 * @param key identificador estável (id do grupo, {@code in}, {@code out}, {@code balance}, {@code none} ou
 *     {@code others}) para o app manter a cor de cada grupo
 */
public record ChartSeries(String key, String label, Kind kind, List<BigDecimal> values, BigDecimal total) {

    public enum Kind {
        INCOME, EXPENSE, BALANCE, GROUP
    }

    public ChartSeries {
        values = List.copyOf(values);
    }
}
