package com.bruzfin.api.transactions;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Lançar a partir de outro módulo (a fila "Para revisar"), com as mesmas regras da tela de lançamento. Roda na
 * transação de quem chama.
 */
public interface TransactionRecorder {

    /**
     * Grava o lançamento e devolve o id.
     *
     * @throws EntryRejectedException se a conta, a categoria ou o estabelecimento não servem
     */
    UUID record(AccessScope scope, NewEntry entry);

    /** Lançamento novo. {@code income} = entrada; tags já como o usuário digitou. */
    record NewEntry(UUID accountId, boolean income, BigDecimal amount, String description, UUID merchantId,
            UUID categoryId, LocalDate date, List<String> tags) {

        public NewEntry {
            tags = tags == null ? List.of() : List.copyOf(tags);
        }

        @Override
        public String toString() {
            return "NewEntry[income=" + income + ", date=" + date + "]";
        }
    }

    /** O lançamento foi recusado; {@code reason} diz por quê, sem dados do lançamento. */
    final class EntryRejectedException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        /** Por que o lançamento não entrou. */
        public enum Reason {
            ACCOUNT_NOT_FOUND, CATEGORY_NOT_FOUND, CATEGORY_DOES_NOT_MATCH, MERCHANT_NOT_FOUND, INVALID, TOO_MANY_TAGS
        }

        private final Reason reason;

        public EntryRejectedException(Reason reason, String message) {
            super(message);
            this.reason = reason;
        }

        public Reason reason() {
            return reason;
        }
    }
}
