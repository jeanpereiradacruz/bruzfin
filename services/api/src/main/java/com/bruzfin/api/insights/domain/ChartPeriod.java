package com.bruzfin.api.insights.domain;

import java.time.YearMonth;

/** Janela de meses do gráfico, contada a partir do mês atual. */
public enum ChartPeriod {
    THIS_MONTH, LAST_6_MONTHS, THIS_YEAR, CUSTOM;

    /** Primeiro e último mês (inclusive). {@code from}/{@code to} só valem no personalizado. */
    public YearMonth[] range(YearMonth current, YearMonth from, YearMonth to) {
        return switch (this) {
            case THIS_MONTH -> new YearMonth[] {current, current};
            case LAST_6_MONTHS -> new YearMonth[] {current.minusMonths(5), current};
            case THIS_YEAR -> new YearMonth[] {YearMonth.of(current.getYear(), 1), current};
            case CUSTOM -> new YearMonth[] {from, to};
        };
    }
}
