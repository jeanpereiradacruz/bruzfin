package com.bruzfin.api.catalog.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Categorias com que todo lar começa. Depois são do lar: dá para renomear, trocar o ícone ou excluir. */
public final class DefaultCategories {

    private record Template(String name, CategoryKind kind, CategoryIcon icon) {
    }

    private static final List<Template> TEMPLATES = List.of(
            new Template("Moradia", CategoryKind.EXPENSE, CategoryIcon.HOME),
            new Template("Alimentação", CategoryKind.EXPENSE, CategoryIcon.FOOD),
            new Template("Transporte", CategoryKind.EXPENSE, CategoryIcon.CAR),
            new Template("Saúde", CategoryKind.EXPENSE, CategoryIcon.HEALTH),
            new Template("Lazer", CategoryKind.EXPENSE, CategoryIcon.FUN),
            new Template("Vestuário", CategoryKind.EXPENSE, CategoryIcon.SHIRT),
            new Template("Educação", CategoryKind.EXPENSE, CategoryIcon.GRAD),
            new Template("Outros gastos", CategoryKind.EXPENSE, CategoryIcon.OTHER),
            new Template("Salário", CategoryKind.INCOME, CategoryIcon.WALLET),
            new Template("Outras entradas", CategoryKind.INCOME, CategoryIcon.GIFT),
            new Template("Transferência / fatura", CategoryKind.TRANSFER, CategoryIcon.SWAP));

    private DefaultCategories() {
    }

    public static List<Category> forHousehold(UUID householdId, Instant now) {
        return TEMPLATES.stream()
                .map(t -> Category.create(householdId, t.name(), t.kind(), t.icon(), null, now))
                .toList();
    }
}
