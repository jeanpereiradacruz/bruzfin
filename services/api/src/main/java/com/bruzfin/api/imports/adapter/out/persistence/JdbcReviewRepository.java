package com.bruzfin.api.imports.adapter.out.persistence;

import com.bruzfin.api.imports.application.port.out.ReviewRepository;
import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.ReviewStatus;
import com.bruzfin.api.imports.domain.Suggestion;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Fila no PostgreSQL. As consultas repetem a regra da RLS: do lar e (compartilhada ou minha). */
@SecondaryAdapter
public final class JdbcReviewRepository implements ReviewRepository {

    private static final String VISIBLE =
            "r.household_id = :household and (r.visibility = 'SHARED' or r.owner_id = :user)";
    private static final String COLUMNS = """
            r.id, r.account_id, r.origin, r.fingerprint, r.direction, r.amount, r.occurred_on, r.bank_text, r.status,
            r.suggestion, r.merchant_id, r.category_id, r.tags, r.duplicate_entry_id, r.duplicate_item_id,
            r.transaction_id, r.created_by, r.created_at""";

    private final JdbcClient jdbc;

    public JdbcReviewRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ReviewItem> pending(AccessScope viewer) {
        return jdbc.sql("select " + COLUMNS + " from review_item r where " + VISIBLE
                        + " and r.status = 'PENDING' order by r.occurred_on desc, r.created_at desc, r.id limit "
                        + PENDING_LIMIT)
                .params(viewer(viewer))
                .query(JdbcReviewRepository::item)
                .list();
    }

    @Override
    public Optional<ReviewItem> find(AccessScope viewer, UUID id) {
        return jdbc.sql("select " + COLUMNS + " from review_item r where r.id = :id and " + VISIBLE)
                .params(viewer(viewer))
                .param("id", id)
                .query(JdbcReviewRepository::item)
                .optional();
    }

    @Override
    public boolean insert(AccessScope viewer, ReviewItem item, boolean sharedAccount, UUID accountOwnerId) {
        Map<String, Object> params = new HashMap<>(viewer(viewer));
        params.put("id", item.id());
        params.put("account", item.accountId());
        params.put("visibility", sharedAccount ? "SHARED" : "PRIVATE");
        params.put("owner", accountOwnerId);
        params.put("createdBy", item.createdBy());
        params.put("origin", item.origin().name());
        params.put("fingerprint", item.fingerprint());
        params.put("direction", item.income() ? "IN" : "OUT");
        params.put("amount", item.amount());
        params.put("date", item.date());
        params.put("text", item.bankText());
        params.put("textKey", item.textKey());
        params.put("suggestion", item.suggestion().source().name());
        params.put("merchant", item.suggestion().merchantId());
        params.put("category", item.suggestion().categoryId());
        params.put("duplicateEntry", item.duplicateEntryId());
        params.put("duplicateItem", item.duplicateItemId());
        params.put("createdAt", OffsetDateTime.ofInstant(item.createdAt(), ZoneOffset.UTC));
        return jdbc.sql("""
                        insert into review_item (id, household_id, account_id, visibility, owner_id, created_by, origin,
                            fingerprint, direction, amount, occurred_on, bank_text, text_key, status, suggestion,
                            merchant_id, category_id, tags, duplicate_entry_id, duplicate_item_id, created_at)
                        values (:id, :household, :account, :visibility, :owner, :createdBy, :origin, :fingerprint,
                            :direction, :amount, :date, :text, :textKey, 'PENDING', :suggestion, :merchant, :category,
                            string_to_array(:tags, chr(31)), :duplicateEntry, :duplicateItem, :createdAt)
                        on conflict (household_id, origin, fingerprint) do nothing""")
                .params(params)
                .param("tags", tagsLiteral(item.suggestion().tags()))
                .update() == 1;
    }

    @Override
    public Set<UUID> claimedEntries(AccessScope viewer, Collection<UUID> entryIds) {
        if (entryIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.sql("select r.duplicate_entry_id from review_item r where " + VISIBLE
                        + " and r.duplicate_entry_id in (:ids)")
                .params(viewer(viewer))
                .param("ids", entryIds)
                .query((rs, row) -> rs.getObject(1, UUID.class))
                .list());
    }

    @Override
    public Optional<UUID> pendingTwin(AccessScope viewer, ReviewOrigin otherThan, UUID accountId, boolean income,
            BigDecimal amount, LocalDate around, int days) {
        return jdbc.sql("""
                        select r.id from review_item r
                        where %s and r.status = 'PENDING' and r.origin <> :origin and r.account_id = :account
                          and r.direction = :direction and r.amount = :amount
                          and r.occurred_on between :from and :to
                          and r.duplicate_entry_id is null and r.duplicate_item_id is null
                          and not exists (select 1 from review_item o where o.duplicate_item_id = r.id)
                        order by abs(r.occurred_on - cast(:around as date)), r.created_at
                        limit 1""".formatted(VISIBLE))
                .params(viewer(viewer))
                .param("origin", otherThan.name())
                .param("account", accountId)
                .param("direction", income ? "IN" : "OUT")
                .param("amount", amount)
                .param("around", around)
                .param("from", around.minusDays(days))
                .param("to", around.plusDays(days))
                .query((rs, row) -> rs.getObject(1, UUID.class))
                .optional();
    }

    @Override
    public Optional<Suggestion> lastConfirmed(AccessScope viewer, String textKey, boolean income) {
        return jdbc.sql("""
                        select r.merchant_id, r.category_id, r.tags from review_item r
                        where %s and r.status = 'CONFIRMED' and r.text_key = :textKey and r.direction = :direction
                          and r.category_id is not null
                        order by r.decided_at desc
                        limit 1""".formatted(VISIBLE))
                .params(viewer(viewer))
                .param("textKey", textKey)
                .param("direction", income ? "IN" : "OUT")
                .query((rs, row) -> new Suggestion(Suggestion.Source.HISTORY, rs.getObject("merchant_id", UUID.class),
                        rs.getObject("category_id", UUID.class), tags(rs.getArray("tags"))))
                .optional();
    }

    @Override
    public void markConfirmed(AccessScope viewer, UUID id, Suggestion chosen, UUID transactionId, UUID decidedBy,
            Instant now) {
        jdbc.sql("""
                        update review_item r set status = 'CONFIRMED', merchant_id = :merchant, category_id = :category,
                            tags = string_to_array(:tags, chr(31)), transaction_id = :transaction, decided_by = :decidedBy,
                            decided_at = :now
                        where r.id = :id and %s""".formatted(VISIBLE))
                .params(viewer(viewer))
                .param("id", id)
                .param("merchant", chosen.merchantId())
                .param("category", chosen.categoryId())
                .param("tags", tagsLiteral(chosen.tags()))
                .param("transaction", transactionId)
                .param("decidedBy", decidedBy)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update();
    }

    @Override
    public void markIgnored(AccessScope viewer, UUID id, UUID decidedBy, Instant now) {
        jdbc.sql("update review_item r set status = 'IGNORED', decided_by = :decidedBy, decided_at = :now "
                        + "where r.id = :id and " + VISIBLE)
                .params(viewer(viewer))
                .param("id", id)
                .param("decidedBy", decidedBy)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update();
    }

    private static Map<String, Object> viewer(AccessScope viewer) {
        return Map.of("household", viewer.household().orElseThrow(), "user", viewer.userId());
    }

    /** Tags num texto só, separadas pelo caractere 31 (separador de unidade), que nenhuma tag contém. */
    private static String tagsLiteral(List<String> tags) {
        return String.join("\u001F", tags.stream().map(t -> t.replace("\u001F", "")).toList());
    }

    private static List<String> tags(Array array) throws SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    private static ReviewItem item(ResultSet rs, int row) throws SQLException {
        return new ReviewItem(rs.getObject("id", UUID.class), rs.getObject("account_id", UUID.class),
                ReviewOrigin.valueOf(rs.getString("origin")), rs.getString("fingerprint"),
                "IN".equals(rs.getString("direction")), rs.getBigDecimal("amount"),
                rs.getObject("occurred_on", LocalDate.class), rs.getString("bank_text"),
                ReviewStatus.valueOf(rs.getString("status")),
                new Suggestion(Suggestion.Source.valueOf(rs.getString("suggestion")),
                        rs.getObject("merchant_id", UUID.class), rs.getObject("category_id", UUID.class),
                        tags(rs.getArray("tags"))),
                rs.getObject("duplicate_entry_id", UUID.class), rs.getObject("duplicate_item_id", UUID.class),
                rs.getObject("transaction_id", UUID.class), rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
