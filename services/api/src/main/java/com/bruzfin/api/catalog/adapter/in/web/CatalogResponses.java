package com.bruzfin.api.catalog.adapter.in.web;

import com.bruzfin.api.catalog.application.port.in.CategoryView;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.port.in.TagView;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

final class CatalogResponses {

    private CatalogResponses() {
    }

    @Schema(name = "CategoryResponse")
    record CategoryResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) CategoryKind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) CategoryIcon icon,
            @Schema(description = "Limite mensal em reais (texto decimal)", example = "1200.00") String monthlyLimit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int merchantCount) {

        static CategoryResponse from(CategoryView v) {
            return new CategoryResponse(v.id(), v.name(), v.kind(), v.icon(),
                    v.monthlyLimit() == null ? null : v.monthlyLimit().toPlainString(), v.merchantCount());
        }
    }

    @Schema(name = "MerchantResponse")
    record MerchantResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            String statementName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID categoryId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> tags) {

        static MerchantResponse from(MerchantView v) {
            return new MerchantResponse(v.id(), v.name(), v.statementName(), v.categoryId(), v.tags());
        }
    }

    @Schema(name = "TagResponse")
    record TagResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Quantos estabelecimentos usam a tag")
            int usage) {

        static TagResponse from(TagView v) {
            return new TagResponse(v.id(), v.name(), v.usage());
        }
    }
}
