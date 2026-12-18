package com.bruzfin.api.accounts.adapter.in.web;

import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.UUID;

@Schema(name = "Account", description = "Conta ou cartão. Valores em reais como texto decimal (\"1234.56\")")
record AccountResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AccountType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Visibility visibility,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "O usuário é o dono: só ele pode mudar a visibilidade") boolean ownedByMe,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean includeInTotal,
        @Schema(description = "Saldo atual (só conta)", example = "5420.18") String currentBalance,
        @Schema(description = "Limite (só cartão)", example = "5000.00") String creditLimit,
        @Schema(description = "Dia de fechamento (só cartão)") Integer closingDay,
        @Schema(description = "Dia de vencimento (só cartão)") Integer dueDay,
        @Schema(description = "Conta que paga a fatura (só cartão; opcional)") UUID paymentAccountId) {

    static AccountResponse from(AccountView view) {
        return new AccountResponse(view.id(), view.type(), view.name(), view.visibility(), view.ownedByMe(),
                view.includeInTotal(), text(view.currentBalance()), text(view.creditLimit()), view.closingDay(),
                view.dueDay(), view.paymentAccountId());
    }

    private static String text(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    @Override
    public String toString() {
        return "AccountResponse[id=" + id + ", type=" + type + "]";
    }
}
