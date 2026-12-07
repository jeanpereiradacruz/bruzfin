package com.bruzfin.api.accounts.application.port.in;

import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import java.math.BigDecimal;
import java.util.UUID;

/** Conta ou cartão como o usuário a vê. Campos de cartão ficam nulos numa conta e vice-versa. */
public record AccountView(UUID id, AccountType type, String name, Visibility visibility, boolean ownedByMe,
        boolean includeInTotal, BigDecimal currentBalance, BigDecimal creditLimit, Integer closingDay,
        Integer dueDay, UUID paymentAccountId) {

    @Override
    public String toString() {
        return "AccountView[id=" + id + ", type=" + type + "]";
    }
}
