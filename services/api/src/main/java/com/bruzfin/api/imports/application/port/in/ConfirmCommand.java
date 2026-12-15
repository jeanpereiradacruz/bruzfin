package com.bruzfin.api.imports.application.port.in;

import java.util.List;
import java.util.UUID;

/** Correções do usuário ao adicionar; cada campo nulo fica com a sugestão. */
public record ConfirmCommand(UUID merchantId, UUID categoryId, List<String> tags, String description) {

    public static final ConfirmCommand AS_SUGGESTED = new ConfirmCommand(null, null, null, null);

    @Override
    public String toString() {
        return "ConfirmCommand[merchant=" + (merchantId != null) + ", category=" + (categoryId != null) + "]";
    }
}
