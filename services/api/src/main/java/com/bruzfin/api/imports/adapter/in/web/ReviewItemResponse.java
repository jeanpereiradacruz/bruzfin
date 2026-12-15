package com.bruzfin.api.imports.adapter.in.web;

import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.Suggestion;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Schema(name = "ReviewItem", description = "Compra esperando confirmação na fila \"Para revisar\"")
record ReviewItemResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID accountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ReviewOrigin origin,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"IN", "OUT"}) String direction,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "45.90") String amount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-11-02") LocalDate date,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "Compra aprovada em PADARIA BOM GRAO")
        String bankText,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "STATEMENT: estabelecimento reconhecido; HISTORY: mesmo texto confirmado antes; NONE")
        Suggestion.Source suggestion,
        @Schema(nullable = true) UUID merchantId,
        @Schema(nullable = true) UUID categoryId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> tags,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Parece já existir (lançamento ou item de outra origem): ignorado por padrão")
        boolean duplicate) {

    static ReviewItemResponse from(ReviewItem item) {
        return new ReviewItemResponse(item.id(), item.accountId(), item.origin(), item.income() ? "IN" : "OUT",
                item.amount().toPlainString(), item.date(), item.bankText(), item.suggestion().source(),
                item.suggestion().merchantId(), item.suggestion().categoryId(), item.suggestion().tags(),
                item.duplicate());
    }

    @Override
    public String toString() {
        return "ReviewItemResponse[id=" + id + "]";
    }
}
