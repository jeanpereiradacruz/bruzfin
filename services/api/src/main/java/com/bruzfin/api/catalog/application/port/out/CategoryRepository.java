package com.bruzfin.api.catalog.application.port.out;

import com.bruzfin.api.catalog.domain.Category;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository {

    List<Category> all(UUID householdId);

    Optional<Category> find(UUID householdId, UUID id);

    int count(UUID householdId);

    void insert(Category category);

    /** Insere as que não colidem com um nome existente (duas primeiras listagens ao mesmo tempo). */
    void insertMissing(List<Category> categories);

    void update(Category category);

    void delete(UUID householdId, UUID id);
}
