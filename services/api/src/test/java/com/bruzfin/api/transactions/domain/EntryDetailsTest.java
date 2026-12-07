package com.bruzfin.api.transactions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Lançamento: regras do domínio")
class EntryDetailsTest {

    private static final UUID CATEGORY = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 11, 2);

    private static EntryDetails details(String amount, String description, LocalDate date, List<String> tags) {
        return new EntryDetails(Direction.OUT, amount == null ? null : new BigDecimal(amount), description, null,
                CATEGORY, date, tags);
    }

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(TransactionException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Test
    @DisplayName("normaliza valor com 2 casas, descrição sem espaços sobrando e tags sem repetição, em ordem")
    void normalizes() {
        EntryDetails d = details("214.3", "  Supermercado   Pão de Mel ", DAY, List.of("mercado", "essencial", "mercado"));

        assertThat(d.amount()).isEqualTo(new BigDecimal("214.30"));
        assertThat(d.description()).isEqualTo("Supermercado Pão de Mel");
        assertThat(d.tags()).containsExactly("essencial", "mercado");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.001", "1000000000000"})
    @DisplayName("valor precisa ser positivo, com até 2 casas e abaixo de 1 trilhão")
    void invalidAmount(String amount) {
        fails(() -> details(amount, "Loja", DAY, List.of()), Reason.INVALID_AMOUNT);
    }

    @Test
    @DisplayName("descrição de 1 a 60 caracteres; data a partir de 2000 e até um ano à frente; até 10 tags")
    void limits() {
        fails(() -> details("1", "   ", DAY, List.of()), Reason.INVALID_DESCRIPTION);
        fails(() -> details("1", "x".repeat(61), DAY, List.of()), Reason.INVALID_DESCRIPTION);
        fails(() -> details("1", "Loja", LocalDate.of(1999, 12, 31), List.of()), Reason.INVALID_DATE);
        fails(() -> details("1", "Loja", DAY.plusYears(1).plusDays(1), List.of()).checkDate(DAY), Reason.INVALID_DATE);
        assertThat(details("1", "Loja", DAY.plusYears(1), List.of()).checkDate(DAY)).isNotNull();
        fails(() -> details("1", "Loja", DAY, List.of("a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k")),
                Reason.TOO_MANY_TAGS);
    }

    @Test
    @DisplayName("saída com Saídas ou transferência; entrada com Entradas ou transferência")
    void categoryMatchesDirection() {
        CategoryUse.EXPENSE.check(Direction.OUT);
        CategoryUse.TRANSFER.check(Direction.OUT);
        CategoryUse.INCOME.check(Direction.IN);
        CategoryUse.TRANSFER.check(Direction.IN);
        fails(() -> CategoryUse.INCOME.check(Direction.OUT), Reason.CATEGORY_DOES_NOT_MATCH);
        fails(() -> CategoryUse.EXPENSE.check(Direction.IN), Reason.CATEGORY_DOES_NOT_MATCH);
        assertThat(Direction.OUT.signed(BigDecimal.TEN)).isEqualByComparingTo("-10");
        assertThat(Direction.IN.signed(BigDecimal.TEN)).isEqualByComparingTo("10");
    }

    @Test
    @DisplayName("o lançamento copia visibilidade e dono da conta; editar troca a conta e mantém quem lançou")
    void inheritsAccount() {
        UUID me = UUID.randomUUID();
        UUID partner = UUID.randomUUID();
        TransactionEntry.AccountRef shared = new TransactionEntry.AccountRef(UUID.randomUUID(), EntryVisibility.SHARED,
                partner);
        TransactionEntry.AccountRef mine = new TransactionEntry.AccountRef(UUID.randomUUID(), EntryVisibility.PRIVATE, me);
        TransactionEntry entry = TransactionEntry.create(UUID.randomUUID(), shared, me,
                details("10", "Loja", DAY, List.of()), java.time.Instant.EPOCH);

        TransactionEntry moved = entry.edit(mine, entry.details(), java.time.Instant.EPOCH.plusSeconds(1));

        assertThat(entry.visibility()).isEqualTo(EntryVisibility.SHARED);
        assertThat(entry.accountOwnerId()).isEqualTo(partner);
        assertThat(moved.visibility()).isEqualTo(EntryVisibility.PRIVATE);
        assertThat(moved.accountOwnerId()).isEqualTo(me);
        assertThat(moved.createdBy()).isEqualTo(me);
        assertThat(moved.createdAt()).isEqualTo(entry.createdAt());
    }
}
