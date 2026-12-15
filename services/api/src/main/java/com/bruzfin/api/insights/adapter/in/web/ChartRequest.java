package com.bruzfin.api.insights.adapter.in.web;

import com.bruzfin.api.insights.application.port.in.ChartCommand;
import com.bruzfin.api.insights.domain.ChartConfig;
import com.bruzfin.api.insights.domain.ChartData;
import com.bruzfin.api.insights.domain.ChartGrouping;
import com.bruzfin.api.insights.domain.ChartPeriod;
import com.bruzfin.api.insights.domain.ChartType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.YearMonth;

@Schema(name = "ChartRequest", description = "Gráfico a criar ou editar")
record ChartRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 40, example = "Gastos por categoria")
        @NotBlank @Size(max = 40) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull ChartType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull ChartData data,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull ChartGrouping groupBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull ChartPeriod period,
        @Schema(description = "Mês inicial (só no personalizado)", example = "2026-01", pattern = MONTH)
        @Pattern(regexp = MONTH) String from,
        @Schema(description = "Mês final (só no personalizado)", example = "2026-06", pattern = MONTH)
        @Pattern(regexp = MONTH) String to) {

    static final String MONTH = "^\\d{4}-(0[1-9]|1[0-2])$";

    ChartCommand toCommand() {
        return new ChartCommand(name, config(type, data, groupBy, period, from, to));
    }

    static ChartConfig config(ChartType type, ChartData data, ChartGrouping groupBy, ChartPeriod period, String from,
            String to) {
        return new ChartConfig(type, data, groupBy, period, month(from), month(to));
    }

    private static YearMonth month(String text) {
        return text == null || text.isBlank() ? null : YearMonth.parse(text);
    }
}
