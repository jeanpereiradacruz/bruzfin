package com.bruzfin.api.accounts.application.service;

import com.bruzfin.api.accounts.AccountMovements;
import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.port.in.CreateAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.DeleteAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.GetAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.ListAccountsUseCase;
import com.bruzfin.api.accounts.application.port.in.UpdateAccountUseCase;
import com.bruzfin.api.accounts.application.port.out.AccountRepository;
import com.bruzfin.api.accounts.domain.Account;
import com.bruzfin.api.accounts.domain.AccountDraft;
import com.bruzfin.api.accounts.domain.AccountException;
import com.bruzfin.api.accounts.domain.AccountException.Reason;
import com.bruzfin.api.accounts.domain.AccountId;
import com.bruzfin.api.accounts.domain.AccountName;
import com.bruzfin.api.accounts.domain.CardTerms;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Casos de uso de contas e cartões. A transação já abre com o usuário e o lar na Row-Level Security,
 * então o repositório só devolve o que o usuário pode ver.
 *
 * <p>Saldo atual = saldo guardado na conta + entradas − saídas dos lançamentos ({@link AccountMovements}). Quando o
 * usuário corrige o "Saldo atual" no formulário, guarda-se a diferença, e os lançamentos continuam somando.
 */
public final class AccountService implements ListAccountsUseCase, GetAccountUseCase, CreateAccountUseCase,
        UpdateAccountUseCase, DeleteAccountUseCase {

    public static final int MAX_ACCOUNTS = 50;

    private final AccountRepository accounts;
    private final List<AccountMovements> movements;
    private final TransactionOperations transactions;
    private final Clock clock;

    public AccountService(AccountRepository accounts, TransactionOperations transactions, Clock clock) {
        this(accounts, List.of(), transactions, clock);
    }

    public AccountService(AccountRepository accounts, List<AccountMovements> movements,
            TransactionOperations transactions, Clock clock) {
        this.accounts = Objects.requireNonNull(accounts, "accounts");
        this.movements = List.copyOf(movements);
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<AccountView> list(AccessScope scope) {
        UUID household = household(scope);
        return transactions.execute(status -> {
            List<Account> visible = accounts.visible(scope);
            Map<UUID, BigDecimal> net = net(household, visible.stream().map(a -> a.id().value()).toList());
            return visible.stream().map(a -> view(a, scope.userId(), net)).toList();
        });
    }

    @Override
    public AccountView get(AccessScope scope, UUID accountId) {
        UUID household = household(scope);
        return transactions.execute(status -> {
            Account account = require(scope, accountId);
            return view(account, scope.userId(), net(household, List.of(account.id().value())));
        });
    }

    @Override
    public AccountView create(AccessScope scope, AccountCommand command) {
        UUID household = household(scope);
        AccountDraft draft = draft(command);
        return transactions.execute(status -> {
            if (accounts.countVisible(scope) >= MAX_ACCOUNTS) {
                throw new AccountException(Reason.TOO_MANY_ACCOUNTS);
            }
            Account account = Account.create(draft, household, scope.userId(), clock.instant());
            checkPayment(scope, account);
            accounts.insert(account);
            return view(account, scope.userId(), Map.of());
        });
    }

    @Override
    public AccountView update(AccessScope scope, UUID accountId, AccountCommand command) {
        UUID household = household(scope);
        AccountDraft typed = draft(command);
        return transactions.execute(status -> {
            Account current = require(scope, accountId);
            Map<UUID, BigDecimal> net = net(household, List.of(current.id().value()));
            Account edited = current.edit(stored(typed, net.get(current.id().value())), scope.userId(),
                    clock.instant());
            checkPayment(scope, edited);
            accounts.update(edited);
            return view(edited, scope.userId(), net);
        });
    }

    @Override
    public void delete(AccessScope scope, UUID accountId) {
        household(scope);
        transactions.executeWithoutResult(status -> accounts.delete(require(scope, accountId).id()));
    }

    private Map<UUID, BigDecimal> net(UUID household, Collection<UUID> accountIds) {
        if (movements.isEmpty() || accountIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, BigDecimal> total = new HashMap<>();
        movements.forEach(m -> m.net(household, accountIds).forEach((id, value) -> total.merge(id, value, BigDecimal::add)));
        return total;
    }

    /** O usuário digita o saldo atual; a conta guarda esse valor menos o que os lançamentos já somam. */
    private static AccountDraft stored(AccountDraft typed, BigDecimal net) {
        if (typed.balance() == null || net == null || net.signum() == 0) {
            return typed;
        }
        return new AccountDraft(typed.type(), typed.name(), typed.visibility(), typed.includeInTotal(),
                typed.balance().subtract(net), typed.card());
    }

    private static UUID household(AccessScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.household().orElseThrow(() -> new AccountException(Reason.HOUSEHOLD_NOT_READY));
    }

    private Account require(AccessScope scope, UUID accountId) {
        return accounts.find(scope, new AccountId(accountId)).orElseThrow(() -> new AccountException(Reason.NOT_FOUND));
    }

    /** A conta que paga a fatura precisa estar visível para o usuário e para todos que veem o cartão. */
    private void checkPayment(AccessScope scope, Account account) {
        if (account.card() == null || account.card().paymentAccountId() == null) {
            return;
        }
        Account payer = accounts.find(scope, account.card().paymentAccountId())
                .orElseThrow(() -> new AccountException(Reason.INVALID_PAYMENT_ACCOUNT));
        payer.checkCanPay(account.visibility(), account.ownerId());
    }

    private static AccountDraft draft(AccountCommand command) {
        Objects.requireNonNull(command, "command");
        AccountName name = new AccountName(command.name() == null ? "" : command.name());
        CardTerms card = null;
        if (command.type() != null && command.type().isCard()) {
            if (command.creditLimit() == null || command.closingDay() == null || command.dueDay() == null) {
                throw new AccountException(Reason.CARD_TERMS_REQUIRED);
            }
            card = new CardTerms(command.creditLimit(), command.closingDay(), command.dueDay(),
                    command.paymentAccountId() == null ? null : new AccountId(command.paymentAccountId()));
        }
        return new AccountDraft(command.type(), name, command.visibility(), command.includeInTotal(),
                command.currentBalance(), card);
    }

    private static AccountView view(Account account, UUID userId, Map<UUID, BigDecimal> net) {
        CardTerms card = account.card();
        BigDecimal balance = account.currentBalance();
        if (balance != null) {
            balance = balance.add(net.getOrDefault(account.id().value(), BigDecimal.ZERO));
        }
        return new AccountView(account.id().value(), account.type(), account.name().value(), account.visibility(),
                account.ownedBy(userId), account.includeInTotal(), balance,
                card == null ? null : card.creditLimit(), card == null ? null : card.closingDay(),
                card == null ? null : card.dueDay(), card == null ? null : card.payment().map(AccountId::value).orElse(null));
    }
}
