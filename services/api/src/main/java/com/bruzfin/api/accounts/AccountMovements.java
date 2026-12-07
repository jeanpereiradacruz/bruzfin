package com.bruzfin.api.accounts;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Implementado pelo módulo de lançamentos: quanto entrou menos quanto saiu de cada conta. O saldo atual da conta é
 * o saldo informado mais esse valor. Roda na transação de quem chama; quem vê a conta vê todos os lançamentos dela.
 */
public interface AccountMovements {

    /** Entradas menos saídas por conta; contas sem lançamentos podem ficar fora do mapa. */
    Map<UUID, BigDecimal> net(UUID householdId, Collection<UUID> accountIds);
}
