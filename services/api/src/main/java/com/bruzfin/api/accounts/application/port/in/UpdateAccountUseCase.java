package com.bruzfin.api.accounts.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Altera a conta ou o cartão. */
@PrimaryPort
public interface UpdateAccountUseCase {

    AccountView update(AccessScope scope, UUID accountId, AccountCommand command);
}
