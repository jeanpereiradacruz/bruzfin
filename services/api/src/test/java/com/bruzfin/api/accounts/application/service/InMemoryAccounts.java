package com.bruzfin.api.accounts.application.service;

import com.bruzfin.api.accounts.application.port.out.AccountRepository;
import com.bruzfin.api.accounts.domain.Account;
import com.bruzfin.api.accounts.domain.AccountException;
import com.bruzfin.api.accounts.domain.AccountException.Reason;
import com.bruzfin.api.accounts.domain.AccountId;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Repositório em memória com a mesma regra de visibilidade e as mesmas recusas do banco. */
final class InMemoryAccounts implements AccountRepository {

    final Map<AccountId, Account> rows = new LinkedHashMap<>();

    private static boolean sees(AccessScope viewer, Account a) {
        return a.householdId().equals(viewer.householdId())
                && (a.visibility() == Visibility.SHARED || a.ownedBy(viewer.userId()));
    }

    @Override
    public List<Account> visible(AccessScope viewer) {
        return new ArrayList<>(rows.values().stream().filter(a -> sees(viewer, a)).toList());
    }

    @Override
    public Optional<Account> find(AccessScope viewer, AccountId id) {
        return Optional.ofNullable(rows.get(id)).filter(a -> sees(viewer, a));
    }

    @Override
    public void insert(Account account) {
        rows.put(account.id(), account);
    }

    @Override
    public void update(Account account) {
        boolean hidesFromCardViewers = account.visibility() == Visibility.PRIVATE && rows.values().stream()
                .filter(c -> c.card() != null && c.card().paymentAccountId().equals(account.id()))
                .anyMatch(c -> c.visibility() == Visibility.SHARED || !c.ownerId().equals(account.ownerId()));
        if (hidesFromCardViewers) {
            throw new AccountException(Reason.PAYS_SOMEONE_ELSES_CARD);
        }
        rows.put(account.id(), account);
    }

    @Override
    public void delete(AccountId id) {
        if (rows.values().stream().anyMatch(c -> c.card() != null && c.card().paymentAccountId().equals(id))) {
            throw new AccountException(Reason.PAYS_A_CARD);
        }
        rows.remove(id);
    }

    @Override
    public int countVisible(AccessScope viewer) {
        return visible(viewer).size();
    }

    @Override
    public boolean any(UUID householdId) {
        return rows.values().stream().anyMatch(a -> a.householdId().equals(householdId));
    }
}
