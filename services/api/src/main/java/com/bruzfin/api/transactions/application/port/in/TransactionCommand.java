package com.bruzfin.api.transactions.application.port.in;

import com.bruzfin.api.transactions.domain.Direction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Lançamento como chegou da tela; as tags ainda como o usuário digitou. */
public record TransactionCommand(UUID accountId, Direction direction, BigDecimal amount, String description,
        UUID merchantId, UUID categoryId, LocalDate date, List<String> tags) {

    @Override
    public String toString() {
        return "TransactionCommand[direction=" + direction + ", date=" + date + "]";
    }
}
