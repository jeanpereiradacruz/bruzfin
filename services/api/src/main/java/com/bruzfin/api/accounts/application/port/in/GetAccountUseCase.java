package com.bruzfin.api.accounts.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Uma conta ou cartão visível para o usuário. */
@PrimaryPort
public interface GetAccountUseCase {

    AccountView get(AccessScope scope, UUID accountId);
}
