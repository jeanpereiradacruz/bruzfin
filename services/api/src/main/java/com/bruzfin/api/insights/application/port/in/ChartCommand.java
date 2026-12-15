package com.bruzfin.api.insights.application.port.in;

import com.bruzfin.api.insights.domain.ChartConfig;

/** Dados de criação ou edição de um gráfico (a configuração já validada). */
public record ChartCommand(String name, ChartConfig config) {
}
