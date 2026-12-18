package com.bruzfin.api.accounts.adapter.in.web;

import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/** Valores em reais como texto decimal ("1234.56"): o app trabalha em centavos e nunca usa float. */
@Schema(name = "AccountRequest", description = "Conta (saldo atual) ou cartão (limite, dias e conta que paga a fatura)")
record AccountRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull AccountType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 40) @NotBlank @Size(max = 40) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull Visibility visibility,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Somar no saldo da tela Início")
        @NotNull Boolean includeInTotal,
        @Schema(description = "Saldo atual da conta (obrigatório fora do cartão)", example = "5420.18",
                pattern = AMOUNT) @Pattern(regexp = AMOUNT) String currentBalance,
        @Schema(description = "Limite do cartão", example = "5000.00", pattern = POSITIVE_AMOUNT)
        @Pattern(regexp = POSITIVE_AMOUNT) String creditLimit,
        @Schema(description = "Dia de fechamento da fatura", minimum = "1", maximum = "31") @Min(1) @Max(31)
        Integer closingDay,
        @Schema(description = "Dia de vencimento da fatura", minimum = "1", maximum = "31") @Min(1) @Max(31)
        Integer dueDay,
        @Schema(description = "Conta que paga a fatura do cartão (opcional)") UUID paymentAccountId) {

    static final String AMOUNT = "^-?\\d{1,12}(\\.\\d{1,2})?$";
    static final String POSITIVE_AMOUNT = "^\\d{1,12}(\\.\\d{1,2})?$";

    AccountCommand toCommand() {
        return new AccountCommand(type, name, visibility, includeInTotal, decimal(currentBalance),
                decimal(creditLimit), closingDay, dueDay, paymentAccountId);
    }

    private static BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    @Override
    public String toString() {
        return "AccountRequest[type=" + type + ", visibility=" + visibility + "]";
    }
}
