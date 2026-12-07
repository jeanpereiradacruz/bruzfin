package com.bruzfin.api.catalog.adapter.in.web;

import com.bruzfin.api.catalog.application.port.in.CategoryCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Corpos das requisições dos cadastros. Valores em reais como texto decimal ("1200.00"). */
final class CatalogRequests {

    static final String POSITIVE_AMOUNT = "^\\d{1,12}(\\.\\d{1,2})?$";

    private CatalogRequests() {
    }

    @Schema(name = "CategoryRequest")
    record CategoryRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 40) @NotBlank @Size(max = 40) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                    description = "EXPENSE (Saídas), INCOME (Entradas) ou TRANSFER (Não conta nos gastos)")
            @NotNull CategoryKind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull CategoryIcon icon,
            @Schema(description = "Limite mensal (só Saídas)", example = "1200.00", pattern = POSITIVE_AMOUNT)
            @Pattern(regexp = POSITIVE_AMOUNT) String monthlyLimit) {

        CategoryCommand toCommand() {
            return new CategoryCommand(name, kind, icon, monthlyLimit == null ? null : new BigDecimal(monthlyLimit));
        }

        @Override
        public String toString() {
            return "CategoryRequest[kind=" + kind + "]";
        }
    }

    @Schema(name = "MerchantRequest")
    record MerchantRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 60) @NotBlank @Size(max = 60) String name,
            @Schema(description = "Como aparece no extrato do banco (para reconhecer na importação)", maxLength = 60)
            @Size(max = 60) String statementName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID categoryId,
            @ArraySchema(maxItems = 10, schema = @Schema(description = "Nome da tag, sem #", maxLength = 30))
            @Size(max = 10) List<@NotBlank @Size(max = 40) String> tags) {

        MerchantCommand toCommand() {
            return new MerchantCommand(name, statementName, categoryId, tags);
        }

        @Override
        public String toString() {
            return "MerchantRequest[categoryId=" + categoryId + "]";
        }
    }

    @Schema(name = "TagRequest")
    record TagRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Nome da tag, sem #", maxLength = 30)
            @NotBlank @Size(max = 40) String name) {

        @Override
        public String toString() {
            return "TagRequest[****]";
        }
    }
}
