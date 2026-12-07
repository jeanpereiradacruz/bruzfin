package com.bruzfin.api.accounts.domain;

import java.math.BigDecimal;
import java.util.Objects;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * O que o usuário preencheu no formulário, já validado. Conta (corrente, poupança, dinheiro) tem saldo atual;
 * cartão tem as {@link CardTerms}.
 */
@ValueObject
public record AccountDraft(AccountType type, AccountName name, Visibility visibility, boolean includeInTotal,
        BigDecimal balance, CardTerms card) {

    public AccountDraft {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(visibility, "visibility");
        if (type.isCard()) {
            if (card == null) {
                throw new AccountException(AccountException.Reason.CARD_TERMS_REQUIRED);
            }
            balance = null;
        } else {
            if (balance == null) {
                throw new AccountException(AccountException.Reason.BALANCE_REQUIRED);
            }
            balance = Amounts.of(balance);
            card = null;
        }
    }

    @Override
    public String toString() {
        return "AccountDraft[type=" + type + ", visibility=" + visibility + "]";
    }
}
