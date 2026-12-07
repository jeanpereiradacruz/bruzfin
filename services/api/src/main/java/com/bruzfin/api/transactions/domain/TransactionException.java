package com.bruzfin.api.transactions.domain;

import java.util.Objects;

/** Regra dos lançamentos violada. A mensagem é segura para mostrar ao usuário (sem nomes nem valores). */
public class TransactionException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        HOUSEHOLD_NOT_READY("Seu lar ainda está sendo preparado. Tente de novo em instantes."),
        NOT_FOUND("Lançamento não encontrado."),
        ACCOUNT_NOT_FOUND("Conta não encontrada."),
        CATEGORY_NOT_FOUND("Categoria não encontrada."),
        MERCHANT_NOT_FOUND("Estabelecimento não encontrado."),
        CATEGORY_DOES_NOT_MATCH("Use uma categoria de saída numa compra e uma de entrada numa entrada."),
        INVALID_AMOUNT("O valor precisa ser maior que zero, com no máximo duas casas decimais."),
        INVALID_DESCRIPTION("A descrição precisa ter de 1 a 60 caracteres."),
        INVALID_DATE("Use uma data a partir de 2000 e até um ano à frente."),
        INVALID_TAG("A tag pode ter até 30 letras sem acento, números e hífens, sem espaços."),
        TOO_MANY_TAGS("Um lançamento pode ter até 10 tags."),
        INVALID_MONTH("Mês inválido."),
        TOO_MANY_HOUSEHOLD_TAGS("O lar chegou ao limite de 500 tags.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private final Reason reason;

    public TransactionException(Reason reason) {
        super(Objects.requireNonNull(reason, "reason").message());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
