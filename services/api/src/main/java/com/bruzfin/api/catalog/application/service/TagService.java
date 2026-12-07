package com.bruzfin.api.catalog.application.service;

import com.bruzfin.api.catalog.application.port.in.TagUseCases;
import com.bruzfin.api.catalog.application.port.in.TagView;
import com.bruzfin.api.catalog.application.port.out.TagRepository;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.catalog.domain.Tag;
import com.bruzfin.api.catalog.domain.TagName;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

public final class TagService implements TagUseCases {

    public static final int MAX_TAGS = 500;

    private final TagRepository tags;
    private final TransactionOperations transactions;
    private final Clock clock;

    public TagService(TagRepository tags, TransactionOperations transactions, Clock clock) {
        this.tags = Objects.requireNonNull(tags, "tags");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<TagView> list(AccessScope scope) {
        UUID household = Scopes.household(scope);
        return transactions.execute(status -> tags.all(household).stream().map(TagService::view).toList());
    }

    @Override
    public TagView create(AccessScope scope, String name) {
        UUID household = Scopes.household(scope);
        TagName tagName = TagName.of(name);
        return transactions.execute(status -> {
            if (tags.count(household) >= MAX_TAGS) {
                throw new CatalogException(Reason.TOO_MANY_TAGS);
            }
            Tag tag = Tag.create(household, tagName, clock.instant());
            tags.insert(tag);
            return view(new TagRepository.Usage(tag, 0));
        });
    }

    @Override
    public TagView rename(AccessScope scope, UUID tagId, String name) {
        UUID household = Scopes.household(scope);
        TagName tagName = TagName.of(name);
        return transactions.execute(status -> {
            TagRepository.Usage current = require(household, tagId);
            Tag renamed = current.tag().rename(tagName);
            tags.rename(renamed);
            return view(new TagRepository.Usage(renamed, current.usage()));
        });
    }

    @Override
    public void delete(AccessScope scope, UUID tagId) {
        UUID household = Scopes.household(scope);
        transactions.executeWithoutResult(status -> tags.delete(household, require(household, tagId).tag().id()));
    }

    private TagRepository.Usage require(UUID household, UUID tagId) {
        return tags.find(household, tagId).orElseThrow(() -> new CatalogException(Reason.TAG_NOT_FOUND));
    }

    private static TagView view(TagRepository.Usage usage) {
        return new TagView(usage.tag().id(), usage.tag().name().value(), usage.usage());
    }
}
