package com.bruzfin.api.imports.domain;

import com.bruzfin.api.imports.domain.ImportsException.Reason;
import com.bruzfin.api.shared.domain.UuidV7;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;

/**
 * Compra (ou entrada) esperando confirmação. Herda a visibilidade da conta de destino. {@code duplicateEntryId} /
 * {@code duplicateItemId}: o lançamento ou o item de outra origem que parece ser a mesma compra.
 */
@AggregateRoot
public record ReviewItem(UUID id, UUID accountId, ReviewOrigin origin, String fingerprint, boolean income,
        BigDecimal amount, LocalDate date, String bankText, ReviewStatus status, Suggestion suggestion,
        UUID duplicateEntryId, UUID duplicateItemId, UUID transactionId, UUID createdBy, Instant createdAt) {

    public static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");

    public ReviewItem {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(fingerprint, "fingerprint");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(suggestion, "suggestion");
        Objects.requireNonNull(createdBy, "createdBy");
        Objects.requireNonNull(createdAt, "createdAt");
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new ImportsException(Reason.INVALID_AMOUNT);
        }
        amount = amount.setScale(2);
        if (date == null || date.getYear() < 2000) {
            throw new ImportsException(Reason.INVALID_DATE);
        }
        bankText = BankText.clean(bankText);
    }

    /** Item novo na fila, conferindo a data contra hoje (até um ano à frente). */
    public static ReviewItem create(UUID accountId, ReviewOrigin origin, String fingerprint, boolean income,
            BigDecimal amount, LocalDate date, String bankText, Suggestion suggestion, UUID duplicateEntryId,
            UUID duplicateItemId, UUID createdBy, LocalDate today, Instant now) {
        if (date != null && date.isAfter(today.plusYears(1))) {
            throw new ImportsException(Reason.INVALID_DATE);
        }
        return new ReviewItem(UuidV7.next(), accountId, origin, fingerprint, income, amount, date, bankText,
                ReviewStatus.PENDING, suggestion, duplicateEntryId, duplicateItemId, null, createdBy, now);
    }

    public String textKey() {
        return BankText.key(bankText);
    }

    public boolean duplicate() {
        return duplicateEntryId != null || duplicateItemId != null;
    }

    /** Só itens ainda na fila podem ser confirmados ou ignorados. */
    public void requirePending() {
        if (status != ReviewStatus.PENDING) {
            throw new ImportsException(Reason.ALREADY_DECIDED);
        }
    }

    @Override
    public String toString() {
        return "ReviewItem[id=" + id + ", origin=" + origin + ", status=" + status + "]";
    }
}
