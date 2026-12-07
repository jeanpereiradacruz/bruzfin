package com.bruzfin.api.insights.adapter.out.modules;

import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.insights.application.port.out.SummarySources;
import com.bruzfin.api.insights.domain.Movement;
import com.bruzfin.api.insights.domain.SpendingCategory;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.TransactionQueries;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;

/** Lançamentos e categorias pelas APIs públicas dos módulos de lançamentos e cadastros. */
@SecondaryAdapter
public final class ModuleSummarySources implements SummarySources {

    private final TransactionQueries transactions;
    private final CatalogDirectory catalog;

    public ModuleSummarySources(TransactionQueries transactions, CatalogDirectory catalog) {
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    @Override
    public List<Movement> movements(AccessScope viewer, YearMonth month) {
        return transactions.month(viewer, month).stream()
                .map(e -> new Movement(e.income(), e.amount(), e.categoryId(), e.createdBy()))
                .toList();
    }

    @Override
    public List<SpendingCategory> categories(UUID householdId) {
        return catalog.categories(householdId).stream()
                .map(c -> new SpendingCategory(c.id(), c.name(), c.icon(),
                        SpendingCategory.Kind.valueOf(c.kind().name()), c.monthlyLimit()))
                .toList();
    }
}
