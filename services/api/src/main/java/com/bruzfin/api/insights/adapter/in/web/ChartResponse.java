package com.bruzfin.api.insights.adapter.in.web;

import com.bruzfin.api.insights.domain.Chart;
import com.bruzfin.api.insights.domain.ChartData;
import com.bruzfin.api.insights.domain.ChartGrouping;
import com.bruzfin.api.insights.domain.ChartPeriod;
import com.bruzfin.api.insights.domain.ChartResult;
import com.bruzfin.api.insights.domain.ChartSeries;
import com.bruzfin.api.insights.domain.ChartType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Schema(name = "Chart", description = "Gráfico salvo do usuário (só a configuração)")
record ChartResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ChartType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ChartData data,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ChartGrouping groupBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ChartPeriod period,
        @Schema(nullable = true, example = "2026-01") String from,
        @Schema(nullable = true, example = "2026-06") String to) {

    static ChartResponse from(Chart chart) {
        return new ChartResponse(chart.id(), chart.name(), chart.config().type(), chart.config().data(),
                chart.config().groupBy(), chart.config().period(), month(chart.config().from()),
                month(chart.config().to()));
    }

    private static String month(YearMonth month) {
        return month == null ? null : month.toString();
    }

    @Schema(name = "ChartData", description = "Números de um gráfico. Valores em reais como texto decimal (\"214.37\")")
    record Data(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"2026-06\", \"2026-07\"]")
            List<String> months,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Series> series) {

        static Data from(ChartResult result) {
            return new Data(result.months().stream().map(YearMonth::toString).toList(),
                    result.series().stream().map(Series::from).toList());
        }
    }

    @Schema(name = "ChartSeries", description = "Uma série: um valor por mês, na ordem de months, e o total")
    record Series(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                    description = "Id do grupo, in, out, balance, none ou others") String key,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "Alimentação") String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ChartSeries.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> values,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "214.37") String total) {

        static Series from(ChartSeries s) {
            return new Series(s.key(), s.label(), s.kind(), s.values().stream().map(BigDecimal::toPlainString).toList(),
                    s.total().toPlainString());
        }
    }

    @Schema(name = "ChartOrder", description = "Nova ordem: os ids de todos os gráficos do usuário")
    record Order(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> ids) {
    }
}
