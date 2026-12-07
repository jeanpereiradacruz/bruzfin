package com.bruzfin.api.catalog.domain;

import com.bruzfin.api.shared.domain.UuidV7;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;

@AggregateRoot
public record Tag(UUID id, UUID householdId, TagName name, Instant createdAt) {

    public Tag {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(householdId, "householdId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static Tag create(UUID householdId, TagName name, Instant now) {
        return new Tag(UuidV7.next(), householdId, name, now);
    }

    public Tag rename(TagName newName) {
        return new Tag(id, householdId, newName, createdAt);
    }
}
