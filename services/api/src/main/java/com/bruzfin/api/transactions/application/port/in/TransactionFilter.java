package com.bruzfin.api.transactions.application.port.in;

import com.bruzfin.api.transactions.domain.Direction;
import java.time.YearMonth;
import java.util.UUID;

/** Lançamentos de um mês, opcionalmente de uma conta e de uma direção. */
public record TransactionFilter(YearMonth month, UUID accountId, Direction direction) {
}
