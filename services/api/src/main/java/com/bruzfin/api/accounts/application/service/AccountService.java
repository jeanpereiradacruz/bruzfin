package com.bruzfin.api.accounts.application.service;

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
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Casos de uso de contas e cartões. A transação já abre com o usuário e o lar na Row-Level Security,
 * então o repositório só devolve o que o usuário pode ver.
 */
public final class AccountService implements ListAccountsUseCase, GetAccountUseCase, CreateAccountUseCase,
        UpdateAccountUseCase, DeleteAccountUseCase {

    public static final int MAX_ACCOUNTS = 50;

    private final AccountRepository accounts;
    private final TransactionOperations transactions;
    private final Clock clock;

    public AccountService(AccountRepository accounts, TransactionOperations transactions, Clock clock) {
        this.accounts = Objects.requireNonNull(accounts, "accounts");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<AccountView> list(AccessScope scope) {
        household(scope);
        return transactions.execute(status -> accounts.visible(scope).stream()
                .map(a -> view(a, scope.userId()))
                .toList());
    }

    @Override
    public AccountView get(AccessScope scope, UUID accountId) {
        household(scope);
        return transactions.execute(status -> view(require(scope, accountId), scope.userId()));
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
            return view(account, scope.userId());
        });
    }

    @Override
    public AccountView update(AccessScope scope, UUID accountId, AccountCommand command) {
        household(scope);
        AccountDraft draft = draft(command);
        return transactions.execute(status -> {
            Account edited = require(scope, accountId).edit(draft, scope.userId(), clock.instant());
            checkPayment(scope, edited);
            accounts.update(edited);
            return view(edited, scope.userId());
        });
    }

    @Override
    public void delete(AccessScope scope, UUID accountId) {
        household(scope);
        transactions.executeWithoutResult(status -> accounts.delete(require(scope, accountId).id()));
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
        if (account.card() == null) {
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
            if (command.creditLimit() == null || command.closingDay() == null || command.dueDay() == null
                    || command.paymentAccountId() == null) {
                throw new AccountException(Reason.CARD_TERMS_REQUIRED);
            }
            card = new CardTerms(command.creditLimit(), command.closingDay(), command.dueDay(),
                    new AccountId(command.paymentAccountId()));
        }
        return new AccountDraft(command.type(), name, command.visibility(), command.includeInTotal(),
                command.currentBalance(), card);
    }

    private static AccountView view(Account account, UUID userId) {
        CardTerms card = account.card();
        return new AccountView(account.id().value(), account.type(), account.name().value(), account.visibility(),
                account.ownedBy(userId), account.includeInTotal(), account.currentBalance(),
                card == null ? null : card.creditLimit(), card == null ? null : card.closingDay(),
                card == null ? null : card.dueDay(), card == null ? null : card.paymentAccountId().value());
    }
}
