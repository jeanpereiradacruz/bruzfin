package com.bruzfin.api.insights.domain;

import com.bruzfin.api.insights.domain.InsightsException.Reason;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * O que um gráfico mostra. Combinações que não fazem sentido são recusadas na criação:
 * <ul>
 *   <li>Saldo: só barras ou linha, sem agrupar;</li>
 *   <li>Entradas e saídas: sem agrupar (elas já são os dois grupos);</li>
 *   <li>Rosca: precisa de grupos (agrupamento, ou entradas e saídas);</li>
 *   <li>Personalizado: mês inicial e final, até 24 meses; nos outros períodos, sem meses.</li>
 * </ul>
 */
public record ChartConfig(ChartType type, ChartData data, ChartGrouping groupBy, ChartPeriod period,
        YearMonth from, YearMonth to) {

    public static final int MAX_CUSTOM_MONTHS = 24;

    public ChartConfig {
        if (type == null || data == null || groupBy == null || period == null) {
            throw new IllegalArgumentException("configuração incompleta");
        }
        if (data == ChartData.BALANCE && (groupBy != ChartGrouping.NONE || type == ChartType.DONUT)) {
            throw new InsightsException(Reason.CHART_BALANCE_GROUPED);
        }
        if (data == ChartData.IN_OUT && groupBy != ChartGrouping.NONE) {
            throw new InsightsException(Reason.CHART_IN_OUT_GROUPED);
        }
        if (type == ChartType.DONUT && groupBy == ChartGrouping.NONE && data != ChartData.IN_OUT) {
            throw new InsightsException(Reason.CHART_DONUT_UNGROUPED);
        }
        if (period == ChartPeriod.CUSTOM) {
            if (from == null || to == null || from.isAfter(to) || from.getYear() < 2000 || to.getYear() > 2100
                    || ChronoUnit.MONTHS.between(from, to) + 1 > MAX_CUSTOM_MONTHS) {
                throw new InsightsException(Reason.INVALID_CHART_PERIOD);
            }
        } else if (from != null || to != null) {
            throw new InsightsException(Reason.INVALID_CHART_PERIOD);
        }
    }

    /** Os meses do gráfico, do mais antigo ao mais recente. */
    public List<YearMonth> months(YearMonth current) {
        Objects.requireNonNull(current, "current");
        YearMonth[] range = period.range(current, from, to);
        List<YearMonth> months = new ArrayList<>();
        for (YearMonth m = range[0]; !m.isAfter(range[1]); m = m.plusMonths(1)) {
            months.add(m);
        }
        return List.copyOf(months);
    }
}
