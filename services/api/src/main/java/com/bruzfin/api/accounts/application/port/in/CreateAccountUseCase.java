package com.bruzfin.api.accounts.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Cria a conta ou o cartão; o usuário vira o dono. */
@PrimaryPort
public interface CreateAccountUseCase {

    AccountView create(AccessScope scope, AccountCommand command);
}
