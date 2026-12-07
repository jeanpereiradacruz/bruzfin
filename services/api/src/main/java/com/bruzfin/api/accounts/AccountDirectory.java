package com.bruzfin.api.accounts;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Contas e cartões vistos pelos outros módulos, com a regra de visibilidade de quem pergunta. Roda na transação de
 * quem chama.
 */
public interface AccountDirectory {

    Optional<AccountRef> find(AccessScope viewer, UUID accountId);

    List<AccountRef> visible(AccessScope viewer);

    /** O que os lançamentos herdam da conta: visibilidade e dono. */
    record AccountRef(UUID id, String name, boolean card, Visibility visibility, UUID ownerId) {

        public enum Visibility {
            SHARED, PRIVATE
        }

        @Override
        public String toString() {
            return "AccountRef[id=" + id + ", visibility=" + visibility + "]";
        }
    }
}
