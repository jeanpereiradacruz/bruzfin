package com.bruzfin.api.insights.application.service;

import com.bruzfin.api.insights.application.port.in.ChartCommand;
import com.bruzfin.api.insights.application.port.in.ChartUseCases;
import com.bruzfin.api.insights.application.port.out.ChartRepository;
import com.bruzfin.api.insights.application.port.out.ChartSources;
import com.bruzfin.api.insights.domain.Chart;
import com.bruzfin.api.insights.domain.ChartConfig;
import com.bruzfin.api.insights.domain.ChartResult;
import com.bruzfin.api.insights.domain.InsightsException;
import com.bruzfin.api.insights.domain.InsightsException.Reason;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/** Gráficos do usuário: cada operação numa transação com a RLS dele. O "mês atual" é o de São Paulo. */
public final class ChartService implements ChartUseCases {

    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final ChartRepository charts;
    private final ChartSources sources;
    private final TransactionOperations transactions;
    private final Clock clock;

    public ChartService(ChartRepository charts, ChartSources sources, TransactionOperations transactions,
            Clock clock) {
        this.charts = Objects.requireNonNull(charts, "charts");
        this.sources = Objects.requireNonNull(sources, "sources");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<Chart> list(AccessScope scope) {
        requireHousehold(scope);
        return transactions.execute(status -> {
            if (charts.markSeeded(scope, clock.instant())) {
                Chart.defaults().forEach(c -> charts.insert(scope, c, clock.instant()));
            }
            return charts.all(scope);
        });
    }

    @Override
    public Chart create(AccessScope scope, ChartCommand command) {
        requireHousehold(scope);
        return transactions.execute(status -> {
            // A primeira criação também conta como visita: os padrão não aparecem depois por cima.
            if (charts.markSeeded(scope, clock.instant())) {
                Chart.defaults().forEach(c -> charts.insert(scope, c, clock.instant()));
            }
            List<Chart> existing = charts.all(scope);
            if (existing.size() >= Chart.MAX_PER_USER) {
                throw new InsightsException(Reason.CHART_LIMIT_REACHED);
            }
            int position = existing.stream().mapToInt(Chart::position).max().orElse(-1) + 1;
            Chart chart = Chart.create(command.name(), command.config(), position);
            charts.insert(scope, chart, clock.instant());
            return chart;
        });
    }

    @Override
    public Chart update(AccessScope scope, UUID id, ChartCommand command) {
        requireHousehold(scope);
        return transactions.execute(status -> {
            Chart current = charts.find(scope, id).orElseThrow(() -> new InsightsException(Reason.CHART_NOT_FOUND));
            Chart edited = current.edit(command.name(), command.config());
            charts.update(scope, edited, clock.instant());
            return edited;
        });
    }

    @Override
    public void delete(AccessScope scope, UUID id) {
        requireHousehold(scope);
        transactions.executeWithoutResult(status -> {
            charts.find(scope, id).orElseThrow(() -> new InsightsException(Reason.CHART_NOT_FOUND));
            charts.delete(scope, id);
        });
    }

    @Override
    public List<Chart> reorder(AccessScope scope, List<UUID> ids) {
        requireHousehold(scope);
        return transactions.execute(status -> {
            List<Chart> existing = charts.all(scope);
            if (ids == null || ids.size() != existing.size() || new HashSet<>(ids).size() != ids.size()
                    || !existing.stream().map(Chart::id).allMatch(ids::contains)) {
                throw new InsightsException(Reason.INVALID_CHART_ORDER);
            }
            Map<UUID, Integer> positions = new HashMap<>();
            for (int i = 0; i < ids.size(); i++) {
                positions.put(ids.get(i), i);
            }
            charts.reposition(scope, positions);
            return charts.all(scope);
        });
    }

    @Override
    public ChartResult data(AccessScope scope, ChartConfig config, SummaryScope filter) {
        requireHousehold(scope);
        Objects.requireNonNull(config, "config");
        YearMonth current = YearMonth.now(clock.withZone(ZONE));
        List<YearMonth> months = config.months(current);
        SummaryScope effective = filter == null ? SummaryScope.HOUSEHOLD : filter;
        // Não é só leitura: o primeiro acesso do lar grava as categorias padrão.
        return transactions.execute(status -> ChartResult.of(config, current, effective, scope.userId(),
                sources.facts(scope, months.getFirst(), months.getLast()), sources.labels(scope)));
    }

    private static void requireHousehold(AccessScope scope) {
        Objects.requireNonNull(scope, "scope");
        scope.household().orElseThrow(() -> new InsightsException(Reason.HOUSEHOLD_NOT_READY));
    }
}
