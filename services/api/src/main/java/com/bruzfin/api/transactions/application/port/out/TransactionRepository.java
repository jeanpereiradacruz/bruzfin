package com.bruzfin.api.transactions.application.port.out;

import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.TransactionQueries.EntryAmount;
import com.bruzfin.api.transactions.TransactionQueries.EntryFacts;
import com.bruzfin.api.transactions.TransactionQueries.EntryMatch;
import com.bruzfin.api.transactions.application.port.in.TransactionFilter;
import com.bruzfin.api.transactions.domain.Direction;
import com.bruzfin.api.transactions.domain.TransactionEntry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Lançamentos. As consultas aplicam a regra de visibilidade de {@code viewer}, e a Row-Level Security aplica a mesma
 * regra no banco.
 */
@SecondaryPort
public interface TransactionRepository {

    int MAX_PER_PAGE = 2000;

    /** Do mais recente para o mais antigo, no máximo {@link #MAX_PER_PAGE}. */
    List<TransactionEntry> list(AccessScope viewer, TransactionFilter filter);

    Optional<TransactionEntry> find(AccessScope viewer, UUID id);

    /** Valores de todos os lançamentos visíveis do mês, sem limite (para somar). */
    List<EntryAmount> amounts(AccessScope viewer, YearMonth month);

    List<EntryFacts> facts(AccessScope viewer, LocalDate from, LocalDate toExclusive);

    /** Visíveis na conta, mesma direção e valor, com data a até {@code days} dias de {@code around}. */
    List<EntryMatch> matching(AccessScope viewer, UUID accountId, Direction direction, BigDecimal amount,
            LocalDate around, int days);

    /** @param tagIds id de cada tag do lançamento, pelo nome */
    void insert(TransactionEntry entry, Map<String, UUID> tagIds);

    void update(TransactionEntry entry, Map<String, UUID> tagIds);

    void delete(UUID householdId, UUID id);

    /** Entradas menos saídas por conta, entre os lançamentos visíveis. */
    Map<UUID, BigDecimal> net(UUID householdId, Collection<UUID> accountIds);

    /** Todos os lançamentos da categoria no lar, inclusive de contas privadas de outros membros. */
    long countInCategory(UUID householdId, UUID categoryId);

    /** Move todos os lançamentos da categoria no lar, inclusive de contas privadas de outros membros. */
    void moveCategory(UUID householdId, UUID from, UUID to);

    boolean any(UUID householdId);
}
