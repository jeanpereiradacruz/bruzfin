package com.bruzfin.api.transactions.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.port.in.TransactionFilter;
import com.bruzfin.api.transactions.application.port.in.TransactionView;
import com.bruzfin.api.transactions.application.port.out.EntryAccounts;
import com.bruzfin.api.transactions.application.port.out.EntryCatalog;
import com.bruzfin.api.transactions.application.port.out.TransactionRepository;
import com.bruzfin.api.transactions.domain.CategoryUse;
import com.bruzfin.api.transactions.domain.Direction;
import com.bruzfin.api.transactions.domain.EntryVisibility;
import com.bruzfin.api.transactions.domain.TransactionEntry;
import com.bruzfin.api.transactions.domain.TransactionEntry.AccountRef;
import com.bruzfin.api.transactions.domain.TransactionException;
import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

@DisplayName("Casos de uso dos lançamentos")
class TransactionServiceTest {

    /** 02/12/2026 01:00 UTC = 01/12/2026 22:00 em Brasília. */
    private static final Instant NOW = Instant.parse("2026-12-02T01:00:00Z");
    private static final AccessScope ME = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID FOOD = UUID.randomUUID();
    private static final UUID SALARY = UUID.randomUUID();
    private static final UUID MERCHANT = UUID.randomUUID();

    private TransactionRepository entries;
    private EntryAccounts accounts;
    private EntryCatalog catalog;
    private TransactionService service;

    @BeforeEach
    void setUp() {
        entries = mock(TransactionRepository.class);
        accounts = mock(EntryAccounts.class);
        catalog = mock(EntryCatalog.class);
        service = new TransactionService(entries, accounts, catalog, TransactionOperations.withoutTransaction(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        given(accounts.find(ME, ACCOUNT)).willReturn(Optional.of(
                new AccountRef(ACCOUNT, EntryVisibility.PRIVATE, ME.userId())));
        given(catalog.categoryUse(ME.householdId(), FOOD)).willReturn(Optional.of(CategoryUse.EXPENSE));
        given(catalog.categoryUse(ME.householdId(), SALARY)).willReturn(Optional.of(CategoryUse.INCOME));
        given(catalog.merchantExists(ME.householdId(), MERCHANT)).willReturn(true);
        given(catalog.normalizeTag(anyString())).willAnswer(i -> {
            String typed = i.getArgument(0);
            return typed.contains("!") ? Optional.empty()
                    : Optional.of(typed.replace("#", "").strip().toLowerCase(Locale.ROOT).replace(' ', '-'));
        });
        given(catalog.ensureTags(eq(ME.householdId()), anyCollection())).willAnswer(i -> {
            java.util.Collection<String> names = i.getArgument(1);
            Map<String, UUID> ids = new java.util.HashMap<>();
            names.forEach(n -> ids.put(n, UUID.randomUUID()));
            return ids;
        });
    }

    private static TransactionCommand purchase(UUID category, LocalDate date, List<String> tags) {
        return new TransactionCommand(ACCOUNT, Direction.OUT, new BigDecimal("214.37"), "Supermercado", MERCHANT,
                category, date, tags);
    }

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(TransactionException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Test
    @DisplayName("lança herdando a conta, normaliza as tags e cria as que faltam")
    void creates() {
        TransactionView view = service.create(ME, purchase(FOOD, LocalDate.of(2026, 12, 1), List.of("#Mercado", "Compras do mes")));

        ArgumentCaptor<TransactionEntry> saved = ArgumentCaptor.forClass(TransactionEntry.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, UUID>> tagIds = ArgumentCaptor.forClass(Map.class);
        verify(entries).insert(saved.capture(), tagIds.capture());
        assertThat(saved.getValue().visibility()).isEqualTo(EntryVisibility.PRIVATE);
        assertThat(saved.getValue().createdBy()).isEqualTo(ME.userId());
        assertThat(view.tags()).containsExactly("compras-do-mes", "mercado");
        assertThat(tagIds.getValue()).containsOnlyKeys("compras-do-mes", "mercado");
        assertThat(view.createdByMe()).isTrue();
        assertThat(view.shared()).as("conta privada").isFalse();
    }

    @Test
    @DisplayName("recusa categoria de entrada numa compra, tag inválida, data mais de um ano à frente (horário de Brasília)")
    void rules() {
        fails(() -> service.create(ME, purchase(SALARY, LocalDate.of(2026, 12, 1), List.of())),
                Reason.CATEGORY_DOES_NOT_MATCH);
        fails(() -> service.create(ME, purchase(FOOD, LocalDate.of(2026, 12, 1), List.of("!!"))), Reason.INVALID_TAG);
        fails(() -> service.create(ME, purchase(FOOD, LocalDate.of(2027, 12, 2), List.of())), Reason.INVALID_DATE);
        assertThat(service.create(ME, purchase(FOOD, LocalDate.of(2027, 12, 1), List.of()))).isNotNull();
        verify(entries, never()).update(any(), any());
    }

    @Test
    @DisplayName("conta, categoria ou estabelecimento fora do alcance do usuário viram 'não encontrado'")
    void references() {
        given(accounts.find(eq(ME), any())).willReturn(Optional.empty());
        fails(() -> service.create(ME, purchase(FOOD, LocalDate.of(2026, 12, 1), List.of())), Reason.ACCOUNT_NOT_FOUND);

        given(accounts.find(ME, ACCOUNT)).willReturn(Optional.of(
                new AccountRef(ACCOUNT, EntryVisibility.SHARED, ME.userId())));
        fails(() -> service.create(ME, purchase(UUID.randomUUID(), LocalDate.of(2026, 12, 1), List.of())),
                Reason.CATEGORY_NOT_FOUND);
        given(catalog.merchantExists(ME.householdId(), MERCHANT)).willReturn(false);
        fails(() -> service.create(ME, purchase(FOOD, LocalDate.of(2026, 12, 1), List.of())),
                Reason.MERCHANT_NOT_FOUND);
        fails(() -> service.update(ME, UUID.randomUUID(), purchase(FOOD, LocalDate.of(2026, 12, 1), List.of())),
                Reason.NOT_FOUND);
    }

    @Test
    @DisplayName("sem lar ou sem mês, recusa antes de ir ao banco")
    void guards() {
        AccessScope homeless = new AccessScope(UUID.randomUUID(), null);
        fails(() -> service.list(homeless, new TransactionFilter(java.time.YearMonth.of(2026, 12), null, null)),
                Reason.HOUSEHOLD_NOT_READY);
        fails(() -> service.list(ME, new TransactionFilter(null, null, null)), Reason.INVALID_MONTH);
    }
}
