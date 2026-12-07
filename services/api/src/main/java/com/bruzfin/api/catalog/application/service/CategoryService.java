package com.bruzfin.api.catalog.application.service;

import com.bruzfin.api.catalog.CategoryEntries;
import com.bruzfin.api.catalog.application.port.in.CategoryCommand;
import com.bruzfin.api.catalog.application.port.in.CategoryUseCases;
import com.bruzfin.api.catalog.application.port.in.CategoryView;
import com.bruzfin.api.catalog.application.port.out.CategoryRepository;
import com.bruzfin.api.catalog.application.port.out.MerchantRepository;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.catalog.domain.Category;
import com.bruzfin.api.catalog.domain.DefaultCategories;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.text.Collator;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Categorias do lar. O lar ganha as categorias padrão na primeira listagem (vale também para os lares criados
 * antes deste módulo). Sempre sobra ao menos uma categoria de cada tipo, para os lançamentos terem destino.
 * Excluir move os estabelecimentos e os lançamentos para a categoria escolhida; o tipo de uma categoria com
 * lançamentos não muda (uma saída não pode virar entrada).
 */
public final class CategoryService implements CategoryUseCases {

    public static final int MAX_CATEGORIES = 100;
    private static final Collator PT_BR = Collator.getInstance(Locale.of("pt", "BR"));

    private final CategoryRepository categories;
    private final MerchantRepository merchants;
    private final List<CategoryEntries> entries;
    private final TransactionOperations transactions;
    private final Clock clock;

    public CategoryService(CategoryRepository categories, MerchantRepository merchants,
            TransactionOperations transactions, Clock clock) {
        this(categories, merchants, List.of(), transactions, clock);
    }

    public CategoryService(CategoryRepository categories, MerchantRepository merchants, List<CategoryEntries> entries,
            TransactionOperations transactions, Clock clock) {
        this.categories = Objects.requireNonNull(categories, "categories");
        this.merchants = Objects.requireNonNull(merchants, "merchants");
        this.entries = List.copyOf(entries);
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<CategoryView> list(AccessScope scope) {
        UUID household = Scopes.household(scope);
        return transactions.execute(status -> {
            if (categories.count(household) == 0) {
                categories.insertMissing(DefaultCategories.forHousehold(household, clock.instant()));
            }
            Map<UUID, Integer> counts = merchants.countByCategory(household);
            return categories.all(household).stream()
                    .sorted(Comparator.comparing(Category::kind).thenComparing(Category::name, PT_BR))
                    .map(c -> view(c, counts.getOrDefault(c.id(), 0)))
                    .toList();
        });
    }

    @Override
    public CategoryView create(AccessScope scope, CategoryCommand command) {
        UUID household = Scopes.household(scope);
        Objects.requireNonNull(command, "command");
        return transactions.execute(status -> {
            if (categories.count(household) >= MAX_CATEGORIES) {
                throw new CatalogException(Reason.TOO_MANY_CATEGORIES);
            }
            Category category = Category.create(household, command.name(), command.kind(), command.icon(),
                    command.monthlyLimit(), clock.instant());
            categories.insert(category);
            return view(category, 0);
        });
    }

    @Override
    public CategoryView update(AccessScope scope, UUID categoryId, CategoryCommand command) {
        UUID household = Scopes.household(scope);
        Objects.requireNonNull(command, "command");
        return transactions.execute(status -> {
            Category current = require(household, categoryId);
            if (command.kind() != current.kind()) {
                if (othersOfKind(household, current).isEmpty()) {
                    throw new CatalogException(Reason.LAST_CATEGORY_OF_KIND);
                }
                if (entries.stream().anyMatch(e -> e.count(household, current.id()) > 0)) {
                    throw new CatalogException(Reason.CATEGORY_KIND_IN_USE);
                }
            }
            Category edited = current.edit(command.name(), command.kind(), command.icon(), command.monthlyLimit(),
                    clock.instant());
            categories.update(edited);
            return view(edited, merchants.countByCategory(household).getOrDefault(edited.id(), 0));
        });
    }

    @Override
    public void delete(AccessScope scope, UUID categoryId, UUID moveTo) {
        UUID household = Scopes.household(scope);
        transactions.executeWithoutResult(status -> {
            Category current = require(household, categoryId);
            List<Category> others = othersOfKind(household, current);
            if (others.isEmpty()) {
                throw new CatalogException(Reason.LAST_CATEGORY_OF_KIND);
            }
            if (moveTo == null) {
                throw new CatalogException(Reason.REPLACEMENT_REQUIRED);
            }
            if (others.stream().noneMatch(c -> c.id().equals(moveTo))) {
                throw new CatalogException(Reason.INVALID_REPLACEMENT);
            }
            merchants.moveCategory(household, current.id(), moveTo);
            entries.forEach(e -> e.move(household, current.id(), moveTo));
            categories.delete(household, current.id());
        });
    }

    private Category require(UUID household, UUID categoryId) {
        return categories.find(household, categoryId)
                .orElseThrow(() -> new CatalogException(Reason.CATEGORY_NOT_FOUND));
    }

    private List<Category> othersOfKind(UUID household, Category category) {
        return categories.all(household).stream()
                .filter(c -> c.kind() == category.kind() && !c.id().equals(category.id()))
                .toList();
    }

    private static CategoryView view(Category c, int merchantCount) {
        return new CategoryView(c.id(), c.name(), c.kind(), c.icon(), c.monthlyLimit(), merchantCount);
    }
}
