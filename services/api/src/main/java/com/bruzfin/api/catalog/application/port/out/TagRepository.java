package com.bruzfin.api.catalog.application.port.out;

import com.bruzfin.api.catalog.domain.Tag;
import com.bruzfin.api.catalog.domain.TagName;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TagRepository {

    record Usage(Tag tag, int usage) {
    }

    /** Mais usadas primeiro, depois por nome. */
    List<Usage> all(UUID householdId);

    Optional<Usage> find(UUID householdId, UUID id);

    List<TagName> existing(UUID householdId, Collection<TagName> names);

    int count(UUID householdId);

    boolean any(UUID householdId);

    void insert(Tag tag);

    void rename(Tag tag);

    void delete(UUID householdId, UUID id);
}
