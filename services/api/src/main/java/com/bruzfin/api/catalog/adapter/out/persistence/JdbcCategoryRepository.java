package com.bruzfin.api.catalog.adapter.out.persistence;

import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.instant;
import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.translate;
import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.utc;

import com.bruzfin.api.catalog.application.port.out.CategoryRepository;
import com.bruzfin.api.catalog.domain.Category;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Categorias por lar; a Row-Level Security (migração V5) repete o filtro do lar no banco. */
@SecondaryAdapter
public final class JdbcCategoryRepository implements CategoryRepository {

    private static final String COLUMNS = "id, household_id, name, kind, icon, monthly_limit, created_at, updated_at";

    private final JdbcClient jdbc;

    public JdbcCategoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Category> all(UUID householdId) {
        return jdbc.sql("select " + COLUMNS + " from category where household_id = ?")
                .param(householdId)
                .query(JdbcCategoryRepository::category)
                .list();
    }

    @Override
    public Optional<Category> find(UUID householdId, UUID id) {
        return jdbc.sql("select " + COLUMNS + " from category where household_id = ? and id = ?")
                .params(householdId, id)
                .query(JdbcCategoryRepository::category)
                .optional();
    }

    @Override
    public int count(UUID householdId) {
        return jdbc.sql("select count(*) from category where household_id = ?")
                .param(householdId)
                .query(Integer.class)
                .single();
    }

    @Override
    public void insert(Category category) {
        translate(() -> jdbc.sql("""
                        insert into category (id, household_id, name, kind, icon, monthly_limit, created_at, updated_at)
                        values (:id, :household, :name, :kind, :icon, :limit, :createdAt, :updatedAt)""")
                .params(params(category))
                .update());
    }

    @Override
    public void insertMissing(List<Category> categories) {
        for (Category category : categories) {
            jdbc.sql("""
                            insert into category (id, household_id, name, kind, icon, monthly_limit, created_at, updated_at)
                            values (:id, :household, :name, :kind, :icon, :limit, :createdAt, :updatedAt)
                            on conflict (household_id, lower(name)) do nothing""")
                    .params(params(category))
                    .update();
        }
    }

    @Override
    public void update(Category category) {
        translate(() -> jdbc.sql("""
                        update category set name = :name, kind = :kind, icon = :icon, monthly_limit = :limit,
                            updated_at = :updatedAt
                        where id = :id and household_id = :household""")
                .params(params(category))
                .update());
    }

    @Override
    public void delete(UUID householdId, UUID id) {
        jdbc.sql("delete from category where household_id = ? and id = ?").params(householdId, id).update();
    }

    private static Map<String, Object> params(Category c) {
        Map<String, Object> params = new HashMap<>();
        params.put("id", c.id());
        params.put("household", c.householdId());
        params.put("name", c.name());
        params.put("kind", c.kind().name());
        params.put("icon", c.icon().name());
        params.put("limit", c.monthlyLimit());
        params.put("createdAt", utc(c.createdAt()));
        params.put("updatedAt", utc(c.updatedAt()));
        return params;
    }

    private static Category category(ResultSet rs, int row) throws SQLException {
        return new Category(rs.getObject("id", UUID.class), rs.getObject("household_id", UUID.class),
                rs.getString("name"), CategoryKind.valueOf(rs.getString("kind")),
                CategoryIcon.valueOf(rs.getString("icon")), rs.getBigDecimal("monthly_limit"),
                instant(rs, "created_at"), instant(rs, "updated_at"));
    }
}
