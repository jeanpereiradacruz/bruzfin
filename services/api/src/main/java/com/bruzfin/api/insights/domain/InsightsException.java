package com.bruzfin.api.insights.domain;

import java.util.Objects;

/** Pedido de resumo ou de gráfico inválido. A mensagem é segura para mostrar ao usuário. */
public class InsightsException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        HOUSEHOLD_NOT_READY("Seu lar ainda está sendo preparado. Tente de novo em instantes."),
        INVALID_MONTH("Mês inválido."),
        CHART_NOT_FOUND("Este gráfico não existe mais."),
        INVALID_CHART_NAME("Dê ao gráfico um nome de 1 a 40 caracteres."),
        CHART_BALANCE_GROUPED("Saldo é um valor por mês: use barras ou linha, sem agrupar."),
        CHART_IN_OUT_GROUPED("Entradas e saídas já são dois grupos: em \"Agrupar por\", escolha \"Nenhum\"."),
        CHART_DONUT_UNGROUPED("A rosca divide o total em partes: escolha como agrupar."),
        INVALID_CHART_PERIOD("No período personalizado, informe o mês inicial e o final, com até 24 meses."),
        CHART_LIMIT_REACHED("Você chegou ao limite de 20 gráficos. Exclua um para criar outro."),
        INVALID_CHART_ORDER("A nova ordem precisa ter cada um dos seus gráficos uma vez.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private final Reason reason;

    public InsightsException(Reason reason) {
        super(Objects.requireNonNull(reason, "reason").message());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
