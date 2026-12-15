package com.bruzfin.api.imports.application.port.out;

import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.Suggestion;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Itens da fila, sempre com a regra de visibilidade de quem pergunta (a RLS também garante). */
@SecondaryPort
public interface ReviewRepository {

    int PENDING_LIMIT = 500;

    List<ReviewItem> pending(AccessScope viewer);

    Optional<ReviewItem> find(AccessScope viewer, UUID id);

    /**
     * Grava o item herdando a visibilidade e o dono da conta. {@code false} se o lar já tem um item com a mesma
     * origem e {@code fingerprint} (mesmo que escondido pela RLS).
     */
    boolean insert(AccessScope viewer, ReviewItem item, boolean sharedAccount, UUID accountOwnerId);

    /** Dos lançamentos dados, os que já são "o original" de algum item da fila. */
    Set<UUID> claimedEntries(AccessScope viewer, Collection<UUID> entryIds);

    /**
     * Um item pendente de outra origem que parece a mesma compra e ainda não tem par: mesma conta, direção e valor,
     * até {@code days} dias de diferença; o de data mais próxima.
     */
    Optional<UUID> pendingTwin(AccessScope viewer, ReviewOrigin otherThan, UUID accountId, boolean income,
            BigDecimal amount, LocalDate around, int days);

    /** A última confirmação com o mesmo texto e a mesma direção: o que o usuário escolheu. */
    Optional<Suggestion> lastConfirmed(AccessScope viewer, String textKey, boolean income);

    void markConfirmed(AccessScope viewer, UUID id, Suggestion chosen, UUID transactionId, UUID decidedBy,
            Instant now);

    void markIgnored(AccessScope viewer, UUID id, UUID decidedBy, Instant now);
}
