package com.bruzfin.api.imports.adapter.in.web;

import com.bruzfin.api.imports.application.port.in.ConfirmCommand;
import com.bruzfin.api.imports.application.port.in.IncomingItem;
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

/** Corpos das requisições da fila. */
final class ReviewRequests {

    static final String AMOUNT = "^\\d{1,12}(\\.\\d{1,2})?$";

    private ReviewRequests() {
    }

    @Schema(name = "NotificationPurchase", description = "Compra lida numa notificação do banco no celular")
    record Notification(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID accountId,
            @Schema(description = "Entrada (ex.: Pix recebido); padrão: saída") Boolean income,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "45.90", pattern = AMOUNT)
            @NotNull @Pattern(regexp = AMOUNT) String amount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-11-02") @NotNull LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 200,
                    example = "Compra aprovada de R$ 45,90 em PADARIA BOM GRAO") @NotBlank @Size(max = 200)
            String text,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 200,
                    description = "Identifica o aviso no celular: o mesmo aviso não entra duas vezes")
            @NotBlank @Size(max = 200) String key) {

        IncomingItem toItem() {
            return new IncomingItem(accountId, Boolean.TRUE.equals(income), new BigDecimal(amount), date, text, key);
        }

        @Override
        public String toString() {
            return "Notification[date=" + date + "]";
        }
    }

    @Schema(name = "ReviewConfirm", description = "Correções ao adicionar; o que vier vazio fica com a sugestão")
    record Confirm(
            UUID merchantId,
            UUID categoryId,
            @ArraySchema(maxItems = 10, schema = @Schema(maxLength = 40)) @Size(max = 10)
            List<@NotNull @Size(max = 40) String> tags,
            @Schema(maxLength = 60) @Size(max = 60) String description) {

        ConfirmCommand toCommand() {
            return new ConfirmCommand(merchantId, categoryId, tags, description);
        }

        @Override
        public String toString() {
            return "Confirm[category=" + (categoryId != null) + "]";
        }
    }

    @Schema(name = "ReviewIds", description = "Itens da fila")
    record Ids(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(max = 2000) List<UUID> ids) {
    }
}
