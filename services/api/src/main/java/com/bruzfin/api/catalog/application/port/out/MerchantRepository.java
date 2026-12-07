package com.bruzfin.api.catalog.application.port.out;

import com.bruzfin.api.catalog.domain.Merchant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface MerchantRepository {

    List<Merchant> all(UUID householdId);

    Optional<Merchant> find(UUID householdId, UUID id);

    int count(UUID householdId);

    boolean any(UUID householdId);

    /** As tags do estabelecimento já precisam existir no lar. */
    void insert(Merchant merchant);

    void update(Merchant merchant);

    void delete(UUID householdId, UUID id);

    Map<UUID, Integer> countByCategory(UUID householdId);

    void moveCategory(UUID householdId, UUID from, UUID to);
}
