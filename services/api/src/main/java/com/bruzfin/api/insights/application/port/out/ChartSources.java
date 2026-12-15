package com.bruzfin.api.insights.application.port.out;

import com.bruzfin.api.insights.domain.ChartFact;
import com.bruzfin.api.insights.domain.ChartLabels;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.time.YearMonth;
import java.util.List;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Lançamentos visíveis e os nomes para as legendas, vindos dos outros módulos. */
@SecondaryPort
public interface ChartSources {

    List<ChartFact> facts(AccessScope viewer, YearMonth first, YearMonth last);

    ChartLabels labels(AccessScope viewer);
}
