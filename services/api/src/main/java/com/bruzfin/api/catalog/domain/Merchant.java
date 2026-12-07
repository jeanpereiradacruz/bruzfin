package com.bruzfin.api.catalog.domain;

import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.shared.domain.UuidV7;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;

/**
 * Estabelecimento do lar. O nome no extrato (opcional) é como ele aparece no arquivo do banco: a importação
 * compara pela forma normalizada ({@link #statementKey()}), sem acentos nem diferença de maiúsculas.
 * As tags ficam em ordem alfabética, igual ao que a listagem devolve.
 */
@AggregateRoot
public record Merchant(UUID id, UUID householdId, String name, String statementName, UUID categoryId,
        List<TagName> tags, Instant createdAt, Instant updatedAt) {

    public static final int NAME_MAX_LENGTH = 60;
    public static final int MAX_TAGS = 10;

    public Merchant {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(householdId, "householdId");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        name = Names.clean(name);
        if (name.isEmpty() || name.length() > NAME_MAX_LENGTH) {
            throw new CatalogException(Reason.INVALID_MERCHANT_NAME);
        }
        statementName = Names.clean(statementName);
        if (statementName.length() > NAME_MAX_LENGTH) {
            throw new CatalogException(Reason.INVALID_STATEMENT_NAME);
        }
        if (statementName.isEmpty()) {
            statementName = null;
        }
        Set<TagName> unique = new LinkedHashSet<>(tags == null ? List.of() : tags);
        if (unique.size() > MAX_TAGS) {
            throw new CatalogException(Reason.TOO_MANY_TAGS_ON_MERCHANT);
        }
        tags = unique.stream().sorted(java.util.Comparator.comparing(TagName::value)).toList();
    }

    public static Merchant create(UUID householdId, String name, String statementName, UUID categoryId,
            List<TagName> tags, Instant now) {
        return new Merchant(UuidV7.next(), householdId, name, statementName, categoryId, tags, now, now);
    }

    public Merchant edit(String newName, String newStatementName, UUID newCategoryId, List<TagName> newTags,
            Instant now) {
        return new Merchant(id, householdId, newName, newStatementName, newCategoryId, newTags, createdAt, now);
    }

    public String statementKey() {
        return statementName == null ? null : Names.statementKey(statementName);
    }

    @Override
    public String toString() {
        return "Merchant[id=" + id + "]";
    }
}
