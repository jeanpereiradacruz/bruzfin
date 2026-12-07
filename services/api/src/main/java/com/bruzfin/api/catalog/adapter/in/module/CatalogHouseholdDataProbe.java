package com.bruzfin.api.catalog.adapter.in.module;

import com.bruzfin.api.catalog.application.port.out.MerchantRepository;
import com.bruzfin.api.catalog.application.port.out.TagRepository;
import com.bruzfin.api.household.HouseholdDataProbe;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;

/**
 * Estabelecimentos e tags são dados que o usuário criou: com eles, o lar automático não é descartado num convite.
 * Categorias não contam, porque o lar as recebe sozinho no primeiro acesso.
 */
@PrimaryAdapter
public final class CatalogHouseholdDataProbe implements HouseholdDataProbe {

    private final MerchantRepository merchants;
    private final TagRepository tags;

    public CatalogHouseholdDataProbe(MerchantRepository merchants, TagRepository tags) {
        this.merchants = merchants;
        this.tags = tags;
    }

    @Override
    public boolean hasData(UUID householdId) {
        return merchants.any(householdId) || tags.any(householdId);
    }
}
