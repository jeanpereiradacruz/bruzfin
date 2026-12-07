package com.bruzfin.api.insights.application.port.in;

import com.bruzfin.api.insights.domain.MonthSummary;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.time.YearMonth;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Resumo do mês para a tela Início. */
@PrimaryPort
public interface SummaryUseCase {

    MonthSummary summary(AccessScope scope, YearMonth month, SummaryScope filter);
}
