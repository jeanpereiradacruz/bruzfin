package com.bruzfin.api.transactions.adapter.out.modules;

import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.transactions.application.port.out.EntryCatalog;
import com.bruzfin.api.transactions.domain.CategoryUse;
import com.bruzfin.api.transactions.domain.TransactionException;
import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;

/** Cadastros pela API pública do módulo de cadastros. */
@SecondaryAdapter
public final class DirectoryEntryCatalog implements EntryCatalog {

    private final CatalogDirectory catalog;

    public DirectoryEntryCatalog(CatalogDirectory catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    @Override
    public Optional<CategoryUse> categoryUse(UUID householdId, UUID categoryId) {
        return catalog.category(householdId, categoryId).map(c -> CategoryUse.valueOf(c.kind().name()));
    }

    @Override
    public boolean merchantExists(UUID householdId, UUID merchantId) {
        return catalog.merchantExists(householdId, merchantId);
    }

    @Override
    public Optional<String> normalizeTag(String typed) {
        return catalog.normalizeTag(typed);
    }

    @Override
    public Map<String, UUID> ensureTags(UUID householdId, Collection<String> names) {
        try {
            return catalog.ensureTags(householdId, names);
        } catch (CatalogDirectory.TagLimitReachedException e) {
            throw new TransactionException(Reason.TOO_MANY_HOUSEHOLD_TAGS);
        }
    }
}
