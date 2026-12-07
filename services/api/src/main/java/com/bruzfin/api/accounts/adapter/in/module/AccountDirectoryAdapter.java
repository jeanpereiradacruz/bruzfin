package com.bruzfin.api.accounts.adapter.in.module;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.accounts.application.port.out.AccountRepository;
import com.bruzfin.api.accounts.domain.Account;
import com.bruzfin.api.accounts.domain.AccountId;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;

/** As contas visíveis para quem pergunta, sem os valores. */
@PrimaryAdapter
public final class AccountDirectoryAdapter implements AccountDirectory {

    private final AccountRepository accounts;

    public AccountDirectoryAdapter(AccountRepository accounts) {
        this.accounts = Objects.requireNonNull(accounts, "accounts");
    }

    @Override
    public Optional<AccountRef> find(AccessScope viewer, UUID accountId) {
        if (accountId == null || viewer.household().isEmpty()) {
            return Optional.empty();
        }
        return accounts.find(viewer, new AccountId(accountId)).map(AccountDirectoryAdapter::ref);
    }

    @Override
    public List<AccountRef> visible(AccessScope viewer) {
        if (viewer.household().isEmpty()) {
            return List.of();
        }
        return accounts.visible(viewer).stream().map(AccountDirectoryAdapter::ref).toList();
    }

    private static AccountRef ref(Account a) {
        return new AccountRef(a.id().value(), a.name().value(), a.type().isCard(),
                AccountRef.Visibility.valueOf(a.visibility().name()), a.ownerId());
    }
}
