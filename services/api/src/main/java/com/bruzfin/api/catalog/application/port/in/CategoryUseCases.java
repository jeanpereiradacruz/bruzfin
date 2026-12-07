package com.bruzfin.api.catalog.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.UUID;

/** Categorias do lar. Na primeira listagem, o lar recebe as categorias padrão. */
public interface CategoryUseCases {

    List<CategoryView> list(AccessScope scope);

    CategoryView create(AccessScope scope, CategoryCommand command);

    CategoryView update(AccessScope scope, UUID categoryId, CategoryCommand command);

    /** Exclui movendo os estabelecimentos (e, na fase 6, os lançamentos) para {@code moveTo}, do mesmo tipo. */
    void delete(AccessScope scope, UUID categoryId, UUID moveTo);
}
