package com.bruzfin.api.transactions.domain;

import com.bruzfin.api.shared.domain.UuidV7;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/**
 * Lançamento numa conta ou cartão. {@code visibility} e {@code accountOwnerId} são os da conta (quem vê a conta vê
 * os lançamentos dela); {@code createdBy} é quem lançou.
 */
@AggregateRoot
public record TransactionEntry(@Identity UUID id, UUID householdId, UUID accountId, EntryVisibility visibility,
        UUID accountOwnerId, UUID createdBy, EntryDetails details, Instant createdAt, Instant updatedAt) {

    public TransactionEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(householdId, "householdId");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(visibility, "visibility");
        Objects.requireNonNull(accountOwnerId, "accountOwnerId");
        Objects.requireNonNull(createdBy, "createdBy");
        Objects.requireNonNull(details, "details");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    public static TransactionEntry create(UUID householdId, AccountRef account, UUID createdBy, EntryDetails details,
            Instant now) {
        return new TransactionEntry(UuidV7.next(), householdId, account.id(), account.visibility(), account.ownerId(),
                createdBy, details, now, now);
    }

    /** Qualquer pessoa que vê o lançamento pode corrigi-lo, inclusive trocando a conta. Quem lançou não muda. */
    public TransactionEntry edit(AccountRef account, EntryDetails newDetails, Instant now) {
        return new TransactionEntry(id, householdId, account.id(), account.visibility(), account.ownerId(), createdBy,
                newDetails, createdAt, now);
    }

    /** A conta do lançamento como o domínio precisa dela. */
    public record AccountRef(UUID id, EntryVisibility visibility, UUID ownerId) {
    }

    @Override
    public String toString() {
        return "TransactionEntry[id=" + id + ", " + details + "]";
    }
}
