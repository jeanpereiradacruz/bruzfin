package com.bruzfin.api.transactions.adapter.in.module;

import com.bruzfin.api.accounts.AccountMovements;
import com.bruzfin.api.catalog.CategoryEntries;
import com.bruzfin.api.household.HouseholdDataProbe;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.TransactionQueries;
import com.bruzfin.api.transactions.application.port.out.TransactionRepository;
import com.bruzfin.api.transactions.domain.Direction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;

/**
 * O que os outros módulos perguntam aos lançamentos: saldo das contas, lançamentos por categoria, os do mês (resumo)
 * e se o lar tem dados.
 */
@PrimaryAdapter
public final class EntryModuleAdapters implements AccountMovements, CategoryEntries, HouseholdDataProbe,
        TransactionQueries {

    private final TransactionRepository entries;

    public EntryModuleAdapters(TransactionRepository entries) {
        this.entries = Objects.requireNonNull(entries, "entries");
    }

    @Override
    public Map<UUID, BigDecimal> net(UUID householdId, Collection<UUID> accountIds) {
        return entries.net(householdId, accountIds);
    }

    @Override
    public long count(UUID householdId, UUID categoryId) {
        return entries.countInCategory(householdId, categoryId);
    }

    @Override
    public void move(UUID householdId, UUID fromCategoryId, UUID toCategoryId) {
        entries.moveCategory(householdId, fromCategoryId, toCategoryId);
    }

    @Override
    public List<EntryAmount> month(AccessScope viewer, YearMonth month) {
        if (viewer.household().isEmpty()) {
            return List.of();
        }
        return entries.amounts(viewer, month);
    }

    @Override
    public List<EntryFacts> between(AccessScope viewer, LocalDate from, LocalDate toExclusive) {
        if (viewer.household().isEmpty() || !from.isBefore(toExclusive)) {
            return List.of();
        }
        return entries.facts(viewer, from, toExclusive);
    }

    @Override
    public List<EntryMatch> matching(AccessScope viewer, UUID accountId, boolean income, BigDecimal amount,
            LocalDate around, int days) {
        if (viewer.household().isEmpty()) {
            return List.of();
        }
        return entries.matching(viewer, accountId, income ? Direction.IN : Direction.OUT, amount, around, days);
    }

    @Override
    public boolean hasData(UUID householdId) {
        return entries.any(householdId);
    }
}
