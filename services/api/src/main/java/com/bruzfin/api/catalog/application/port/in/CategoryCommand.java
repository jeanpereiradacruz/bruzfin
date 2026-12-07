package com.bruzfin.api.catalog.application.port.in;

import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import java.math.BigDecimal;

public record CategoryCommand(String name, CategoryKind kind, CategoryIcon icon, BigDecimal monthlyLimit) {

    @Override
    public String toString() {
        return "CategoryCommand[kind=" + kind + "]";
    }
}
