package com.bruzfin.api.catalog.application.port.in;

import java.util.List;
import java.util.UUID;

/** As tags vêm pelo nome; as que ainda não existem são criadas. */
public record MerchantCommand(String name, String statementName, UUID categoryId, List<String> tags) {

    @Override
    public String toString() {
        return "MerchantCommand[categoryId=" + categoryId + "]";
    }
}
