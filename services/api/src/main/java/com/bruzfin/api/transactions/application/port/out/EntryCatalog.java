package com.bruzfin.api.transactions.application.port.out;

import com.bruzfin.api.transactions.domain.CategoryUse;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Categorias, estabelecimentos e tags do lar (módulo de cadastros). */
@SecondaryPort
public interface EntryCatalog {

    Optional<CategoryUse> categoryUse(UUID householdId, UUID categoryId);

    boolean merchantExists(UUID householdId, UUID merchantId);

    /** Nome normalizado, ou vazio se não servir como tag. */
    Optional<String> normalizeTag(String typed);

    /**
     * Cria as tags que faltam.
     *
     * @throws com.bruzfin.api.transactions.domain.TransactionException TOO_MANY_HOUSEHOLD_TAGS no limite do lar
     */
    Map<String, UUID> ensureTags(UUID householdId, Collection<String> names);
}
