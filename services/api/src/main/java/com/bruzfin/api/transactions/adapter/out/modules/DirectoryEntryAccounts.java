package com.bruzfin.api.transactions.adapter.out.modules;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.application.port.out.EntryAccounts;
import com.bruzfin.api.transactions.domain.EntryVisibility;
import com.bruzfin.api.transactions.domain.TransactionEntry.AccountRef;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;

/** Contas pela API pública do módulo de contas. */
@SecondaryAdapter
public final class DirectoryEntryAccounts implements EntryAccounts {

    private final AccountDirectory accounts;

    public DirectoryEntryAccounts(AccountDirectory accounts) {
        this.accounts = Objects.requireNonNull(accounts, "accounts");
    }

    @Override
    public Optional<AccountRef> find(AccessScope viewer, UUID accountId) {
        return accounts.find(viewer, accountId).map(a -> new AccountRef(a.id(),
                EntryVisibility.valueOf(a.visibility().name()), a.ownerId()));
    }
}
