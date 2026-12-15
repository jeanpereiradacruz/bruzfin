package com.bruzfin.api.insights.adapter.out.modules;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.catalog.CatalogDirectory.CategoryRef.Kind;
import com.bruzfin.api.insights.application.port.out.ChartSources;
import com.bruzfin.api.insights.domain.ChartFact;
import com.bruzfin.api.insights.domain.ChartLabels;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.TransactionQueries;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;

/** Lançamentos, categorias, estabelecimentos e contas pelas APIs públicas dos outros módulos. */
@SecondaryAdapter
public final class ModuleChartSources implements ChartSources {

    private final TransactionQueries transactions;
    private final CatalogDirectory catalog;
    private final AccountDirectory accounts;

    public ModuleChartSources(TransactionQueries transactions, CatalogDirectory catalog, AccountDirectory accounts) {
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.accounts = Objects.requireNonNull(accounts, "accounts");
    }

    @Override
    public List<ChartFact> facts(AccessScope viewer, YearMonth first, YearMonth last) {
        return transactions.between(viewer, first.atDay(1), last.plusMonths(1).atDay(1)).stream()
                .map(e -> new ChartFact(e.income(), e.amount(), e.categoryId(), e.merchantId(), e.accountId(),
                        e.createdBy(), YearMonth.from(e.date()), e.tags()))
                .toList();
    }

    @Override
    public ChartLabels labels(AccessScope viewer) {
        UUID household = viewer.household().orElseThrow();
        Map<UUID, ChartLabels.Category> categories = new HashMap<>();
        catalog.categories(household).forEach(c ->
                categories.put(c.id(), new ChartLabels.Category(c.name(), c.kind() == Kind.TRANSFER)));
        Map<UUID, String> accountNames = new HashMap<>();
        accounts.visible(viewer).forEach(a -> accountNames.put(a.id(), a.name()));
        return new ChartLabels(categories, catalog.merchantNames(household), accountNames);
    }
}
