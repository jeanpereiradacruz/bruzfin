package com.bruzfin.api.transactions.adapter.in.module;

import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.TransactionRecorder;
import com.bruzfin.api.transactions.TransactionRecorder.EntryRejectedException.Reason;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.port.in.TransactionUseCases;
import com.bruzfin.api.transactions.domain.Direction;
import com.bruzfin.api.transactions.domain.TransactionException;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;

/** Lançar a partir da fila "Para revisar", pelo mesmo caso de uso da tela (mesmas regras e mensagens). */
@PrimaryAdapter
public final class EntryRecorderAdapter implements TransactionRecorder {

    private final TransactionUseCases transactions;

    public EntryRecorderAdapter(TransactionUseCases transactions) {
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    @Override
    public UUID record(AccessScope scope, NewEntry entry) {
        try {
            return transactions.create(scope, new TransactionCommand(entry.accountId(),
                    entry.income() ? Direction.IN : Direction.OUT, entry.amount(), entry.description(),
                    entry.merchantId(), entry.categoryId(), entry.date(), entry.tags())).id();
        } catch (TransactionException e) {
            throw new EntryRejectedException(reason(e.reason()), e.reason().message());
        }
    }

    private static Reason reason(TransactionException.Reason reason) {
        return switch (reason) {
            case ACCOUNT_NOT_FOUND, HOUSEHOLD_NOT_READY -> Reason.ACCOUNT_NOT_FOUND;
            case CATEGORY_NOT_FOUND -> Reason.CATEGORY_NOT_FOUND;
            case CATEGORY_DOES_NOT_MATCH -> Reason.CATEGORY_DOES_NOT_MATCH;
            case MERCHANT_NOT_FOUND -> Reason.MERCHANT_NOT_FOUND;
            case TOO_MANY_TAGS, TOO_MANY_HOUSEHOLD_TAGS -> Reason.TOO_MANY_TAGS;
            case NOT_FOUND, INVALID_AMOUNT, INVALID_DESCRIPTION, INVALID_DATE, INVALID_TAG, INVALID_MONTH ->
                Reason.INVALID;
        };
    }
}
