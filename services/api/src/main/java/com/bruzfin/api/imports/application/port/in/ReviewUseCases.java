package com.bruzfin.api.imports.application.port.in;

import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Fila "Para revisar": nada vira lançamento sem confirmação. */
@PrimaryPort
public interface ReviewUseCases {

    int MAX_ITEMS = 2_000;

    /** Itens pendentes que o usuário vê (contas compartilhadas e as dele), do mais recente ao mais antigo. */
    List<ReviewItem> pending(AccessScope scope);

    /** Põe compras na fila, com sugestão e aviso de duplicidade. Repetidas (mesmo {@code sourceKey}) ficam de fora. */
    AddResult add(AccessScope scope, ReviewOrigin origin, List<IncomingItem> items);

    /** Vira lançamento com as correções (ou a sugestão); devolve o id do lançamento. */
    UUID confirm(AccessScope scope, UUID id, ConfirmCommand command);

    /** Adiciona vários com a sugestão; os sem categoria, os duplicados e os recusados ficam na fila. */
    BulkResult confirmAll(AccessScope scope, List<UUID> ids);

    void ignore(AccessScope scope, UUID id);

    /** Os itens criados e quantos já estavam na fila (mesma origem). */
    record AddResult(List<ReviewItem> created, int repeated) {

        public AddResult {
            created = List.copyOf(created);
        }
    }

    /** Quais viraram lançamento e quais continuam na fila. */
    record BulkResult(List<UUID> confirmed, List<UUID> skipped) {

        public BulkResult {
            confirmed = List.copyOf(confirmed);
            skipped = List.copyOf(skipped);
        }
    }
}
