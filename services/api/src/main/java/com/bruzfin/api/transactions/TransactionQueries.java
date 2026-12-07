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

    /** O mínimo para somar: direção, valor, categoria, quem lançou e a data. */
    record EntryAmount(UUID id, boolean income, BigDecimal amount, UUID categoryId, UUID createdBy, LocalDate date) {

        @Override
        public String toString() {
            return "EntryAmount[id=" + id + "]";
        }
    }
}
