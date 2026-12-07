package com.bruzfin.api.accounts.application.port.in;

import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Campos do formulário de conta ou cartão. Conta usa {@code currentBalance}; cartão usa limite, dias e
 * a conta que paga a fatura. Os campos do outro tipo são ignorados.
 */
public record AccountCommand(AccountType type, String name, Visibility visibility, boolean includeInTotal,
        BigDecimal currentBalance, BigDecimal creditLimit, Integer closingDay, Integer dueDay,
        UUID paymentAccountId) {

    @Override
    public String toString() {
        return "AccountCommand[type=" + type + ", visibility=" + visibility + "]";
    }
}
