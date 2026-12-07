package com.bruzfin.api.transactions.adapter.in.web;

import com.bruzfin.api.transactions.application.port.in.TransactionView;
import com.bruzfin.api.transactions.domain.Direction;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Schema(name = "Transaction", description = "Lançamento. Valor positivo em reais como texto decimal (\"214.37\")")
record TransactionResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID accountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Direction direction,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "214.37") String amount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String description,
        @Schema(description = "Estabelecimento cadastrado, se houver") UUID merchantId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID categoryId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> tags,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Foi o usuário quem lançou")
        boolean createdByMe) {

    static TransactionResponse from(TransactionView v) {
        return new TransactionResponse(v.id(), v.accountId(), v.direction(), v.amount().toPlainString(),
                v.description(), v.merchantId(), v.categoryId(), v.date(), v.tags(), v.createdByMe());
    }

    @Override
    public String toString() {
        return "TransactionResponse[id=" + id + ", direction=" + direction + "]";
    }
}
