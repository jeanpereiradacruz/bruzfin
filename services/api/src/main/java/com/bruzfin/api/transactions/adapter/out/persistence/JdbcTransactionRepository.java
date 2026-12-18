package com.bruzfin.api.transactions.adapter.out.persistence;

import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.TransactionQueries.EntryAmount;
import com.bruzfin.api.transactions.TransactionQueries.EntryFacts;
import com.bruzfin.api.transactions.TransactionQueries.EntryMatch;
import com.bruzfin.api.transactions.application.port.in.TransactionFilter;
import com.bruzfin.api.transactions.application.port.out.TransactionRepository;
import com.bruzfin.api.transactions.domain.Direction;
import com.bruzfin.api.transactions.domain.EntryDetails;
import com.bruzfin.api.transactions.domain.EntryVisibility;
import com.bruzfin.api.transactions.domain.TransactionEntry;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Lançamentos no PostgreSQL. As consultas repetem a regra de visibilidade da Row-Level Security. Contar e mover os
 * lançamentos de uma categoria usam {@code app.category_scope}/{@code app.category_target}, definidos só durante a
 * operação, para alcançar também os lançamentos de contas privadas de outros membros (ver a migração V6).
 */
@SecondaryAdapter
public final class JdbcTransactionRepository implements TransactionRepository {

    private static final String COLUMNS = """
            e.id, e.household_id, e.account_id, e.visibility, e.owner_id, e.created_by, e.direction, e.amount,
            e.description, e.merchant_id, e.category_id, e.occurred_on, e.created_at, e.updated_at,
            array(select t.name from transaction_entry_tag et join tag t on t.id = et.tag_id
                  where et.entry_id = e.id order by t.name) as tags""";

    private static final String VISIBLE = """
            e.household_id = :household and (e.visibility = 'SHARED' or e.owner_id = :user)""";

    private final JdbcClient jdbc;

    public JdbcTransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TransactionEntry> list(AccessScope viewer, TransactionFilter filter) {
        StringBuilder sql = new StringBuilder("select " + COLUMNS + " from transaction_entry e where " + VISIBLE
                + " and e.occurred_on >= :from and e.occurred_on < :to");
        Map<String, Object> params = new HashMap<>(viewer(viewer));
        params.put("from", filter.month().atDay(1));
        params.put("to", filter.month().plusMonths(1).atDay(1));
        if (filter.accountId() != null) {
            sql.append(" and e.account_id = :account");
            params.put("account", filter.accountId());
        }
        if (filter.direction() != null) {
            sql.append(" and e.direction = :direction");
            params.put("direction", filter.direction().name());
        }
        sql.append(" order by e.occurred_on desc, e.created_at desc, e.id desc limit ").append(MAX_PER_PAGE);
        return jdbc.sql(sql.toString()).params(params).query(JdbcTransactionRepository::entry).list();
    }

    @Override
    public Optional<TransactionEntry> find(AccessScope viewer, UUID id) {
        return jdbc.sql("select " + COLUMNS + " from transaction_entry e where e.id = :id and " + VISIBLE)
                .params(viewer(viewer))
                .param("id", id)
                .query(JdbcTransactionRepository::entry)
                .optional();
    }

    @Override
    public List<EntryAmount> amounts(AccessScope viewer, YearMonth month) {
        return jdbc.sql("""
                        select e.id, e.direction, e.amount, e.category_id, e.visibility, e.occurred_on
                        from transaction_entry e
                        where %s and e.occurred_on >= :from and e.occurred_on < :to""".formatted(VISIBLE))
                .params(viewer(viewer))
                .param("from", month.atDay(1))
                .param("to", month.plusMonths(1).atDay(1))
                .query((rs, row) -> new EntryAmount(rs.getObject("id", UUID.class),
                        Direction.valueOf(rs.getString("direction")) == Direction.IN, rs.getBigDecimal("amount"),
                        rs.getObject("category_id", UUID.class), shared(rs),
                        rs.getObject("occurred_on", LocalDate.class)))
                .list();
    }

    @Override
    public List<EntryFacts> facts(AccessScope viewer, LocalDate from, LocalDate toExclusive) {
        return jdbc.sql("""
                        select e.id, e.direction, e.amount, e.category_id, e.merchant_id, e.account_id, e.visibility,
                            e.occurred_on,
                            array(select t.name from transaction_entry_tag et join tag t on t.id = et.tag_id
                                  where et.entry_id = e.id order by t.name) as tags
                        from transaction_entry e
                        where %s and e.occurred_on >= :from and e.occurred_on < :to""".formatted(VISIBLE))
                .params(viewer(viewer))
                .param("from", from)
                .param("to", toExclusive)
                .query((rs, row) -> new EntryFacts(rs.getObject("id", UUID.class),
                        Direction.valueOf(rs.getString("direction")) == Direction.IN, rs.getBigDecimal("amount"),
                        rs.getObject("category_id", UUID.class), rs.getObject("merchant_id", UUID.class),
                        rs.getObject("account_id", UUID.class), shared(rs),
                        rs.getObject("occurred_on", LocalDate.class), tags(rs.getArray("tags"))))
                .list();
    }

    @Override
    public List<EntryMatch> matching(AccessScope viewer, UUID accountId, Direction direction, BigDecimal amount,
            LocalDate around, int days) {
        return jdbc.sql("""
                        select e.id, e.occurred_on from transaction_entry e
                        where %s and e.account_id = :account and e.direction = :direction and e.amount = :amount
                          and e.occurred_on between :from and :to
                        order by abs(e.occurred_on - cast(:around as date)), e.created_at""".formatted(VISIBLE))
                .params(viewer(viewer))
                .param("account", accountId)
                .param("direction", direction.name())
                .param("amount", amount)
                .param("around", around)
                .param("from", around.minusDays(days))
                .param("to", around.plusDays(days))
                .query((rs, row) -> new EntryMatch(rs.getObject("id", UUID.class),
                        rs.getObject("occurred_on", LocalDate.class)))
                .list();
    }

    @Override
    public void insert(TransactionEntry entry, Map<String, UUID> tagIds) {
        jdbc.sql("""
                        insert into transaction_entry (id, household_id, account_id, visibility, owner_id, created_by,
                            direction, amount, description, merchant_id, category_id, occurred_on, created_at, updated_at)
                        values (:id, :household, :account, :visibility, :owner, :createdBy, :direction, :amount,
                            :description, :merchant, :category, :date, :createdAt, :updatedAt)""")
                .params(params(entry))
                .update();
        insertTags(entry, tagIds);
    }

    @Override
    public void update(TransactionEntry entry, Map<String, UUID> tagIds) {
        jdbc.sql("""
                        update transaction_entry set account_id = :account, visibility = :visibility, owner_id = :owner,
                            direction = :direction, amount = :amount, description = :description, merchant_id = :merchant,
                            category_id = :category, occurred_on = :date, updated_at = :updatedAt
                        where id = :id and household_id = :household""")
                .params(params(entry))
                .update();
        jdbc.sql("delete from transaction_entry_tag where entry_id = ?").param(entry.id()).update();
        insertTags(entry, tagIds);
    }

    @Override
    public void delete(UUID householdId, UUID id) {
        jdbc.sql("delete from transaction_entry where household_id = ? and id = ?").params(householdId, id).update();
    }

    @Override
    public Map<UUID, BigDecimal> net(UUID householdId, Collection<UUID> accountIds) {
        Map<UUID, BigDecimal> net = new HashMap<>();
        if (accountIds.isEmpty()) {
            return net;
        }
        jdbc.sql("""
                        select account_id, sum(case when direction = 'IN' then amount else -amount end) as net
                        from transaction_entry where household_id = :household and account_id in (:accounts)
                        group by account_id""")
                .param("household", householdId)
                .param("accounts", List.copyOf(accountIds))
                .query((ResultSet rs) -> {
                    net.put(rs.getObject("account_id", UUID.class), rs.getBigDecimal("net"));
                });
        return net;
    }

    @Override
    public long countInCategory(UUID householdId, UUID categoryId) {
        return withCategoryScope(categoryId, null, () -> jdbc
                .sql("select count(*) from transaction_entry where household_id = ? and category_id = ?")
                .params(householdId, categoryId)
                .query(Long.class)
                .single());
    }

    @Override
    public void moveCategory(UUID householdId, UUID from, UUID to) {
        withCategoryScope(from, to, () -> jdbc.sql("""
                        update transaction_entry set category_id = ?
                        where household_id = ? and category_id = ?""")
                .params(to, householdId, from)
                .update());
    }

    @Override
    public boolean any(UUID householdId) {
        return jdbc.sql("select exists (select 1 from transaction_entry where household_id = ?)")
                .param(householdId)
                .query(Boolean.class)
                .single();
    }

    /**
     * Libera as linhas da categoria só durante {@code work}; depois volta a valer apenas a visibilidade. Se
     * {@code work} falhar, o rollback da transação já descarta as configurações (são locais à transação).
     */
    private <T> T withCategoryScope(UUID scope, UUID target, Supplier<T> work) {
        setCategoryScope(scope.toString(), target == null ? "" : target.toString());
        T result = work.get();
        setCategoryScope("", "");
        return result;
    }

    private void setCategoryScope(String scope, String target) {
        jdbc.sql("select set_config('app.category_scope', ?, true), set_config('app.category_target', ?, true)")
                .params(scope, target)
                .query((ResultSet rs) -> {
                });
    }

    private void insertTags(TransactionEntry entry, Map<String, UUID> tagIds) {
        for (String name : entry.details().tags()) {
            UUID tagId = tagIds.get(name);
            if (tagId == null) {
                throw new IllegalStateException("Tag sem id");
            }
            jdbc.sql("insert into transaction_entry_tag (entry_id, tag_id, household_id) values (?, ?, ?)")
                    .params(entry.id(), tagId, entry.householdId())
                    .update();
        }
    }

    private static boolean shared(ResultSet rs) throws SQLException {
        return EntryVisibility.valueOf(rs.getString("visibility")) == EntryVisibility.SHARED;
    }

    private static Map<String, Object> viewer(AccessScope viewer) {
        return Map.of("household", viewer.household().orElseThrow(), "user", viewer.userId());
    }

    private static Map<String, Object> params(TransactionEntry e) {
        EntryDetails d = e.details();
        Map<String, Object> params = new HashMap<>();
        params.put("id", e.id());
        params.put("household", e.householdId());
        params.put("account", e.accountId());
        params.put("visibility", e.visibility().name());
        params.put("owner", e.accountOwnerId());
        params.put("createdBy", e.createdBy());
        params.put("direction", d.direction().name());
        params.put("amount", d.amount());
        params.put("description", d.description());
        params.put("merchant", d.merchantId());
        params.put("category", d.categoryId());
        params.put("date", d.date());
        params.put("createdAt", utc(e.createdAt()));
        params.put("updatedAt", utc(e.updatedAt()));
        return params;
    }

    private static TransactionEntry entry(ResultSet rs, int row) throws SQLException {
        EntryDetails details = new EntryDetails(Direction.valueOf(rs.getString("direction")),
                rs.getBigDecimal("amount"), rs.getString("description"), rs.getObject("merchant_id", UUID.class),
                rs.getObject("category_id", UUID.class), rs.getObject("occurred_on", LocalDate.class),
                tags(rs.getArray("tags")));
        return new TransactionEntry(rs.getObject("id", UUID.class), rs.getObject("household_id", UUID.class),
                rs.getObject("account_id", UUID.class), EntryVisibility.valueOf(rs.getString("visibility")),
                rs.getObject("owner_id", UUID.class), rs.getObject("created_by", UUID.class), details,
                instant(rs, "created_at"), instant(rs, "updated_at"));
    }

    private static List<String> tags(Array array) throws SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }
}
