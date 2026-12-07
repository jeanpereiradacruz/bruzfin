package com.bruzfin.api.transactions.application.port.in;

import com.bruzfin.api.transactions.domain.Direction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Lançamento como o usuário o vê. */
public record TransactionView(UUID id, UUID accountId, Direction direction, BigDecimal amount, String description,
        UUID merchantId, UUID categoryId, LocalDate date, List<String> tags, boolean createdByMe) {

    @Override
    public String toString() {
        return "TransactionView[id=" + id + ", direction=" + direction + "]";
    }
}
