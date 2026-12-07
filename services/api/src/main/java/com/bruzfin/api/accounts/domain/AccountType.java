package com.bruzfin.api.accounts.domain;

public enum AccountType {
    CHECKING,
    SAVINGS,
    CASH,
    CREDIT_CARD;

    public boolean isCard() {
        return this == CREDIT_CARD;
    }
}
