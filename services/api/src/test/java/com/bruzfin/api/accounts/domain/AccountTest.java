package com.bruzfin.api.accounts.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.accounts.domain.AccountException.Reason;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Conta e cartão")
class AccountTest {

    private static final UUID HOUSEHOLD = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-07T12:00:00Z");
    private static final Instant T1 = T0.plusSeconds(60);

    static AccountDraft checking(Visibility visibility, String balance) {
        return new AccountDraft(AccountType.CHECKING, new AccountName("Conta corrente"), visibility, true,
                new BigDecimal(balance), null);
    }

    static AccountDraft card(Visibility visibility, AccountId payer) {
        return new AccountDraft(AccountType.CREDIT_CARD, new AccountName("Cartão"), visibility, true, null,
                new CardTerms(new BigDecimal("5000"), 10, 17, payer));
    }

    private static Assertions.ReasonAssert reason(Runnable action) {
        return new Assertions.ReasonAssert(action);
    }

    @Nested
    @DisplayName("valores")
    class Values {

        @Test
        @DisplayName("nome sem espaços sobrando, de 1 a 40 caracteres, fora do toString")
        void name() {
            assertThat(new AccountName("  Conta   da  casa ").value()).isEqualTo("Conta da casa");
            assertThat(new AccountName("Nubank").toString()).doesNotContain("Nubank");
            reason(() -> new AccountName("   ")).is(Reason.INVALID_NAME);
            reason(() -> new AccountName("a".repeat(41))).is(Reason.INVALID_NAME);
            assertThat(new AccountName("a".repeat(40)).value()).hasSize(40);
        }

        @Test
        @DisplayName("valor com até 2 casas, negativo permitido, abaixo de 1 trilhão")
        void amounts() {
            assertThat(Amounts.of(new BigDecimal("10.5"))).isEqualByComparingTo("10.50").hasToString("10.50");
            assertThat(Amounts.of(new BigDecimal("-200"))).hasToString("-200.00");
            assertThat(Amounts.of(new BigDecimal("12.300"))).hasToString("12.30");
            reason(() -> Amounts.of(new BigDecimal("0.001"))).is(Reason.INVALID_AMOUNT);
            reason(() -> Amounts.of(new BigDecimal("1000000000000"))).is(Reason.INVALID_AMOUNT);
            reason(() -> Amounts.of(null)).is(Reason.INVALID_AMOUNT);
        }

        @ParameterizedTest(name = "dia {0} é recusado")
        @ValueSource(ints = {0, 32, -1})
        void invalidDays(int day) {
            AccountId payer = AccountId.newId();
            reason(() -> new CardTerms(BigDecimal.TEN, day, 10, payer)).is(Reason.INVALID_DAY);
            reason(() -> new CardTerms(BigDecimal.TEN, 10, day, payer)).is(Reason.INVALID_DAY);
        }

        @Test
        @DisplayName("limite do cartão maior que zero")
        void creditLimit() {
            reason(() -> new CardTerms(BigDecimal.ZERO, 1, 31, AccountId.newId())).is(Reason.INVALID_LIMIT);
            reason(() -> new CardTerms(new BigDecimal("-1"), 1, 31, AccountId.newId())).is(Reason.INVALID_LIMIT);
        }

        @Test
        @DisplayName("conta exige saldo; cartão exige as condições e descarta o saldo")
        void draftFieldsByType() {
            AccountName name = new AccountName("X");
            reason(() -> new AccountDraft(AccountType.SAVINGS, name, Visibility.SHARED, true, null, null))
                    .is(Reason.BALANCE_REQUIRED);
            reason(() -> new AccountDraft(AccountType.CREDIT_CARD, name, Visibility.SHARED, true, BigDecimal.ONE,
                    null)).is(Reason.CARD_TERMS_REQUIRED);
            AccountDraft card = new AccountDraft(AccountType.CREDIT_CARD, name, Visibility.SHARED, true,
                    BigDecimal.ONE, new CardTerms(BigDecimal.TEN, 1, 8, AccountId.newId()));
            assertThat(card.balance()).isNull();
            AccountDraft cash = new AccountDraft(AccountType.CASH, name, Visibility.SHARED, false, BigDecimal.ONE,
                    new CardTerms(BigDecimal.TEN, 1, 8, AccountId.newId()));
            assertThat(cash.card()).isNull();
            assertThat(cash.balance()).hasToString("1.00");
        }
    }

    @Nested
    @DisplayName("edição")
    class Editing {

        @Test
        @DisplayName("qualquer membro edita a compartilhada sem mudar a visibilidade; dono e criação se mantêm")
        void memberEditsShared() {
            Account account = Account.create(checking(Visibility.SHARED, "100"), HOUSEHOLD, OWNER, T0);
            Account edited = account.edit(checking(Visibility.SHARED, "250.75"), OTHER, T1);

            assertThat(edited.id()).isEqualTo(account.id());
            assertThat(edited.ownerId()).isEqualTo(OWNER);
            assertThat(edited.currentBalance()).hasToString("250.75");
            assertThat(edited.createdAt()).isEqualTo(T0);
            assertThat(edited.updatedAt()).isEqualTo(T1);
        }

        @Test
        @DisplayName("só o dono troca a visibilidade")
        void onlyOwnerChangesVisibility() {
            Account account = Account.create(checking(Visibility.SHARED, "100"), HOUSEHOLD, OWNER, T0);
            reason(() -> account.edit(checking(Visibility.PRIVATE, "100"), OTHER, T1))
                    .is(Reason.VISIBILITY_OWNER_ONLY);
            assertThat(account.edit(checking(Visibility.PRIVATE, "100"), OWNER, T1).visibility())
                    .isEqualTo(Visibility.PRIVATE);
        }

        @Test
        @DisplayName("conta não vira cartão e cartão não vira conta; entre contas o tipo muda")
        void typeChanges() {
            Account account = Account.create(checking(Visibility.SHARED, "100"), HOUSEHOLD, OWNER, T0);
            reason(() -> account.edit(card(Visibility.SHARED, AccountId.newId()), OWNER, T1))
                    .is(Reason.TYPE_CHANGE_NOT_ALLOWED);
            AccountDraft savings = new AccountDraft(AccountType.SAVINGS, new AccountName("Poupança"),
                    Visibility.SHARED, false, BigDecimal.TEN, null);
            assertThat(account.edit(savings, OWNER, T1).type()).isEqualTo(AccountType.SAVINGS);
        }

        @Test
        @DisplayName("cartão não paga a própria fatura")
        void cardDoesNotPayItself() {
            Account card = Account.create(card(Visibility.SHARED, AccountId.newId()), HOUSEHOLD, OWNER, T0);
            reason(() -> card.edit(card(Visibility.SHARED, card.id()), OWNER, T1))
                    .is(Reason.INVALID_PAYMENT_ACCOUNT);
        }
    }

    @Nested
    @DisplayName("conta que paga a fatura")
    class Payment {

        @Test
        @DisplayName("compartilhada paga qualquer cartão; privada só os cartões privados do mesmo dono")
        void visibilityRule() {
            Account shared = Account.create(checking(Visibility.SHARED, "0"), HOUSEHOLD, OWNER, T0);
            Account mine = Account.create(checking(Visibility.PRIVATE, "0"), HOUSEHOLD, OWNER, T0);

            shared.checkCanPay(Visibility.SHARED, OTHER);
            shared.checkCanPay(Visibility.PRIVATE, OTHER);
            mine.checkCanPay(Visibility.PRIVATE, OWNER);
            reason(() -> mine.checkCanPay(Visibility.SHARED, OWNER)).is(Reason.PAYMENT_ACCOUNT_NOT_SHARED);
            reason(() -> mine.checkCanPay(Visibility.PRIVATE, OTHER)).is(Reason.PAYMENT_ACCOUNT_NOT_SHARED);
        }

        @Test
        @DisplayName("cartão não paga fatura")
        void cardCannotPay() {
            Account card = Account.create(card(Visibility.SHARED, AccountId.newId()), HOUSEHOLD, OWNER, T0);
            reason(() -> card.checkCanPay(Visibility.SHARED, OWNER)).is(Reason.INVALID_PAYMENT_ACCOUNT);
        }
    }

    @Test
    @DisplayName("toString sem nome nem valores")
    void toStringHidesData() {
        Account account = Account.create(checking(Visibility.SHARED, "4321.09"), HOUSEHOLD, OWNER, T0);
        assertThat(account.toString()).doesNotContain("Conta corrente", "4321");
        assertThat(checking(Visibility.SHARED, "4321.09").toString()).doesNotContain("4321");
    }

    static final class Assertions {

        record ReasonAssert(Runnable action) {

            void is(Reason expected) {
                assertThatThrownBy(action::run).isInstanceOfSatisfying(AccountException.class,
                        e -> assertThat(e.reason()).isEqualTo(expected));
            }
        }
    }
}
