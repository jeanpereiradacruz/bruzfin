package com.bruzfin.api.insights.domain;

import com.bruzfin.api.insights.domain.InsightsException.Reason;
import com.bruzfin.api.shared.domain.UuidV7;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Gráfico salvo por um usuário (cada membro do lar tem os seus). */
public record Chart(UUID id, String name, ChartConfig config, int position) {

    public static final int MAX_NAME_LENGTH = 40;
    public static final int MAX_PER_USER = 20;

    public Chart {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(config, "config");
        name = name(name);
    }

    public static Chart create(String name, ChartConfig config, int position) {
        return new Chart(UuidV7.next(), name, config, position);
    }

    public Chart edit(String newName, ChartConfig newConfig) {
        return new Chart(id, newName, newConfig, position);
    }

    /** Os dois gráficos do design, criados na primeira visita à aba Gráficos. */
    public static List<Chart> defaults() {
        return List.of(
                create("Gastos por categoria", new ChartConfig(ChartType.DONUT, ChartData.OUT,
                        ChartGrouping.CATEGORY, ChartPeriod.THIS_MONTH, null, null), 0),
                create("Entradas x saídas", new ChartConfig(ChartType.BAR, ChartData.IN_OUT, ChartGrouping.NONE,
                        ChartPeriod.LAST_6_MONTHS, null, null), 1));
    }

    private static String name(String typed) {
        String trimmed = typed == null ? "" : typed.strip().replaceAll("\\s+", " ");
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new InsightsException(Reason.INVALID_CHART_NAME);
        }
        return trimmed;
    }

    @Override
    public String toString() {
        return "Chart[id=" + id + ", " + config + "]";
    }
}
