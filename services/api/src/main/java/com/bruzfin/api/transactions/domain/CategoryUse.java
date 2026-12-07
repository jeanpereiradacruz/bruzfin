package com.bruzfin.api.transactions.domain;

import com.bruzfin.api.transactions.domain.TransactionException.Reason;

/** Tipo da categoria do lançamento: Saídas, Entradas ou "Não conta nos gastos" (transferência, fatura). */
public enum CategoryUse {
    EXPENSE, INCOME, TRANSFER;

    /** Saída só com Saídas ou transferência; entrada só com Entradas ou transferência. */
    public void check(Direction direction) {
        boolean ok = this == TRANSFER || (direction == Direction.OUT ? this == EXPENSE : this == INCOME);
        if (!ok) {
            throw new TransactionException(Reason.CATEGORY_DOES_NOT_MATCH);
        }
    }
}
