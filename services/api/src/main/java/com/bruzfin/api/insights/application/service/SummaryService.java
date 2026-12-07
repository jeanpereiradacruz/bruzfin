package com.bruzfin.api.insights.application.service;

import com.bruzfin.api.insights.application.port.in.SummaryUseCase;
import com.bruzfin.api.insights.application.port.out.SummarySources;
import com.bruzfin.api.insights.domain.InsightsException;
import com.bruzfin.api.insights.domain.InsightsException.Reason;
import com.bruzfin.api.insights.domain.MonthSummary;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.time.YearMonth;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/** Lê lançamentos e categorias na mesma transação (com a RLS do usuário) e soma no domínio. */
public final class SummaryService implements SummaryUseCase {

    private final SummarySources sources;
    private final TransactionOperations transactions;

    public SummaryService(SummarySources sources, TransactionOperations transactions) {
        this.sources = Objects.requireNonNull(sources, "sources");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    @Override
    public MonthSummary summary(AccessScope scope, YearMonth month, SummaryScope filter) {
        Objects.requireNonNull(scope, "scope");
        UUID household = scope.household().orElseThrow(() -> new InsightsException(Reason.HOUSEHOLD_NOT_READY));
        if (month == null) {
            throw new InsightsException(Reason.INVALID_MONTH);
        }
        SummaryScope effective = filter == null ? SummaryScope.HOUSEHOLD : filter;
        return transactions.execute(status -> MonthSummary.of(month, effective, scope.userId(),
                sources.movements(scope, month), sources.categories(household)));
    }
}
