package com.bruzfin.api.catalog;

import java.util.UUID;

/**
 * Implementado pelo módulo que guarda lançamentos por categoria. Conta e move <strong>todos</strong> os
 * lançamentos da categoria no lar, inclusive os de contas "Só minha" de outros membros, porque a categoria é do
 * lar: excluí-la ou trocar o tipo dela afeta todos.
 */
public interface CategoryEntries {

    long count(UUID householdId, UUID categoryId);

    void move(UUID householdId, UUID fromCategoryId, UUID toCategoryId);
}
