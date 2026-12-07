package com.bruzfin.api.accounts.application.port.out;

import com.bruzfin.api.accounts.domain.Account;
import com.bruzfin.api.accounts.domain.AccountId;
import java.util.List;
import java.util.Optional;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Contas e cartões. As consultas aplicam a regra de visibilidade do {@code viewer} (lar dele e
 * compartilhadas ou dele), e a Row-Level Security aplica a mesma regra no banco.
 */
@SecondaryPort
public interface AccountRepository {

    /** Visíveis, na ordem de criação. */
    List<Account> visible(AccessScope viewer);

    Optional<Account> find(AccessScope viewer, AccountId id);

    void insert(Account account);

    /**
     * @throws com.bruzfin.api.accounts.domain.AccountException PAYS_SOMEONE_ELSES_CARD se a conta ficaria
     *         invisível para quem vê um cartão pago por ela (inclusive cartões que o usuário não enxerga)
     */
    void update(Account account);

    /** @throws com.bruzfin.api.accounts.domain.AccountException PAYS_A_CARD se algum cartão é pago por ela */
    void delete(AccountId id);

    int countVisible(AccessScope viewer);

    /** Se o lar tem alguma conta visível no escopo da transação. */
    boolean any(UUID householdId);
}
