package com.bruzfin.api.accounts.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/**
 * Conta ou cartão de um lar. {@code openingBalance} é o saldo informado pelo usuário; os lançamentos
 * (fase 6) vão ajustá-lo a partir daí.
 */
@AggregateRoot
public record Account(@Identity AccountId id, UUID householdId, UUID ownerId, AccountType type, AccountName name,
        Visibility visibility, boolean includeInTotal, BigDecimal openingBalance, CardTerms card,
        Instant createdAt, Instant updatedAt) {

    public Account {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(householdId, "householdId");
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(visibility, "visibility");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (type.isCard() != (card != null) || type.isCard() == (openingBalance != null)) {
            throw new IllegalArgumentException("Campos não combinam com o tipo da conta");
        }
    }

    public static Account create(AccountDraft draft, UUID householdId, UUID ownerId, Instant now) {
        return new Account(AccountId.newId(), householdId, ownerId, draft.type(), draft.name(), draft.visibility(),
                draft.includeInTotal(), draft.balance(), draft.card(), now, now);
    }

    /**
     * Aplica a edição feita por {@code actorId}. Conta não vira cartão (nem o contrário) e só o dono
     * troca a visibilidade.
     */
    public Account edit(AccountDraft draft, UUID actorId, Instant now) {
        if (draft.type().isCard() != type.isCard()) {
            throw new AccountException(AccountException.Reason.TYPE_CHANGE_NOT_ALLOWED);
        }
        if (draft.visibility() != visibility && !ownedBy(actorId)) {
            throw new AccountException(AccountException.Reason.VISIBILITY_OWNER_ONLY);
        }
        if (draft.card() != null && draft.card().paymentAccountId().equals(id)) {
            throw new AccountException(AccountException.Reason.INVALID_PAYMENT_ACCOUNT);
        }
        return new Account(id, householdId, ownerId, draft.type(), draft.name(), draft.visibility(),
                draft.includeInTotal(), draft.balance(), draft.card(), createdAt, now);
    }

    public boolean ownedBy(UUID userId) {
        return ownerId.equals(userId);
    }

    /** Saldo atual. Por enquanto o informado; com os lançamentos, o informado mais as entradas e saídas. */
    public BigDecimal currentBalance() {
        return openingBalance;
    }

    /**
     * Pode pagar a fatura de {@code card}: é conta (não cartão) e todo mundo que vê o cartão também a vê.
     */
    public void checkCanPay(Visibility cardVisibility, UUID cardOwnerId) {
        if (type.isCard()) {
            throw new AccountException(AccountException.Reason.INVALID_PAYMENT_ACCOUNT);
        }
        boolean visibleToCardViewers = visibility == Visibility.SHARED
                || (cardVisibility == Visibility.PRIVATE && ownerId.equals(cardOwnerId));
        if (!visibleToCardViewers) {
            throw new AccountException(AccountException.Reason.PAYMENT_ACCOUNT_NOT_SHARED);
        }
    }

    @Override
    public String toString() {
        return "Account[id=" + id.value() + ", type=" + type + ", visibility=" + visibility + "]";
    }
}
