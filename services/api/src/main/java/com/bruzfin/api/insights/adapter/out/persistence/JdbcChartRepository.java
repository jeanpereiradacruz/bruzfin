package com.bruzfin.api.insights.adapter.out.persistence;

import com.bruzfin.api.insights.application.port.out.ChartRepository;
import com.bruzfin.api.insights.domain.Chart;
import com.bruzfin.api.insights.domain.ChartConfig;
import com.bruzfin.api.insights.domain.ChartData;
import com.bruzfin.api.insights.domain.ChartGrouping;
import com.bruzfin.api.insights.domain.ChartPeriod;
import com.bruzfin.api.insights.domain.ChartType;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Gráficos no PostgreSQL. As consultas repetem a regra da RLS: do lar e do próprio usuário. */
@SecondaryAdapter
public final class JdbcChartRepository implements ChartRepository {

    private static final String COLUMNS =
            "id, name, chart_type, data, group_by, period, from_month, to_month, position";
    private static final String MINE = "household_id = :household and owner_id = :user";

    private final JdbcClient jdbc;

    public JdbcChartRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Chart> all(AccessScope owner) {
        return jdbc.sql("select " + COLUMNS + " from chart where " + MINE + " order by position, created_at, id")
                .params(owner(owner))
                .query(JdbcChartRepository::chart)
                .list();
    }

    @Override
    public Optional<Chart> find(AccessScope owner, UUID id) {
        return jdbc.sql("select " + COLUMNS + " from chart where " + MINE + " and id = :id")
                .params(owner(owner))
                .param("id", id)
                .query(JdbcChartRepository::chart)
                .optional();
    }

    @Override
    public void insert(AccessScope owner, Chart chart, Instant now) {
        jdbc.sql("""
                        insert into chart (id, household_id, owner_id, name, chart_type, data, group_by, period,
                            from_month, to_month, position, created_at, updated_at)
                        values (:id, :household, :user, :name, :type, :data, :groupBy, :period, :from, :to,
                            :position, :now, :now)""")
                .params(owner(owner))
                .params(values(chart))
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update();
    }

    @Override
    public void update(AccessScope owner, Chart chart, Instant now) {
        jdbc.sql("""
                        update chart set name = :name, chart_type = :type, data = :data, group_by = :groupBy,
                            period = :period, from_month = :from, to_month = :to, updated_at = :now
                        where id = :id and %s""".formatted(MINE))
                .params(owner(owner))
                .params(values(chart))
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update();
    }

    @Override
    public void delete(AccessScope owner, UUID id) {
        jdbc.sql("delete from chart where id = :id and " + MINE).params(owner(owner)).param("id", id).update();
    }

    @Override
    public void reposition(AccessScope owner, Map<UUID, Integer> positions) {
        positions.forEach((id, position) -> jdbc.sql("update chart set position = :position where id = :id and " + MINE)
                .params(owner(owner))
                .param("id", id)
                .param("position", position)
                .update());
    }

    @Override
    public boolean markSeeded(AccessScope owner, Instant now) {
        return jdbc.sql("""
                        insert into chart_board (owner_id, household_id, seeded_at) values (:user, :household, :now)
                        on conflict (owner_id) do nothing""")
                .params(owner(owner))
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }

    private static Map<String, Object> owner(AccessScope owner) {
        return Map.of("household", owner.household().orElseThrow(), "user", owner.userId());
    }

    private static Map<String, Object> values(Chart chart) {
        Map<String, Object> values = new HashMap<>();
        values.put("id", chart.id());
        values.put("name", chart.name());
        values.put("type", chart.config().type().name());
        values.put("data", chart.config().data().name());
        values.put("groupBy", chart.config().groupBy().name());
        values.put("period", chart.config().period().name());
        values.put("from", chart.config().from() == null ? null : chart.config().from().atDay(1));
        values.put("to", chart.config().to() == null ? null : chart.config().to().atDay(1));
        values.put("position", chart.position());
        return values;
    }

    private static Chart chart(ResultSet rs, int row) throws SQLException {
        return new Chart(rs.getObject("id", UUID.class), rs.getString("name"),
                new ChartConfig(ChartType.valueOf(rs.getString("chart_type")), ChartData.valueOf(rs.getString("data")),
                        ChartGrouping.valueOf(rs.getString("group_by")), ChartPeriod.valueOf(rs.getString("period")),
                        month(rs, "from_month"), month(rs, "to_month")),
                rs.getInt("position"));
    }

    private static YearMonth month(ResultSet rs, String column) throws SQLException {
        LocalDate date = rs.getObject(column, LocalDate.class);
        return date == null ? null : YearMonth.from(date);
    }
}
