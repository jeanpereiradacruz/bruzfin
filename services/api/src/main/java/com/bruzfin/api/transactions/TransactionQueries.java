package com.bruzfin.api.transactions;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Lançamentos vistos pelos outros módulos (resumo, gráficos), com a regra de visibilidade de quem pergunta. */
public interface TransactionQueries {

    /** Todos os lançamentos do mês que {@code viewer} vê, sem limite de quantidade. */
    List<EntryAmount> month(AccessScope viewer, YearMonth month);

    /**
     * Lançamentos que {@code viewer} vê com data em [{@code from}, {@code toExclusive}), com o que os gráficos
     * agrupam (estabelecimento, conta e tags).
     */
    List<EntryFacts> between(AccessScope viewer, LocalDate from, LocalDate toExclusive);

    /**
     * Lançamentos que {@code viewer} vê numa conta, com a mesma direção e o mesmo valor, com data em
     * [{@code from}, {@code to}]: candidatos a duplicidade da importação. Do mais próximo de {@code around} ao mais
     * distante.
     */
    List<EntryMatch> matching(AccessScope viewer, UUID accountId, boolean income, BigDecimal amount, LocalDate around,
            int days);

    /** Candidato a duplicidade. */
    record EntryMatch(UUID id, LocalDate date) {
    }

    /** Lançamento para os gráficos; {@code shared} diz se veio de conta compartilhada. {@code merchantId} é nulo quando não veio de um estabelecimento cadastrado. */
    record EntryFacts(UUID id, boolean income, BigDecimal amount, UUID categoryId, UUID merchantId, UUID accountId,
            boolean shared, LocalDate date, List<String> tags) {

        public EntryFacts {
            tags = List.copyOf(tags);
        }

        @Override
        public String toString() {
            return "EntryFacts[id=" + id + "]";
        }
    }

    /** O mínimo para somar: direção, valor, categoria, se a conta é compartilhada e a data. */
    record EntryAmount(UUID id, boolean income, BigDecimal amount, UUID categoryId, boolean shared, LocalDate date) {

        @Override
        public String toString() {
            return "EntryAmount[id=" + id + "]";
        }
    }
}
