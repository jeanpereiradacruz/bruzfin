package com.bruzfin.api.catalog.application.service;

import com.bruzfin.api.catalog.application.port.out.CategoryRepository;
import com.bruzfin.api.catalog.application.port.out.MerchantRepository;
import com.bruzfin.api.catalog.application.port.out.TagRepository;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.catalog.domain.Category;
import com.bruzfin.api.catalog.domain.Merchant;
import com.bruzfin.api.catalog.domain.Tag;
import com.bruzfin.api.catalog.domain.TagName;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Cadastros em memória com as mesmas restrições de nome único do banco. */
final class InMemoryCatalog {

    final Map<UUID, Category> categories = new LinkedHashMap<>();
    final Map<UUID, Merchant> merchants = new LinkedHashMap<>();
    final Map<UUID, Tag> tags = new LinkedHashMap<>();

    final CategoryRepository categoryRepository = new CategoryRepository() {
        @Override
        public List<Category> all(UUID householdId) {
            return categories.values().stream().filter(c -> c.householdId().equals(householdId)).toList();
        }

        @Override
        public Optional<Category> find(UUID householdId, UUID id) {
            return Optional.ofNullable(categories.get(id)).filter(c -> c.householdId().equals(householdId));
        }

        @Override
        public int count(UUID householdId) {
            return all(householdId).size();
        }

        @Override
        public void insert(Category category) {
            if (nameTaken(category)) {
                throw new CatalogException(Reason.CATEGORY_NAME_TAKEN);
            }
            categories.put(category.id(), category);
        }

        @Override
        public void insertMissing(List<Category> list) {
            list.stream().filter(c -> !nameTaken(c)).forEach(c -> categories.put(c.id(), c));
        }

        @Override
        public void update(Category category) {
            if (nameTaken(category)) {
                throw new CatalogException(Reason.CATEGORY_NAME_TAKEN);
            }
            categories.put(category.id(), category);
        }

        @Override
        public void delete(UUID householdId, UUID id) {
            categories.remove(id);
        }

        private boolean nameTaken(Category category) {
            return categories.values().stream().anyMatch(c -> c.householdId().equals(category.householdId())
                    && !c.id().equals(category.id()) && c.name().equalsIgnoreCase(category.name()));
        }
    };

    final MerchantRepository merchantRepository = new MerchantRepository() {
        @Override
        public List<Merchant> all(UUID householdId) {
            return merchants.values().stream().filter(m -> m.householdId().equals(householdId)).toList();
        }

        @Override
        public Optional<Merchant> find(UUID householdId, UUID id) {
            return Optional.ofNullable(merchants.get(id)).filter(m -> m.householdId().equals(householdId));
        }

        @Override
        public int count(UUID householdId) {
            return all(householdId).size();
        }

        @Override
        public boolean any(UUID householdId) {
            return count(householdId) > 0;
        }

        @Override
        public void insert(Merchant merchant) {
            save(merchant);
        }

        @Override
        public void update(Merchant merchant) {
            save(merchant);
        }

        private void save(Merchant merchant) {
            for (Merchant other : all(merchant.householdId())) {
                if (other.id().equals(merchant.id())) {
                    continue;
                }
                if (other.name().equalsIgnoreCase(merchant.name())) {
                    throw new CatalogException(Reason.MERCHANT_NAME_TAKEN);
                }
                if (merchant.statementKey() != null && merchant.statementKey().equals(other.statementKey())) {
                    throw new CatalogException(Reason.STATEMENT_NAME_TAKEN);
                }
            }
            merchants.put(merchant.id(), merchant);
        }

        @Override
        public void delete(UUID householdId, UUID id) {
            merchants.remove(id);
        }

        @Override
        public Map<UUID, Integer> countByCategory(UUID householdId) {
            Map<UUID, Integer> counts = new HashMap<>();
            all(householdId).forEach(m -> counts.merge(m.categoryId(), 1, Integer::sum));
            return counts;
        }

        @Override
        public void moveCategory(UUID householdId, UUID from, UUID to) {
            all(householdId).stream().filter(m -> m.categoryId().equals(from)).toList()
                    .forEach(m -> merchants.put(m.id(), new Merchant(m.id(), m.householdId(), m.name(),
                            m.statementName(), to, m.tags(), m.createdAt(), m.updatedAt())));
        }
    };

    final TagRepository tagRepository = new TagRepository() {
        @Override
        public List<Usage> all(UUID householdId) {
            return tags.values().stream().filter(t -> t.householdId().equals(householdId))
                    .map(t -> new Usage(t, usage(t)))
                    .sorted(Comparator.comparingInt(Usage::usage).reversed()
                            .thenComparing(u -> u.tag().name().value()))
                    .toList();
        }

        @Override
        public Optional<Usage> find(UUID householdId, UUID id) {
            return all(householdId).stream().filter(u -> u.tag().id().equals(id)).findFirst();
        }

        @Override
        public List<TagName> existing(UUID householdId, Collection<TagName> names) {
            return all(householdId).stream().map(u -> u.tag().name()).filter(names::contains).toList();
        }

        @Override
        public int count(UUID householdId) {
            return all(householdId).size();
        }

        @Override
        public boolean any(UUID householdId) {
            return count(householdId) > 0;
        }

        @Override
        public void insert(Tag tag) {
            checkName(tag);
            tags.put(tag.id(), tag);
        }

        @Override
        public void rename(Tag tag) {
            checkName(tag);
            Tag old = tags.put(tag.id(), tag);
            merchants.values().stream().filter(m -> m.tags().contains(old.name())).toList()
                    .forEach(m -> merchants.put(m.id(), withTags(m, m.tags().stream()
                            .map(n -> n.equals(old.name()) ? tag.name() : n).toList())));
        }

        @Override
        public void delete(UUID householdId, UUID id) {
            Tag removed = tags.remove(id);
            merchants.values().stream().filter(m -> m.tags().contains(removed.name())).toList()
                    .forEach(m -> merchants.put(m.id(), withTags(m, m.tags().stream()
                            .filter(n -> !n.equals(removed.name())).toList())));
        }

        private void checkName(Tag tag) {
            if (tags.values().stream().anyMatch(t -> t.householdId().equals(tag.householdId())
                    && !t.id().equals(tag.id()) && t.name().equals(tag.name()))) {
                throw new CatalogException(Reason.TAG_NAME_TAKEN);
            }
        }

        private int usage(Tag tag) {
            return (int) merchants.values().stream().filter(m -> m.tags().contains(tag.name())).count();
        }
    };

    private static Merchant withTags(Merchant m, List<TagName> names) {
        return new Merchant(m.id(), m.householdId(), m.name(), m.statementName(), m.categoryId(), names,
                m.createdAt(), m.updatedAt());
    }

    Category category(String name) {
        return categories.values().stream().filter(c -> Objects.equals(c.name(), name)).findFirst().orElseThrow();
    }
}
