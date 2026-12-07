package com.bruzfin.api.accounts.domain;

import java.math.BigDecimal;
import java.util.Objects;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Condições do cartão: limite, dias de fechamento e de vencimento da fatura (1 a 31; em meses mais curtos
 * vale o último dia) e a conta que paga a fatura.
 */
@ValueObject
public record CardTerms(BigDecimal creditLimit, int closingDay, int dueDay, AccountId paymentAccountId) {

    public CardTerms {
        creditLimit = Amounts.of(creditLimit);
        if (creditLimit.signum() <= 0) {
            throw new AccountException(AccountException.Reason.INVALID_LIMIT);
        }
        if (!validDay(closingDay) || !validDay(dueDay)) {
            throw new AccountException(AccountException.Reason.INVALID_DAY);
        }
        Objects.requireNonNull(paymentAccountId, "paymentAccountId");
    }

    private static boolean validDay(int day) {
        return day >= 1 && day <= 31;
    }

    @Override
    public String toString() {
        return "CardTerms[****]";
    }
}
