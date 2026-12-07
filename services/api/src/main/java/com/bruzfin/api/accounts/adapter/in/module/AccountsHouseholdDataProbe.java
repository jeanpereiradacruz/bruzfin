package com.bruzfin.api.accounts.adapter.in.module;

import com.bruzfin.api.accounts.application.port.out.AccountRepository;
import com.bruzfin.api.household.HouseholdDataProbe;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;

/** Responde ao módulo do lar se o lar tem contas: com contas, o lar automático não é descartado num convite. */
@PrimaryAdapter
public final class AccountsHouseholdDataProbe implements HouseholdDataProbe {

    private final AccountRepository accounts;

    public AccountsHouseholdDataProbe(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean hasData(UUID householdId) {
        return accounts.any(householdId);
    }
}
