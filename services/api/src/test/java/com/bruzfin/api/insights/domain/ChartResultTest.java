package com.bruzfin.api.insights.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.insights.domain.InsightsException.Reason;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Gráficos: configuração e cálculo")
class ChartResultTest {

    private static final YearMonth NOW = YearMonth.of(2026, 12);
    private static final boolean SHARED = true;
    private static final boolean PRIVATE = false;
    private static final UUID FOOD = UUID.randomUUID();
    private static final UUID FUN = UUID.randomUUID();
    private static final UUID SALARY = UUID.randomUUID();
    private static final UUID TRANSFER = UUID.randomUUID();
    private static final UUID CHECKING = UUID.randomUUID();
    private static final UUID CARD = UUID.randomUUID();
    private static final UUID BAKERY = UUID.randomUUID();

    private static final ChartLabels LABELS = new ChartLabels(
            Map.of(FOOD, new ChartLabels.Category("Alimentação", false),
                    FUN, new ChartLabels.Category("Lazer", false),
                    SALARY, new ChartLabels.Category("Salário", false),
                    TRANSFER, new ChartLabels.Category("Transferência / fatura", true)),
            Map.of(BAKERY, "Padaria Bom Grão"),
            Map.of(CHECKING, "Conta corrente", CARD, "Cartão da casa"));

    private static ChartConfig config(ChartType type, ChartData data, ChartGrouping groupBy, ChartPeriod period) {
        return new ChartConfig(type, data, groupBy, period, null, null);
    }

    private static ChartFact out(String amount, UUID category, YearMonth month, boolean shared, String... tags) {
        return new ChartFact(false, new BigDecimal(amount), category, null, CHECKING, shared, month, List.of(tags));
    }

    private static ChartFact in(String amount, YearMonth month, boolean shared) {
        return new ChartFact(true, new BigDecimal(amount), SALARY, null, CHECKING, shared, month, List.of());
    }

    private static List<String> values(ChartSeries s) {
        return s.values().stream().map(BigDecimal::toPlainString).toList();
    }

    @Test
    @DisplayName("combinações sem sentido são recusadas com o motivo")
    void invalidCombinations() {
        assertThatThrownBy(() -> config(ChartType.BAR, ChartData.BALANCE, ChartGrouping.CATEGORY,
                ChartPeriod.THIS_MONTH)).hasFieldOrPropertyWithValue("reason", Reason.CHART_BALANCE_GROUPED);
        assertThatThrownBy(() -> config(ChartType.DONUT, ChartData.BALANCE, ChartGrouping.NONE,
                ChartPeriod.THIS_MONTH)).hasFieldOrPropertyWithValue("reason", Reason.CHART_BALANCE_GROUPED);
        assertThatThrownBy(() -> config(ChartType.BAR, ChartData.IN_OUT, ChartGrouping.TAG, ChartPeriod.THIS_MONTH))
                .hasFieldOrPropertyWithValue("reason", Reason.CHART_IN_OUT_GROUPED);
        assertThatThrownBy(() -> config(ChartType.DONUT, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.THIS_MONTH))
                .hasFieldOrPropertyWithValue("reason", Reason.CHART_DONUT_UNGROUPED);
        assertThatThrownBy(() -> new ChartConfig(ChartType.BAR, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.CUSTOM,
                YearMonth.of(2024, 1), YearMonth.of(2026, 1)))
                .hasFieldOrPropertyWithValue("reason", Reason.INVALID_CHART_PERIOD);
        assertThatThrownBy(() -> new ChartConfig(ChartType.BAR, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.CUSTOM,
                YearMonth.of(2026, 5), YearMonth.of(2026, 4)))
                .hasFieldOrPropertyWithValue("reason", Reason.INVALID_CHART_PERIOD);
        assertThatThrownBy(() -> new ChartConfig(ChartType.BAR, ChartData.OUT, ChartGrouping.NONE,
                ChartPeriod.THIS_MONTH, YearMonth.of(2026, 5), null))
                .hasFieldOrPropertyWithValue("reason", Reason.INVALID_CHART_PERIOD);
        assertThatThrownBy(() -> Chart.create("  ", config(ChartType.BAR, ChartData.OUT, ChartGrouping.NONE,
                ChartPeriod.THIS_MONTH), 0)).hasFieldOrPropertyWithValue("reason", Reason.INVALID_CHART_NAME);
        assertThat(config(ChartType.DONUT, ChartData.IN_OUT, ChartGrouping.NONE, ChartPeriod.THIS_MONTH)).isNotNull();
    }

    @Test
    @DisplayName("períodos contam a partir do mês atual")
    void periods() {
        assertThat(config(ChartType.BAR, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.THIS_MONTH).months(NOW))
                .containsExactly(NOW);
        assertThat(config(ChartType.BAR, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.LAST_6_MONTHS).months(NOW))
                .first().isEqualTo(YearMonth.of(2026, 7));
        assertThat(config(ChartType.BAR, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.THIS_YEAR).months(NOW))
                .hasSize(12);
        assertThat(new ChartConfig(ChartType.LINE, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.CUSTOM,
                YearMonth.of(2025, 11), YearMonth.of(2026, 2)).months(NOW)).hasSize(4);
    }

    @Test
    @DisplayName("entradas x saídas e saldo por mês, sem transferências; Lar = contas compartilhadas, Só eu = privadas")
    void inOutAndBalance() {
        List<ChartFact> facts = List.of(
                in("8500.00", NOW, SHARED),
                out("200.00", FOOD, NOW, PRIVATE),
                out("50.00", FOOD, NOW, SHARED),
                out("616.27", TRANSFER, NOW, PRIVATE),
                out("99.90", FUN, NOW.minusMonths(1), PRIVATE),
                out("10.00", FUN, NOW.minusMonths(7), PRIVATE));
        ChartConfig inOut = config(ChartType.BAR, ChartData.IN_OUT, ChartGrouping.NONE, ChartPeriod.LAST_6_MONTHS);

        ChartResult household = ChartResult.of(inOut, NOW, SummaryScope.HOUSEHOLD, facts, LABELS);
        assertThat(household.months()).hasSize(6);
        assertThat(household.series()).extracting(ChartSeries::key).containsExactly("in", "out");
        assertThat(values(household.series().get(1))).containsExactly("0.00", "0.00", "0.00", "0.00", "0.00",
                "50.00");
        assertThat(household.series().get(0).total()).isEqualByComparingTo("8500.00");

        ChartResult mine = ChartResult.of(inOut, NOW, SummaryScope.MINE, facts, LABELS);
        assertThat(mine.series().get(0).total()).isEqualByComparingTo("0");
        assertThat(mine.series().get(1).total()).isEqualByComparingTo("299.90");

        ChartResult balance = ChartResult.of(config(ChartType.LINE, ChartData.BALANCE, ChartGrouping.NONE,
                ChartPeriod.THIS_MONTH), NOW, SummaryScope.HOUSEHOLD, facts, LABELS);
        assertThat(values(balance.series().getFirst())).containsExactly("8450.00");
    }

    @Test
    @DisplayName("agrupado: maiores primeiro, até 5 grupos + Outros")
    void topGroupsAndOthers() {
        List<ChartFact> facts = new ArrayList<>();
        UUID[] cats = new UUID[7];
        Map<UUID, ChartLabels.Category> names = new java.util.HashMap<>(LABELS.categories());
        for (int i = 0; i < cats.length; i++) {
            cats[i] = UUID.randomUUID();
            names.put(cats[i], new ChartLabels.Category("C" + i, false));
            facts.add(out((i + 1) + "0.00", cats[i], NOW, SHARED));
        }
        ChartLabels labels = new ChartLabels(names, LABELS.merchants(), LABELS.accounts());
        ChartResult result = ChartResult.of(config(ChartType.DONUT, ChartData.OUT, ChartGrouping.CATEGORY,
                ChartPeriod.THIS_MONTH), NOW, SummaryScope.HOUSEHOLD, facts, labels);

        assertThat(result.series()).extracting(ChartSeries::label).containsExactly("C6", "C5", "C4", "C3", "C2",
                "Outros");
        assertThat(result.series().getLast().total()).as("C1 + C0").isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("por tag (conta em cada tag), estabelecimento e conta, com grupos para o que falta")
    void otherGroupings() {
        List<ChartFact> facts = List.of(
                out("30.00", FOOD, NOW, SHARED, "mercado", "casa"),
                out("20.00", FOOD, NOW, SHARED),
                new ChartFact(false, new BigDecimal("12.90"), FOOD, BAKERY, CARD, SHARED, NOW, List.of()));

        ChartResult tags = ChartResult.of(config(ChartType.BAR, ChartData.OUT, ChartGrouping.TAG,
                ChartPeriod.THIS_MONTH), NOW, SummaryScope.HOUSEHOLD, facts, LABELS);
        // O lançamento com duas tags conta nas duas; "Sem tag" soma os outros dois.
        assertThat(tags.series()).extracting(ChartSeries::label).containsExactly("Sem tag", "#casa", "#mercado");
        assertThat(tags.series().getFirst().total()).isEqualByComparingTo("32.90");
        assertThat(tags.series().get(1).total()).isEqualByComparingTo("30.00");

        ChartResult merchants = ChartResult.of(config(ChartType.BAR, ChartData.OUT, ChartGrouping.MERCHANT,
                ChartPeriod.THIS_MONTH), NOW, SummaryScope.HOUSEHOLD, facts, LABELS);
        assertThat(merchants.series()).extracting(ChartSeries::label)
                .containsExactly("Sem estabelecimento", "Padaria Bom Grão");

        ChartResult accounts = ChartResult.of(config(ChartType.DONUT, ChartData.OUT, ChartGrouping.ACCOUNT,
                ChartPeriod.THIS_MONTH), NOW, SummaryScope.HOUSEHOLD, facts, LABELS);
        assertThat(accounts.series()).extracting(ChartSeries::label).containsExactly("Conta corrente",
                "Cartão da casa");
        assertThat(accounts.series().getFirst().key()).isEqualTo(CHECKING.toString());
    }
}
