package com.bruzfin.api.imports.application.port.out;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** O que a fila usa dos outros módulos: contas, cadastros e lançamentos. Roda na transação de quem chama. */
@SecondaryPort
public interface ReviewSources {

    /** A conta, se o usuário a vê: se é compartilhada e quem é o dono. */
    Optional<Account> account(AccessScope viewer, UUID accountId);

    /** Estabelecimento cadastrado que aparece no texto do banco. */
    Optional<Merchant> merchantInText(UUID householdId, String bankText);

    Optional<Merchant> merchant(UUID householdId, UUID merchantId);

    /** A categoria serve para a direção? (saída: Saídas; entrada: Entradas; "Não conta nos gastos": ambas). */
    boolean categoryFits(UUID householdId, UUID categoryId, boolean income);

    /** Lançamentos visíveis que podem ser a mesma compra, do mais próximo ao mais distante. */
    List<UUID> matchingEntries(AccessScope viewer, UUID accountId, boolean income, BigDecimal amount,
            LocalDate around, int days);

    /**
     * Grava o lançamento.
     *
     * @throws Rejected com a mensagem para o usuário, se a conta, a categoria ou o estabelecimento não servem
     */
    UUID record(AccessScope scope, NewEntry entry);

    /** {@code card}: cartão de crédito (no extrato dele, valor positivo costuma ser compra). */
    record Account(UUID id, boolean shared, UUID ownerId, boolean card) {
    }

    record Merchant(UUID id, String name, UUID categoryId, List<String> tags) {

        public Merchant {
            tags = List.copyOf(tags);
        }
    }

    record NewEntry(UUID accountId, boolean income, BigDecimal amount, String description, UUID merchantId,
            UUID categoryId, LocalDate date, List<String> tags) {

        @Override
        public String toString() {
            return "NewEntry[income=" + income + ", date=" + date + "]";
        }
    }

    /** Os lançamentos recusaram; a mensagem é segura para o usuário. */
    final class Rejected extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public Rejected(String message) {
            super(message);
        }
    }
}
