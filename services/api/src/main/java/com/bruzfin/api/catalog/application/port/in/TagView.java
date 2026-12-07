package com.bruzfin.api.catalog.application.port.in;

import java.util.UUID;

/** Tag com a quantidade de usos (por enquanto, estabelecimentos; na fase 6, também lançamentos). */
public record TagView(UUID id, String name, int usage) {

    @Override
    public String toString() {
        return "TagView[id=" + id + "]";
    }
}
