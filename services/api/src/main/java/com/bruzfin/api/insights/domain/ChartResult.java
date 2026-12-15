package com.bruzfin.api.insights.domain;

import com.bruzfin.api.insights.domain.ChartLabels.Category;
import com.bruzfin.api.insights.domain.ChartSeries.Kind;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/** Números de um gráfico: os meses e as séries. Agrupado, mostra os 5 maiores grupos e junta o resto em "Outros". */
public record ChartResult(List<YearMonth> months, List<ChartSeries> series) {

    public static final int MAX_GROUPS = 5;

    public ChartResult {
        months = List.copyOf(months);
        series = List.copyOf(series);
    }

    public static ChartResult of(ChartConfig config, YearMonth current, SummaryScope scope, UUID userId,
            List<ChartFact> facts, ChartLabels labels) {
        Objects.requireNonNull(config, "config");
        List<YearMonth> months = config.months(current);
        Map<YearMonth, Integer> index = new LinkedHashMap<>();
        months.forEach(m -> index.put(m, index.size()));

        Predicate<ChartFact> counted = f -> index.containsKey(f.month())
                && !isTransfer(labels, f.categoryId())
                && (scope != SummaryScope.MINE || f.createdBy().equals(userId));
        List<ChartFact> kept = facts.stream().filter(counted).toList();

        List<ChartSeries> series = switch (config.data()) {
            case IN_OUT -> List.of(
                    total("in", "Entradas", Kind.INCOME, kept, true, index),
                    total("out", "Saídas", Kind.EXPENSE, kept, false, index));
            case BALANCE -> List.of(balance(kept, index));
            case IN, OUT -> {
                boolean income = config.data() == ChartData.IN;
                yield config.groupBy() == ChartGrouping.NONE
                        ? List.of(income ? total("in", "Entradas", Kind.INCOME, kept, true, index)
                                : total("out", "Saídas", Kind.EXPENSE, kept, false, index))
                        : groups(config.groupBy(), kept.stream().filter(f -> f.income() == income).toList(),
                                labels, index);
            }
        };
        return new ChartResult(months, series);
    }

    private static boolean isTransfer(ChartLabels labels, UUID categoryId) {
        Category category = labels.categories().get(categoryId);
        return category != null && category.transfer();
    }

    private static ChartSeries total(String key, String label, Kind kind, List<ChartFact> facts, boolean income,
            Map<YearMonth, Integer> index) {
        BigDecimal[] values = zeros(index.size());
        facts.stream().filter(f -> f.income() == income)
                .forEach(f -> values[index.get(f.month())] = values[index.get(f.month())].add(f.amount()));
        return series(key, label, kind, values);
    }

    private static ChartSeries balance(List<ChartFact> facts, Map<YearMonth, Integer> index) {
        BigDecimal[] values = zeros(index.size());
        for (ChartFact f : facts) {
            int i = index.get(f.month());
            values[i] = f.income() ? values[i].add(f.amount()) : values[i].subtract(f.amount());
        }
        return series("balance", "Saldo", Kind.BALANCE, values);
    }

    private static List<ChartSeries> groups(ChartGrouping grouping, List<ChartFact> facts, ChartLabels labels,
            Map<YearMonth, Integer> index) {
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, BigDecimal[]> sums = new LinkedHashMap<>();
        for (ChartFact f : facts) {
            for (Group g : groupsOf(grouping, f, labels)) {
                names.putIfAbsent(g.key(), g.label());
                BigDecimal[] values = sums.computeIfAbsent(g.key(), k -> zeros(index.size()));
                int i = index.get(f.month());
                values[i] = values[i].add(f.amount());
            }
        }
        List<ChartSeries> all = sums.entrySet().stream()
                .map(e -> series(e.getKey(), names.get(e.getKey()), Kind.GROUP, e.getValue()))
                .sorted(Comparator.comparing(ChartSeries::total).reversed().thenComparing(ChartSeries::label))
                .toList();
        if (all.size() <= MAX_GROUPS) {
            return all;
        }
        List<ChartSeries> top = new ArrayList<>(all.subList(0, MAX_GROUPS));
        BigDecimal[] rest = zeros(index.size());
        for (ChartSeries s : all.subList(MAX_GROUPS, all.size())) {
            for (int i = 0; i < rest.length; i++) {
                rest[i] = rest[i].add(s.values().get(i));
            }
        }
        top.add(series("others", "Outros", Kind.GROUP, rest));
        return top;
    }

    private record Group(String key, String label) {
    }

    private static List<Group> groupsOf(ChartGrouping grouping, ChartFact f, ChartLabels labels) {
        return switch (grouping) {
            case CATEGORY -> {
                Category c = labels.categories().get(f.categoryId());
                yield List.of(new Group(f.categoryId().toString(), c == null ? "Categoria" : c.name()));
            }
            case MERCHANT -> f.merchantId() == null
                    ? List.of(new Group("none", "Sem estabelecimento"))
                    : List.of(new Group(f.merchantId().toString(),
                            labels.merchants().getOrDefault(f.merchantId(), "Estabelecimento")));
            case ACCOUNT -> List.of(new Group(f.accountId().toString(),
                    labels.accounts().getOrDefault(f.accountId(), "Conta")));
            case TAG -> f.tags().isEmpty()
                    ? List.of(new Group("none", "Sem tag"))
                    : f.tags().stream().distinct().map(t -> new Group("tag:" + t, "#" + t)).toList();
            case NONE -> throw new IllegalStateException("sem agrupamento");
        };
    }

    private static BigDecimal[] zeros(int size) {
        BigDecimal[] values = new BigDecimal[size];
        Arrays.fill(values, BigDecimal.ZERO.setScale(2));
        return values;
    }

    private static ChartSeries series(String key, String label, Kind kind, BigDecimal[] values) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (BigDecimal v : values) {
            total = total.add(v);
        }
        return new ChartSeries(key, label, kind, List.of(values), total);
    }
}
