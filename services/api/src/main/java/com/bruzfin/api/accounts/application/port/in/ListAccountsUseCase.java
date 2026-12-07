package com.bruzfin.api.accounts.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Contas e cartões que o usuário vê, na ordem em que foram criados. */
@PrimaryPort
public interface ListAccountsUseCase {

    List<AccountView> list(AccessScope scope);
}
