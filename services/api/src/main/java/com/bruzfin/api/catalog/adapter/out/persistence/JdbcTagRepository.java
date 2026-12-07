package com.bruzfin.api.catalog.adapter.out.persistence;

import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.instant;
import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.translate;
import static com.bruzfin.api.catalog.adapter.out.persistence.Constraints.utc;

import com.bruzfin.api.catalog.application.port.out.TagRepository;
import com.bruzfin.api.catalog.domain.Tag;
import com.bruzfin.api.catalog.domain.TagName;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Tags do lar com a contagem de usos (estabelecimentos; os lançamentos entram na fase 6). */
@SecondaryAdapter
public final class JdbcTagRepository implements TagRepository {

    private static final String SELECT = """
            select t.id, t.household_id, t.name, t.created_at,
                (select count(*) from merchant_tag mt where mt.tag_id = t.id) as usage
            from tag t where t.household_id = :household""";

    private final JdbcClient jdbc;

    public JdbcTagRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Usage> all(UUID householdId) {
        return jdbc.sql(SELECT + " order by usage desc, t.name")
                .param("household", householdId)
                .query(JdbcTagRepository::usage)
                .list();
    }

    @Override
    public Optional<Usage> find(UUID householdId, UUID id) {
        return jdbc.sql(SELECT + " and t.id = :id")
                .param("household", householdId)
                .param("id", id)
                .query(JdbcTagRepository::usage)
                .optional();
    }

    @Override
    public List<TagName> existing(UUID householdId, Collection<TagName> names) {
        if (names.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("select name from tag where household_id = :household and name in (:names)")
                .param("household", householdId)
                .param("names", names.stream().map(TagName::value).toList())
                .query((rs, row) -> new TagName(rs.getString("name")))
                .list();
    }

    @Override
    public int count(UUID householdId) {
        return jdbc.sql("select count(*) from tag where household_id = ?")
                .param(householdId)
                .query(Integer.class)
                .single();
    }

    @Override
    public boolean any(UUID householdId) {
        return jdbc.sql("select exists (select 1 from tag where household_id = ?)")
                .param(householdId)
                .query(Boolean.class)
                .single();
    }

    @Override
    public void insert(Tag tag) {
        translate(() -> jdbc.sql("insert into tag (id, household_id, name, created_at) values (?, ?, ?, ?)")
                .params(tag.id(), tag.householdId(), tag.name().value(), utc(tag.createdAt()))
                .update());
    }

    @Override
    public void rename(Tag tag) {
        translate(() -> jdbc.sql("update tag set name = ? where id = ? and household_id = ?")
                .params(tag.name().value(), tag.id(), tag.householdId())
                .update());
    }

    @Override
    public void delete(UUID householdId, UUID id) {
        jdbc.sql("delete from tag where household_id = ? and id = ?").params(householdId, id).update();
    }

    private static Usage usage(ResultSet rs, int row) throws SQLException {
        Tag tag = new Tag(rs.getObject("id", UUID.class), rs.getObject("household_id", UUID.class),
                new TagName(rs.getString("name")), instant(rs, "created_at"));
        return new Usage(tag, rs.getInt("usage"));
    }
}
