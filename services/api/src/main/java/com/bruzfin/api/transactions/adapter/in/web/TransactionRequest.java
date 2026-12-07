package com.bruzfin.api.transactions.adapter.in.web;

import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.domain.Direction;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Valor em reais como texto decimal positivo ("214.37"); a direção dá o sinal. O app nunca usa float. */
@Schema(name = "TransactionRequest", description = "Compra (OUT) ou entrada (IN) numa conta ou cartão")
record TransactionRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID accountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull Direction direction,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "214.37", pattern = AMOUNT)
        @NotNull @Pattern(regexp = AMOUNT) String amount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 60,
                description = "Estabelecimento (compra) ou origem (entrada)") @NotBlank @Size(max = 60)
        String description,
        @Schema(description = "Estabelecimento cadastrado, se houver") UUID merchantId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID categoryId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-11-02") @NotNull LocalDate date,
        @ArraySchema(maxItems = 10, schema = @Schema(maxLength = 40, example = "compras-do-mes"))
        @Size(max = 10) List<@NotNull @Size(max = 40) String> tags) {

    static final String AMOUNT = "^\\d{1,12}(\\.\\d{1,2})?$";

    TransactionCommand toCommand() {
        return new TransactionCommand(accountId, direction, new BigDecimal(amount), description, merchantId,
                categoryId, date, tags == null ? List.of() : tags);
    }

    @Override
    public String toString() {
        return "TransactionRequest[direction=" + direction + ", date=" + date + "]";
    }
}
