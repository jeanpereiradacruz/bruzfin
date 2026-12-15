package com.bruzfin.api.imports.domain;

import java.util.Objects;

/** Regra da fila "Para revisar" violada. A mensagem é segura para mostrar ao usuário (sem nomes nem valores). */
public class ImportsException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        HOUSEHOLD_NOT_READY("Seu lar ainda está sendo preparado. Tente de novo em instantes."),
        ITEM_NOT_FOUND("Este item não está mais na fila."),
        ACCOUNT_NOT_FOUND("Conta não encontrada."),
        ALREADY_DECIDED("Este item já foi adicionado ou ignorado."),
        CATEGORY_REQUIRED("Escolha a categoria antes de adicionar."),
        ENTRY_REJECTED("Não foi possível adicionar o lançamento."),
        INVALID_AMOUNT("O valor precisa ser maior que zero, com no máximo duas casas decimais."),
        INVALID_DATE("Use uma data a partir de 2000 e até um ano à frente."),
        INVALID_TEXT("O texto do banco precisa ter de 1 a 200 caracteres."),
        TOO_MANY_ITEMS("Envie até 2.000 itens de uma vez.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private final Reason reason;

    public ImportsException(Reason reason) {
        this(reason, reason.message());
    }

    /** Com uma mensagem mais precisa (ex.: o motivo que os lançamentos deram para recusar). */
    public ImportsException(Reason reason, String message) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }
}
