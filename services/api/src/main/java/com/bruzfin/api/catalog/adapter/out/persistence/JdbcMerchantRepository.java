package com.bruzfin.api.catalog.adapter.out.persistence;

import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.instant;
import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.translate;
import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.utc;

import com.bruzfin.api.catalog.application.port.out.MerchantRepository;
import com.bruzfin.api.catalog.domain.Merchant;
import com.bruzfin.api.catalog.domain.TagName;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Estabelecimentos e suas tags padrão (tabela {@code merchant_tag}). */
@SecondaryAdapter
public final class JdbcMerchantRepository implements MerchantRepository {

    private static final String SELECT = """
            select m.id, m.household_id, m.name, m.statement_name, m.category_id, m.created_at, m.updated_at,
                coalesce(array_agg(t.name order by t.name) filter (where t.name is not null), '{}') as tags
            from merchant m
            left join merchant_tag mt on mt.merchant_id = m.id
            left join tag t on t.id = mt.tag_id
            where m.household_id = :household""";
    private static final String GROUP = " group by m.id";

    private final JdbcClient jdbc;

    public JdbcMerchantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Merchant> all(UUID householdId) {
        return jdbc.sql(SELECT + GROUP).param("household", householdId).query(JdbcMerchantRepository::merchant).list();
    }

    @Override
    public Optional<Merchant> find(UUID householdId, UUID id) {
        return jdbc.sql(SELECT + " and m.id = :id" + GROUP)
                .param("household", householdId)
                .param("id", id)
                .query(JdbcMerchantRepository::merchant)
                .optional();
    }

    @Override
    public int count(UUID householdId) {
        return jdbc.sql("select count(*) from merchant where household_id = ?")
                .param(householdId)
                .query(Integer.class)
                .single();
    }

    @Override
    public boolean any(UUID householdId) {
        return jdbc.sql("select exists (select 1 from merchant where household_id = ?)")
                .param(householdId)
                .query(Boolean.class)
                .single();
    }

    @Override
    public void insert(Merchant merchant) {
        translate(() -> jdbc.sql("""
                        insert into merchant (id, household_id, name, statement_name, statement_key, category_id,
                            created_at, updated_at)
                        values (:id, :household, :name, :statementName, :statementKey, :category, :createdAt, :updatedAt)""")
                .params(params(merchant))
                .update());
        linkTags(merchant);
    }

    @Override
    public void update(Merchant merchant) {
        translate(() -> jdbc.sql("""
                        update merchant set name = :name, statement_name = :statementName, statement_key = :statementKey,
                            category_id = :category, updated_at = :updatedAt
                        where id = :id and household_id = :household""")
                .params(params(merchant))
                .update());
        jdbc.sql("delete from merchant_tag where merchant_id = ?").param(merchant.id()).update();
        linkTags(merchant);
    }

    @Override
    public void delete(UUID householdId, UUID id) {
        jdbc.sql("delete from merchant where household_id = ? and id = ?").params(householdId, id).update();
    }

    @Override
    public Map<UUID, Integer> countByCategory(UUID householdId) {
        Map<UUID, Integer> counts = new HashMap<>();
        jdbc.sql("select category_id, count(*) as total from merchant where household_id = ? group by category_id")
                .param(householdId)
                .query(rs -> {
                    counts.put(rs.getObject("category_id", UUID.class), rs.getInt("total"));
                });
        return counts;
    }

    @Override
    public void moveCategory(UUID householdId, UUID from, UUID to) {
        translate(() -> jdbc.sql("update merchant set category_id = ? where household_id = ? and category_id = ?")
                .params(to, householdId, from)
                .update());
    }

    /** As tags já existem no lar (o serviço cria as que faltam). */
    private void linkTags(Merchant merchant) {
        if (merchant.tags().isEmpty()) {
            return;
        }
        jdbc.sql("""
                        insert into merchant_tag (merchant_id, tag_id, household_id)
                        select :merchant, t.id, t.household_id from tag t
                        where t.household_id = :household and t.name in (:names)""")
                .param("merchant", merchant.id())
                .param("household", merchant.householdId())
                .param("names", merchant.tags().stream().map(TagName::value).toList())
                .update();
    }

    private static Map<String, Object> params(Merchant m) {
        Map<String, Object> params = new HashMap<>();
        params.put("id", m.id());
        params.put("household", m.householdId());
        params.put("name", m.name());
        params.put("statementName", m.statementName());
        params.put("statementKey", m.statementKey());
        params.put("category", m.categoryId());
        params.put("createdAt", utc(m.createdAt()));
        params.put("updatedAt", utc(m.updatedAt()));
        return params;
    }

    private static Merchant merchant(ResultSet rs, int row) throws SQLException {
        String[] tags = (String[]) rs.getArray("tags").getArray();
        return new Merchant(rs.getObject("id", UUID.class), rs.getObject("household_id", UUID.class),
                rs.getString("name"), rs.getString("statement_name"), rs.getObject("category_id", UUID.class),
                Arrays.stream(tags).map(TagName::new).toList(), instant(rs, "created_at"), instant(rs, "updated_at"));
    }
}
