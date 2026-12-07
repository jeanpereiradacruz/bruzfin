package com.bruzfin.api.accounts.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Exclui a conta ou o cartão. */
@PrimaryPort
public interface DeleteAccountUseCase {

    void delete(AccessScope scope, UUID accountId);
}
