package com.bruzfin.api.transactions.domain;

import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * O que o usuário preencheu: direção, valor, descrição (estabelecimento ou origem), estabelecimento cadastrado
 * (opcional), categoria, data e tags já normalizadas. O valor é sempre positivo; a direção dá o sinal.
 */
@ValueObject
public record EntryDetails(Direction direction, BigDecimal amount, String description, UUID merchantId,
        UUID categoryId, LocalDate date, List<String> tags) {

    public static final int DESCRIPTION_MAX_LENGTH = 60;
    public static final int MAX_TAGS = 10;
    public static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);
    private static final BigDecimal LIMIT = new BigDecimal("1000000000000");

    public EntryDetails {
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(categoryId, "categoryId");
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2
                || amount.compareTo(LIMIT) >= 0) {
            throw new TransactionException(Reason.INVALID_AMOUNT);
        }
        amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        description = description == null ? "" : description.strip().replaceAll("\\s+", " ");
        if (description.isEmpty() || description.length() > DESCRIPTION_MAX_LENGTH) {
            throw new TransactionException(Reason.INVALID_DESCRIPTION);
        }
        if (date == null || date.isBefore(EARLIEST)) {
            throw new TransactionException(Reason.INVALID_DATE);
        }
        tags = tags == null ? List.of() : tags.stream().distinct().sorted().toList();
        if (tags.size() > MAX_TAGS) {
            throw new TransactionException(Reason.TOO_MANY_TAGS);
        }
    }

    /** Recusa datas muito à frente (provável erro de digitação). */
    public EntryDetails checkDate(LocalDate today) {
        if (date.isAfter(today.plusYears(1))) {
            throw new TransactionException(Reason.INVALID_DATE);
        }
        return this;
    }

    @Override
    public String toString() {
        return "EntryDetails[direction=" + direction + ", date=" + date + "]";
    }
}
