package com.bruzfin.api.accounts.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.domain.AccountException;
import com.bruzfin.api.accounts.domain.AccountException.Reason;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

@DisplayName("Casos de uso de contas")
class AccountServiceTest {

    private static final UUID HOUSEHOLD = UUID.randomUUID();
    private static final AccessScope OWNER = new AccessScope(UUID.randomUUID(), HOUSEHOLD);
    private static final AccessScope MEMBER = new AccessScope(UUID.randomUUID(), HOUSEHOLD);
    private static final AccessScope STRANGER = new AccessScope(UUID.randomUUID(), UUID.randomUUID());

    private final InMemoryAccounts accounts = new InMemoryAccounts();
    private final AccountService service = new AccountService(accounts, TransactionOperations.withoutTransaction(),
            Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), ZoneOffset.UTC));

    private static AccountCommand checking(String name, Visibility visibility, String balance) {
        return new AccountCommand(AccountType.CHECKING, name, visibility, true, new BigDecimal(balance), null, null,
                null, null);
    }

    private static AccountCommand card(Visibility visibility, UUID payer) {
        return new AccountCommand(AccountType.CREDIT_CARD, "Cartão", visibility, true, null, new BigDecimal("5000"),
                10, 17, payer);
    }

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AccountException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Test
    @DisplayName("cria conta com o usuário como dono e lista só as visíveis para cada um")
    void createsAndListsByVisibility() {
        AccountView shared = service.create(OWNER, checking("Conta da casa", Visibility.SHARED, "5420.18"));
        AccountView mine = service.create(OWNER, checking("Reserva", Visibility.PRIVATE, "100"));

        assertThat(shared.ownedByMe()).isTrue();
        assertThat(shared.currentBalance()).hasToString("5420.18");
        assertThat(service.list(OWNER)).extracting(AccountView::id).containsExactly(shared.id(), mine.id());
        assertThat(service.list(MEMBER)).extracting(AccountView::id).containsExactly(shared.id());
        assertThat(service.list(MEMBER).getFirst().ownedByMe()).isFalse();
        assertThat(service.list(STRANGER)).isEmpty();
        fails(() -> service.get(MEMBER, mine.id()), Reason.NOT_FOUND);
        fails(() -> service.get(STRANGER, shared.id()), Reason.NOT_FOUND);
    }

    @Test
    @DisplayName("sem lar ainda, recusa com HOUSEHOLD_NOT_READY")
    void requiresHousehold() {
        AccessScope noHousehold = new AccessScope(UUID.randomUUID(), null);
        fails(() -> service.list(noHousehold), Reason.HOUSEHOLD_NOT_READY);
        fails(() -> service.create(noHousehold, checking("X", Visibility.SHARED, "0")), Reason.HOUSEHOLD_NOT_READY);
    }

    @Test
    @DisplayName("membro edita a compartilhada, mas só o dono muda a visibilidade; privada de outro não é encontrada")
    void editingRules() {
        AccountView shared = service.create(OWNER, checking("Conta", Visibility.SHARED, "10"));
        AccountView mine = service.create(OWNER, checking("Minha", Visibility.PRIVATE, "10"));

        AccountView edited = service.update(MEMBER, shared.id(), checking("Conta da casa", Visibility.SHARED, "20"));
        assertThat(edited.name()).isEqualTo("Conta da casa");
        assertThat(edited.ownedByMe()).isFalse();
        fails(() -> service.update(MEMBER, shared.id(), checking("Conta", Visibility.PRIVATE, "20")),
                Reason.VISIBILITY_OWNER_ONLY);
        fails(() -> service.update(MEMBER, mine.id(), checking("Minha", Visibility.PRIVATE, "1")), Reason.NOT_FOUND);
        fails(() -> service.delete(MEMBER, mine.id()), Reason.NOT_FOUND);
    }

    @Test
    @DisplayName("cartão: campos obrigatórios e conta pagadora visível, que não seja cartão")
    void cardPaymentAccount() {
        AccountView shared = service.create(OWNER, checking("Conta", Visibility.SHARED, "0"));
        AccountView ownerPrivate = service.create(OWNER, checking("Minha", Visibility.PRIVATE, "0"));

        AccountView card = service.create(MEMBER, card(Visibility.SHARED, shared.id()));
        assertThat(card.creditLimit()).hasToString("5000.00");
        assertThat(card.closingDay()).isEqualTo(10);
        assertThat(card.dueDay()).isEqualTo(17);
        assertThat(card.paymentAccountId()).isEqualTo(shared.id());
        assertThat(card.currentBalance()).isNull();

        fails(() -> service.create(MEMBER, card(Visibility.SHARED, card.id())), Reason.INVALID_PAYMENT_ACCOUNT);
        fails(() -> service.create(MEMBER, card(Visibility.PRIVATE, ownerPrivate.id())),
                Reason.INVALID_PAYMENT_ACCOUNT);
        fails(() -> service.create(OWNER, card(Visibility.SHARED, ownerPrivate.id())),
                Reason.PAYMENT_ACCOUNT_NOT_SHARED);
        assertThat(service.create(OWNER, card(Visibility.PRIVATE, ownerPrivate.id())).visibility())
                .isEqualTo(Visibility.PRIVATE);
        fails(() -> service.create(OWNER, new AccountCommand(AccountType.CREDIT_CARD, "Cartão", Visibility.SHARED,
                true, null, new BigDecimal("10"), 10, null, shared.id())), Reason.CARD_TERMS_REQUIRED);
        fails(() -> service.create(OWNER, new AccountCommand(AccountType.SAVINGS, "Poupança", Visibility.SHARED,
                true, null, null, null, null, null)), Reason.BALANCE_REQUIRED);
    }

    @Test
    @DisplayName("cartão sem conta pagadora: criar, editar e remover a conta pagadora")
    void cardWithoutPaymentAccount() {
        AccountView payer = service.create(OWNER, checking("Conta", Visibility.SHARED, "0"));

        AccountView card = service.create(MEMBER, card(Visibility.PRIVATE, null));
        assertThat(card.paymentAccountId()).isNull();
        assertThat(card.creditLimit()).hasToString("5000.00");

        assertThat(service.update(MEMBER, card.id(), card(Visibility.PRIVATE, payer.id())).paymentAccountId())
                .isEqualTo(payer.id());
        assertThat(service.update(MEMBER, card.id(), card(Visibility.PRIVATE, null)).paymentAccountId()).isNull();
        service.delete(OWNER, payer.id());
    }

    @Test
    @DisplayName("conta que paga cartão não é excluída nem escondida de quem vê o cartão")
    void payerIsProtected() {
        AccountView payer = service.create(OWNER, checking("Conta", Visibility.SHARED, "0"));
        AccountView card = service.create(MEMBER, card(Visibility.PRIVATE, payer.id()));

        fails(() -> service.delete(OWNER, payer.id()), Reason.PAYS_A_CARD);
        fails(() -> service.update(OWNER, payer.id(), checking("Conta", Visibility.PRIVATE, "0")),
                Reason.PAYS_SOMEONE_ELSES_CARD);

        service.delete(MEMBER, card.id());
        service.delete(OWNER, payer.id());
        assertThat(service.list(OWNER)).isEmpty();
    }

    @Test
    @DisplayName("no máximo 50 contas e cartões")
    void limit() {
        for (int i = 0; i < AccountService.MAX_ACCOUNTS; i++) {
            service.create(OWNER, checking("Conta " + i, Visibility.SHARED, "0"));
        }
        fails(() -> service.create(OWNER, checking("Mais uma", Visibility.SHARED, "0")), Reason.TOO_MANY_ACCOUNTS);
    }
}
