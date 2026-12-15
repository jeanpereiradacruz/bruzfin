package com.bruzfin.api.catalog.adapter.in.module;

import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.catalog.application.port.out.CategoryRepository;
import com.bruzfin.api.catalog.application.port.out.MerchantRepository;
import com.bruzfin.api.catalog.application.port.out.TagRepository;
import com.bruzfin.api.catalog.application.service.TagService;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.Category;
import com.bruzfin.api.catalog.domain.DefaultCategories;
import com.bruzfin.api.catalog.domain.Merchant;
import com.bruzfin.api.catalog.domain.Tag;
import com.bruzfin.api.catalog.domain.TagName;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;

/** Os cadastros do lar vistos pelos outros módulos. */
@PrimaryAdapter
public final class CatalogDirectoryAdapter implements CatalogDirectory {

    private final CategoryRepository categories;
    private final MerchantRepository merchants;
    private final TagRepository tags;
    private final Clock clock;

    public CatalogDirectoryAdapter(CategoryRepository categories, MerchantRepository merchants, TagRepository tags,
            Clock clock) {
        this.categories = Objects.requireNonNull(categories, "categories");
        this.merchants = Objects.requireNonNull(merchants, "merchants");
        this.tags = Objects.requireNonNull(tags, "tags");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Optional<CategoryRef> category(UUID householdId, UUID categoryId) {
        if (categoryId == null) {
            return Optional.empty();
        }
        return categories.find(householdId, categoryId).map(CatalogDirectoryAdapter::ref);
    }

    @Override
    public List<CategoryRef> categories(UUID householdId) {
        if (categories.count(householdId) == 0) {
            categories.insertMissing(DefaultCategories.forHousehold(householdId, clock.instant()));
        }
        return categories.all(householdId).stream().map(CatalogDirectoryAdapter::ref).toList();
    }

    @Override
    public boolean merchantExists(UUID householdId, UUID merchantId) {
        return merchantId != null && merchants.find(householdId, merchantId).isPresent();
    }

    @Override
    public Optional<MerchantRef> merchantInText(UUID householdId, String bankText) {
        return Merchant.foundIn(merchants.all(householdId), bankText).map(CatalogDirectoryAdapter::ref);
    }

    @Override
    public Optional<MerchantRef> merchant(UUID householdId, UUID merchantId) {
        return merchantId == null ? Optional.empty()
                : merchants.find(householdId, merchantId).map(CatalogDirectoryAdapter::ref);
    }

    private static MerchantRef ref(Merchant m) {
        return new MerchantRef(m.id(), m.name(), m.categoryId(), m.tags().stream().map(TagName::value).toList());
    }

    @Override
    public Map<UUID, String> merchantNames(UUID householdId) {
        Map<UUID, String> names = new HashMap<>();
        merchants.all(householdId).forEach(m -> names.put(m.id(), m.name()));
        return Map.copyOf(names);
    }

    @Override
    public Optional<String> normalizeTag(String typed) {
        try {
            return Optional.of(TagName.of(typed).value());
        } catch (CatalogException e) {
            return Optional.empty();
        }
    }

    @Override
    public Map<String, UUID> ensureTags(UUID householdId, Collection<String> names) {
        Map<String, UUID> ids = new LinkedHashMap<>();
        if (names.isEmpty()) {
            return ids;
        }
        List<TagName> wanted = names.stream().map(TagName::new).distinct().toList();
        tags.all(householdId).forEach(usage -> ids.put(usage.tag().name().value(), usage.tag().id()));
        List<TagName> missing = wanted.stream().filter(name -> !ids.containsKey(name.value())).toList();
        if (!missing.isEmpty() && tags.count(householdId) + missing.size() > TagService.MAX_TAGS) {
            throw new TagLimitReachedException();
        }
        Instant now = clock.instant();
        for (TagName name : missing) {
            Tag tag = Tag.create(householdId, name, now);
            tags.insert(tag);
            ids.put(name.value(), tag.id());
        }
        ids.keySet().retainAll(wanted.stream().map(TagName::value).toList());
        return ids;
    }

    private static CategoryRef ref(Category c) {
        return new CategoryRef(c.id(), c.name(), CategoryRef.Kind.valueOf(c.kind().name()), c.icon().name(),
                c.monthlyLimit());
    }
}
