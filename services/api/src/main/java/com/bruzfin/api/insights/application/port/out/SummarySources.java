package com.bruzfin.api.insights.application.port.out;

import com.bruzfin.api.insights.domain.Movement;
import com.bruzfin.api.insights.domain.SpendingCategory;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** De onde vêm os números: lançamentos visíveis do mês e categorias do lar. */
@SecondaryPort
public interface SummarySources {

    List<Movement> movements(AccessScope viewer, YearMonth month);

    List<SpendingCategory> categories(UUID householdId);
}
