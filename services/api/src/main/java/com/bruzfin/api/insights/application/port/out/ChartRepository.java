package com.bruzfin.api.insights.application.port.out;

import com.bruzfin.api.insights.domain.Chart;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Gráficos guardados, sempre do usuário de {@code owner} (a RLS também garante). */
@SecondaryPort
public interface ChartRepository {

    List<Chart> all(AccessScope owner);

    Optional<Chart> find(AccessScope owner, UUID id);

    void insert(AccessScope owner, Chart chart, Instant now);

    void update(AccessScope owner, Chart chart, Instant now);

    void delete(AccessScope owner, UUID id);

    void reposition(AccessScope owner, Map<UUID, Integer> positions);

    /** Marca que os gráficos padrão já foram criados; {@code false} se já estava marcado. */
    boolean markSeeded(AccessScope owner, Instant now);
}
