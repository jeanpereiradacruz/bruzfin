package com.bruzfin.api.insights.domain;

import java.util.Map;
import java.util.UUID;

/** Nomes para as legendas e quais categorias são "Não conta nos gastos". */
public record ChartLabels(Map<UUID, Category> categories, Map<UUID, String> merchants, Map<UUID, String> accounts) {

    public ChartLabels {
        categories = Map.copyOf(categories);
        merchants = Map.copyOf(merchants);
        accounts = Map.copyOf(accounts);
    }

    public record Category(String name, boolean transfer) {
    }
}
