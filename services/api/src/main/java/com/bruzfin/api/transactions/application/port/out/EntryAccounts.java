package com.bruzfin.api.transactions.application.port.out;

import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.domain.TransactionEntry.AccountRef;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Contas que o usuário vê (módulo de contas). */
@SecondaryPort
public interface EntryAccounts {

    Optional<AccountRef> find(AccessScope viewer, UUID accountId);
}
