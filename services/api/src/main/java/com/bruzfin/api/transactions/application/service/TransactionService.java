package com.bruzfin.api.transactions.application.service;

import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.port.in.TransactionFilter;
import com.bruzfin.api.transactions.application.port.in.TransactionUseCases;
import com.bruzfin.api.transactions.application.port.in.TransactionView;
import com.bruzfin.api.transactions.application.port.out.EntryAccounts;
import com.bruzfin.api.transactions.application.port.out.EntryCatalog;
import com.bruzfin.api.transactions.application.port.out.TransactionRepository;
import com.bruzfin.api.transactions.domain.EntryDetails;
import com.bruzfin.api.transactions.domain.EntryVisibility;
import com.bruzfin.api.transactions.domain.TransactionEntry;
import com.bruzfin.api.transactions.domain.TransactionEntry.AccountRef;
import com.bruzfin.api.transactions.domain.TransactionException;
import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Casos de uso dos lançamentos. A transação já abre com o usuário e o lar na Row-Level Security; conta, categoria e
 * estabelecimento são conferidos dentro dela, então só valem os que o usuário vê.
 */
public final class TransactionService implements TransactionUseCases {

    /** O app é usado no Brasil: "hoje" para a validação de data é o de Brasília. */
    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final TransactionRepository entries;
    private final EntryAccounts accounts;
    private final EntryCatalog catalog;
    private final TransactionOperations transactions;
    private final Clock clock;

    public TransactionService(TransactionRepository entries, EntryAccounts accounts, EntryCatalog catalog,
            TransactionOperations transactions, Clock clock) {
        this.entries = Objects.requireNonNull(entries, "entries");
        this.accounts = Objects.requireNonNull(accounts, "accounts");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<TransactionView> list(AccessScope scope, TransactionFilter filter) {
        household(scope);
        if (filter == null || filter.month() == null) {
            throw new TransactionException(Reason.INVALID_MONTH);
        }
        return transactions.execute(status -> entries.list(scope, filter).stream()
                .map(e -> view(e, scope.userId()))
                .toList());
    }

    @Override
    public TransactionView get(AccessScope scope, UUID id) {
        household(scope);
        return transactions.execute(status -> view(require(scope, id), scope.userId()));
    }

    @Override
    public TransactionView create(AccessScope scope, TransactionCommand command) {
        UUID household = household(scope);
        EntryDetails details = details(command);
        return transactions.execute(status -> {
            AccountRef account = checked(scope, household, command.accountId(), details);
            Instant now = clock.instant();
            TransactionEntry entry = TransactionEntry.create(household, account, scope.userId(), details, now);
            entries.insert(entry, tagIds(household, details));
            return view(entry, scope.userId());
        });
    }

    @Override
    public TransactionView update(AccessScope scope, UUID id, TransactionCommand command) {
        UUID household = household(scope);
        EntryDetails details = details(command);
        return transactions.execute(status -> {
            TransactionEntry current = require(scope, id);
            AccountRef account = checked(scope, household, command.accountId(), details);
            TransactionEntry edited = current.edit(account, details, clock.instant());
            entries.update(edited, tagIds(household, details));
            return view(edited, scope.userId());
        });
    }

    @Override
    public void delete(AccessScope scope, UUID id) {
        UUID household = household(scope);
        transactions.executeWithoutResult(status -> entries.delete(household, require(scope, id).id()));
    }

    private AccountRef checked(AccessScope scope, UUID household, UUID accountId, EntryDetails details) {
        AccountRef account = accounts.find(scope, accountId)
                .orElseThrow(() -> new TransactionException(Reason.ACCOUNT_NOT_FOUND));
        catalog.categoryUse(household, details.categoryId())
                .orElseThrow(() -> new TransactionException(Reason.CATEGORY_NOT_FOUND))
                .check(details.direction());
        if (details.merchantId() != null && !catalog.merchantExists(household, details.merchantId())) {
            throw new TransactionException(Reason.MERCHANT_NOT_FOUND);
        }
        return account;
    }

    private Map<String, UUID> tagIds(UUID household, EntryDetails details) {
        return catalog.ensureTags(household, details.tags());
    }

    private EntryDetails details(TransactionCommand command) {
        Objects.requireNonNull(command, "command");
        if (command.accountId() == null) {
            throw new TransactionException(Reason.ACCOUNT_NOT_FOUND);
        }
        if (command.categoryId() == null) {
            throw new TransactionException(Reason.CATEGORY_NOT_FOUND);
        }
        if (command.direction() == null) {
            throw new TransactionException(Reason.CATEGORY_DOES_NOT_MATCH);
        }
        List<String> typed = command.tags() == null ? List.of() : command.tags();
        List<String> tags = typed.stream()
                .map(t -> catalog.normalizeTag(t).orElseThrow(() -> new TransactionException(Reason.INVALID_TAG)))
                .toList();
        return new EntryDetails(command.direction(), command.amount(), command.description(), command.merchantId(),
                command.categoryId(), command.date(), tags).checkDate(LocalDate.now(clock.withZone(ZONE)));
    }

    private TransactionEntry require(AccessScope scope, UUID id) {
        return entries.find(scope, id).orElseThrow(() -> new TransactionException(Reason.NOT_FOUND));
    }

    private static UUID household(AccessScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.household().orElseThrow(() -> new TransactionException(Reason.HOUSEHOLD_NOT_READY));
    }

    private static TransactionView view(TransactionEntry e, UUID userId) {
        EntryDetails d = e.details();
        return new TransactionView(e.id(), e.accountId(), d.direction(), d.amount(), d.description(), d.merchantId(),
                d.categoryId(), d.date(), d.tags(), e.createdBy().equals(userId),
                e.visibility() == EntryVisibility.SHARED);
    }
}
