package com.bruzfin.api.insights.domain;

/** O que o gráfico soma. "Não conta nos gastos" fica sempre de fora. */
public enum ChartData {
    /** Saídas (compras). */
    OUT,
    /** Entradas. */
    IN,
    /** Entradas e saídas lado a lado. */
    IN_OUT,
    /** Entradas menos saídas, por mês. */
    BALANCE
}
