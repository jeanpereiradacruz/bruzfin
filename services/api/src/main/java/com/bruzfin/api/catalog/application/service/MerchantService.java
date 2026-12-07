package com.bruzfin.api.catalog.application.service;

import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantUseCases;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.port.out.CategoryRepository;
import com.bruzfin.api.catalog.application.port.out.MerchantRepository;
import com.bruzfin.api.catalog.application.port.out.TagRepository;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.catalog.domain.Merchant;
import com.bruzfin.api.catalog.domain.Tag;
import com.bruzfin.api.catalog.domain.TagName;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/** Estabelecimentos do lar. As tags padrão vêm pelo nome e as que ainda não existem são criadas. */
public final class MerchantService implements MerchantUseCases {

    public static final int MAX_MERCHANTS = 2000;
    private static final Collator PT_BR = Collator.getInstance(Locale.of("pt", "BR"));

    private final MerchantRepository merchants;
    private final CategoryRepository categories;
    private final TagRepository tags;
    private final TransactionOperations transactions;
    private final Clock clock;

    public MerchantService(MerchantRepository merchants, CategoryRepository categories, TagRepository tags,
            TransactionOperations transactions, Clock clock) {
        this.merchants = Objects.requireNonNull(merchants, "merchants");
        this.categories = Objects.requireNonNull(categories, "categories");
        this.tags = Objects.requireNonNull(tags, "tags");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<MerchantView> list(AccessScope scope) {
        UUID household = Scopes.household(scope);
        return transactions.execute(status -> merchants.all(household).stream()
                .sorted(Comparator.comparing(Merchant::name, PT_BR))
                .map(MerchantService::view)
                .toList());
    }

    @Override
    public MerchantView create(AccessScope scope, MerchantCommand command) {
        UUID household = Scopes.household(scope);
        List<TagName> tagNames = tagNames(command);
        return transactions.execute(status -> {
            if (merchants.count(household) >= MAX_MERCHANTS) {
                throw new CatalogException(Reason.TOO_MANY_MERCHANTS);
            }
            Instant now = clock.instant();
            Merchant merchant = Merchant.create(household, command.name(), command.statementName(),
                    command.categoryId(), tagNames, now);
            requireCategory(household, merchant.categoryId());
            ensureTags(household, merchant.tags(), now);
            merchants.insert(merchant);
            return view(merchant);
        });
    }

    @Override
    public MerchantView update(AccessScope scope, UUID merchantId, MerchantCommand command) {
        UUID household = Scopes.household(scope);
        List<TagName> tagNames = tagNames(command);
        return transactions.execute(status -> {
            Instant now = clock.instant();
            Merchant edited = require(household, merchantId)
                    .edit(command.name(), command.statementName(), command.categoryId(), tagNames, now);
            requireCategory(household, edited.categoryId());
            ensureTags(household, edited.tags(), now);
            merchants.update(edited);
            return view(edited);
        });
    }

    @Override
    public void delete(AccessScope scope, UUID merchantId) {
        UUID household = Scopes.household(scope);
        transactions.executeWithoutResult(status -> merchants.delete(household, require(household, merchantId).id()));
    }

    private Merchant require(UUID household, UUID merchantId) {
        return merchants.find(household, merchantId)
                .orElseThrow(() -> new CatalogException(Reason.MERCHANT_NOT_FOUND));
    }

    private void requireCategory(UUID household, UUID categoryId) {
        if (categories.find(household, categoryId).isEmpty()) {
            throw new CatalogException(Reason.CATEGORY_NOT_FOUND);
        }
    }

    private void ensureTags(UUID household, List<TagName> wanted, Instant now) {
        if (wanted.isEmpty()) {
            return;
        }
        Set<TagName> missing = new HashSet<>(wanted);
        tags.existing(household, wanted).forEach(missing::remove);
        if (missing.isEmpty()) {
            return;
        }
        if (tags.count(household) + missing.size() > TagService.MAX_TAGS) {
            throw new CatalogException(Reason.TOO_MANY_TAGS);
        }
        wanted.stream().filter(missing::contains).forEach(name -> tags.insert(Tag.create(household, name, now)));
    }

    private static List<TagName> tagNames(MerchantCommand command) {
        Objects.requireNonNull(command, "command");
        if (command.categoryId() == null) {
            throw new CatalogException(Reason.CATEGORY_NOT_FOUND);
        }
        List<String> typed = command.tags() == null ? List.of() : command.tags();
        return typed.stream().map(TagName::of).distinct().toList();
    }

    private static MerchantView view(Merchant m) {
        return new MerchantView(m.id(), m.name(), m.statementName(), m.categoryId(),
                m.tags().stream().map(TagName::value).toList());
    }
}
