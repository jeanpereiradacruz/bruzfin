package com.bruzfin.api.catalog.application.port.in;

import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import java.math.BigDecimal;
import java.util.UUID;

/** Categoria como o app vê: com a quantidade de estabelecimentos dela. */
public record CategoryView(UUID id, String name, CategoryKind kind, CategoryIcon icon, BigDecimal monthlyLimit,
        int merchantCount) {

    @Override
    public String toString() {
        return "CategoryView[id=" + id + "]";
    }
}
