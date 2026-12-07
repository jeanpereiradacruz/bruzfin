package com.bruzfin.api.catalog.application.port.in;

import java.util.List;
import java.util.UUID;

public record MerchantView(UUID id, String name, String statementName, UUID categoryId, List<String> tags) {

    @Override
    public String toString() {
        return "MerchantView[id=" + id + "]";
    }
}
