package com.bruzfin.api.accounts.domain;

import java.util.Objects;

/** Regra de contas violada. A mensagem é segura para mostrar ao usuário (sem nomes nem valores). */
public class AccountException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        HOUSEHOLD_NOT_READY("Seu lar ainda está sendo preparado. Tente de novo em instantes."),
        NOT_FOUND("Conta ou cartão não encontrado."),
        INVALID_NAME("O nome precisa ter de 1 a 40 caracteres."),
        INVALID_AMOUNT("Valor inválido. Use no máximo duas casas decimais."),
        INVALID_LIMIT("O limite do cartão precisa ser maior que zero."),
        INVALID_DAY("Os dias de fechamento e de vencimento vão de 1 a 31."),
        BALANCE_REQUIRED("Informe o saldo atual da conta."),
        CARD_TERMS_REQUIRED("Informe o limite, os dias de fechamento e de vencimento e a conta que paga a fatura."),
        INVALID_PAYMENT_ACCOUNT("A fatura precisa ser paga por uma conta corrente, poupança ou dinheiro do lar."),
        PAYMENT_ACCOUNT_NOT_SHARED("Cartão compartilhado precisa ser pago por uma conta compartilhada."),
        PAYS_SOMEONE_ELSES_CARD("Esta conta paga a fatura de um cartão de outra pessoa ou compartilhado, "
                + "então precisa continuar compartilhada."),
        PAYS_A_CARD("Esta conta paga a fatura de um cartão. Troque a conta do cartão antes de excluir."),
        TYPE_CHANGE_NOT_ALLOWED("Uma conta não pode virar cartão, nem um cartão virar conta."),
        VISIBILITY_OWNER_ONLY("Só quem criou a conta pode mudar a visibilidade."),
        TOO_MANY_ACCOUNTS("Você chegou ao limite de 50 contas e cartões.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private final Reason reason;

    public AccountException(Reason reason) {
        super(Objects.requireNonNull(reason, "reason").message());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
