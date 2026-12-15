package com.bruzfin.api.imports.adapter.out.modules;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.accounts.AccountDirectory.AccountRef.Visibility;
import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.catalog.CatalogDirectory.CategoryRef.Kind;
import com.bruzfin.api.catalog.CatalogDirectory.MerchantRef;
import com.bruzfin.api.imports.application.port.out.ReviewSources;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.TransactionQueries;
import com.bruzfin.api.transactions.TransactionQueries.EntryMatch;
import com.bruzfin.api.transactions.TransactionRecorder;
import com.bruzfin.api.transactions.TransactionRecorder.EntryRejectedException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;

/** Contas, cadastros e lançamentos pelas APIs públicas desses módulos. */
@SecondaryAdapter
public final class ModuleReviewSources implements ReviewSources {

    private final AccountDirectory accounts;
    private final CatalogDirectory catalog;
    private final TransactionQueries queries;
    private final TransactionRecorder recorder;

    public ModuleReviewSources(AccountDirectory accounts, CatalogDirectory catalog, TransactionQueries queries,
            TransactionRecorder recorder) {
        this.accounts = Objects.requireNonNull(accounts, "accounts");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.queries = Objects.requireNonNull(queries, "queries");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public Optional<Account> account(AccessScope viewer, UUID accountId) {
        return accounts.find(viewer, accountId)
                .map(a -> new Account(a.id(), a.visibility() == Visibility.SHARED, a.ownerId(),
                        a.card()));
    }

    @Override
    public Optional<Merchant> merchantInText(UUID householdId, String bankText) {
        return catalog.merchantInText(householdId, bankText).map(ModuleReviewSources::merchant);
    }

    @Override
    public Optional<Merchant> merchant(UUID householdId, UUID merchantId) {
        return catalog.merchant(householdId, merchantId).map(ModuleReviewSources::merchant);
    }

    @Override
    public boolean categoryFits(UUID householdId, UUID categoryId, boolean income) {
        return catalog.category(householdId, categoryId)
                .map(c -> c.kind() == Kind.TRANSFER || c.kind() == (income ? Kind.INCOME : Kind.EXPENSE))
                .orElse(false);
    }

    @Override
    public List<UUID> matchingEntries(AccessScope viewer, UUID accountId, boolean income, BigDecimal amount,
            LocalDate around, int days) {
        return queries.matching(viewer, accountId, income, amount, around, days).stream().map(EntryMatch::id).toList();
    }

    @Override
    public UUID record(AccessScope scope, NewEntry entry) {
        try {
            return recorder.record(scope, new TransactionRecorder.NewEntry(entry.accountId(), entry.income(),
                    entry.amount(), entry.description(), entry.merchantId(), entry.categoryId(), entry.date(),
                    entry.tags()));
        } catch (EntryRejectedException e) {
            throw new Rejected(e.getMessage());
        }
    }

    private static Merchant merchant(MerchantRef m) {
        return new Merchant(m.id(), m.name(), m.categoryId(), m.tags());
    }
}
