package com.bruzfin.api.transactions.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Lançar, corrigir, excluir e listar compras e entradas. */
@PrimaryPort
public interface TransactionUseCases {

    /** Do mais recente para o mais antigo. */
    List<TransactionView> list(AccessScope scope, TransactionFilter filter);

    TransactionView get(AccessScope scope, UUID id);

    TransactionView create(AccessScope scope, TransactionCommand command);

    TransactionView update(AccessScope scope, UUID id, TransactionCommand command);

    void delete(AccessScope scope, UUID id);
}
