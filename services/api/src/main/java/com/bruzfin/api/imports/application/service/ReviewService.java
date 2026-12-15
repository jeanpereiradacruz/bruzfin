package com.bruzfin.api.imports.application.service;

import com.bruzfin.api.imports.application.port.in.ConfirmCommand;
import com.bruzfin.api.imports.application.port.in.IncomingItem;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases;
import com.bruzfin.api.imports.application.port.out.ReviewRepository;
import com.bruzfin.api.imports.application.port.out.ReviewSources;
import com.bruzfin.api.imports.application.port.out.ReviewSources.Account;
import com.bruzfin.api.imports.application.port.out.ReviewSources.Merchant;
import com.bruzfin.api.imports.domain.BankText;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.ImportsException.Reason;
import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.Suggestion;
import com.bruzfin.api.imports.domain.SuggestionRule;
import com.bruzfin.api.imports.domain.SuggestionRule.SuggestionRequest;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Fila "Para revisar". Sugestão em cadeia: estabelecimento com o nome no extrato no texto, depois a última
 * confirmação com o mesmo texto. Duplicidade: lançamento ou item de outra origem na mesma conta, direção e valor,
 * até 3 dias de diferença, que ainda não tenha par.
 */
public final class ReviewService implements ReviewUseCases {

    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    /** Bancos lançam a compra no dia, no seguinte ou no fim de semana depois: até 3 dias ainda é a mesma. */
    public static final int DUPLICATE_DAYS = 3;

    private final ReviewRepository items;
    private final ReviewSources sources;
    private final TransactionOperations transactions;
    private final Clock clock;

    public ReviewService(ReviewRepository items, ReviewSources sources, TransactionOperations transactions,
            Clock clock) {
        this.items = Objects.requireNonNull(items, "items");
        this.sources = Objects.requireNonNull(sources, "sources");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<ReviewItem> pending(AccessScope scope) {
        household(scope);
        return transactions.execute(status -> items.pending(scope));
    }

    @Override
    public AddResult add(AccessScope scope, ReviewOrigin origin, List<IncomingItem> incoming) {
        UUID household = household(scope);
        Objects.requireNonNull(origin, "origin");
        if (incoming == null || incoming.size() > MAX_ITEMS) {
            throw new ImportsException(Reason.TOO_MANY_ITEMS);
        }
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        return transactions.execute(status -> {
            List<ReviewItem> created = new ArrayList<>();
            int repeated = 0;
            for (IncomingItem in : incoming) {
                Account account = sources.account(scope, in.accountId())
                        .orElseThrow(() -> new ImportsException(Reason.ACCOUNT_NOT_FOUND));
                String text = BankText.clean(in.bankText());
                Suggestion suggestion = suggest(scope, household, text, in.income());
                UUID duplicateEntry = null;
                UUID duplicateItem = null;
                if (in.amount() != null && in.date() != null) {
                    duplicateEntry = unclaimedEntry(scope, in);
                    if (duplicateEntry == null) {
                        duplicateItem = items.pendingTwin(scope, origin, in.accountId(), in.income(), in.amount(),
                                in.date(), DUPLICATE_DAYS).orElse(null);
                    }
                }
                ReviewItem item = ReviewItem.create(in.accountId(), origin, fingerprint(origin, in.sourceKey()),
                        in.income(), in.amount(), in.date(), text, suggestion, duplicateEntry, duplicateItem,
                        scope.userId(), today, clock.instant());
                if (items.insert(scope, item, account.shared(), account.ownerId())) {
                    created.add(item);
                } else {
                    repeated++;
                }
            }
            return new AddResult(created, repeated);
        });
    }

    @Override
    public UUID confirm(AccessScope scope, UUID id, ConfirmCommand command) {
        UUID household = household(scope);
        ConfirmCommand changes = command == null ? ConfirmCommand.AS_SUGGESTED : command;
        return transactions.execute(status -> {
            ReviewItem item = items.find(scope, id).orElseThrow(() -> new ImportsException(Reason.ITEM_NOT_FOUND));
            item.requirePending();
            Suggestion suggested = item.suggestion();
            UUID merchantId = changes.merchantId() != null ? changes.merchantId() : suggested.merchantId();
            UUID categoryId = changes.categoryId() != null ? changes.categoryId() : suggested.categoryId();
            List<String> tags = changes.tags() != null ? changes.tags() : suggested.tags();
            if (categoryId == null) {
                throw new ImportsException(Reason.CATEGORY_REQUIRED);
            }
            Optional<Merchant> merchant = sources.merchant(household, merchantId);
            String description = changes.description() != null && !changes.description().isBlank()
                    ? changes.description()
                    : merchant.map(Merchant::name).orElseGet(() -> BankText.description(item.bankText()));
            UUID entryId;
            try {
                entryId = sources.record(scope, new ReviewSources.NewEntry(item.accountId(), item.income(),
                        item.amount(), description, merchant.map(Merchant::id).orElse(null), categoryId,
                        item.date(), tags));
            } catch (ReviewSources.Rejected e) {
                throw new ImportsException(Reason.ENTRY_REJECTED, e.getMessage());
            }
            items.markConfirmed(scope, id, new Suggestion(suggested.source(), merchant.map(Merchant::id).orElse(null),
                    categoryId, tags), entryId, scope.userId(), clock.instant());
            return entryId;
        });
    }

    @Override
    public BulkResult confirmAll(AccessScope scope, List<UUID> ids) {
        household(scope);
        if (ids == null || ids.size() > MAX_ITEMS) {
            throw new ImportsException(Reason.TOO_MANY_ITEMS);
        }
        List<UUID> confirmed = new ArrayList<>();
        List<UUID> skipped = new ArrayList<>();
        for (UUID id : ids.stream().distinct().toList()) {
            // Um de cada vez: o que falhar não desfaz os outros.
            Optional<ReviewItem> item = transactions.execute(status -> items.find(scope, id));
            if (item.isEmpty() || item.get().duplicate() || item.get().suggestion().categoryId() == null) {
                skipped.add(id);
                continue;
            }
            try {
                confirm(scope, id, ConfirmCommand.AS_SUGGESTED);
                confirmed.add(id);
            } catch (ImportsException e) {
                skipped.add(id);
            }
        }
        return new BulkResult(confirmed, skipped);
    }

    @Override
    public void ignore(AccessScope scope, UUID id) {
        household(scope);
        transactions.executeWithoutResult(status -> {
            ReviewItem item = items.find(scope, id).orElseThrow(() -> new ImportsException(Reason.ITEM_NOT_FOUND));
            item.requirePending();
            items.markIgnored(scope, id, scope.userId(), clock.instant());
        });
    }

    private Suggestion suggest(AccessScope scope, UUID household, String text, boolean income) {
        List<SuggestionRule> rules = List.of(
                request -> sources.merchantInText(household, request.bankText())
                        .filter(m -> sources.categoryFits(household, m.categoryId(), request.income()))
                        .map(m -> new Suggestion(Suggestion.Source.STATEMENT, m.id(), m.categoryId(), m.tags())),
                request -> items.lastConfirmed(scope, request.textKey(), request.income()));
        return SuggestionRule.chain(rules, new SuggestionRequest(text, BankText.key(text), income));
    }

    private UUID unclaimedEntry(AccessScope scope, IncomingItem in) {
        List<UUID> matches = sources.matchingEntries(scope, in.accountId(), in.income(), in.amount(), in.date(),
                DUPLICATE_DAYS);
        if (matches.isEmpty()) {
            return null;
        }
        Set<UUID> claimed = items.claimedEntries(scope, matches);
        return matches.stream().filter(m -> !claimed.contains(m)).findFirst().orElse(null);
    }

    /** Identificador da origem sem guardar o texto dela: SHA-256 de origem + chave. */
    static String fingerprint(ReviewOrigin origin, String sourceKey) {
        if (sourceKey == null || sourceKey.isBlank() || sourceKey.length() > 512) {
            throw new ImportsException(Reason.INVALID_TEXT);
        }
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest((origin + ":" + sourceKey).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static UUID household(AccessScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.household().orElseThrow(() -> new ImportsException(Reason.HOUSEHOLD_NOT_READY));
    }
}
