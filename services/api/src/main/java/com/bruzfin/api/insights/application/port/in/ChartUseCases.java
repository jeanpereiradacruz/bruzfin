package com.bruzfin.api.insights.application.port.in;

import com.bruzfin.api.insights.domain.Chart;
import com.bruzfin.api.insights.domain.ChartConfig;
import com.bruzfin.api.insights.domain.ChartResult;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Gráficos do usuário (aba Gráficos) e os números de cada um. */
@PrimaryPort
public interface ChartUseCases {

    /** Gráficos do usuário na ordem dele; na primeira vez, cria os dois padrão. */
    List<Chart> list(AccessScope scope);

    Chart create(AccessScope scope, ChartCommand command);

    Chart update(AccessScope scope, UUID id, ChartCommand command);

    void delete(AccessScope scope, UUID id);

    /** Nova ordem: todos os gráficos do usuário, cada um uma vez. */
    List<Chart> reorder(AccessScope scope, List<UUID> ids);

    /** Números de uma configuração (de um gráfico salvo ou da prévia do formulário). */
    ChartResult data(AccessScope scope, ChartConfig config, SummaryScope filter);
}
