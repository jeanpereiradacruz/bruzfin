package com.bruzfin.api.imports.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.imports.domain.ImportsException.Reason;
import com.bruzfin.api.imports.domain.SuggestionRule.SuggestionRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Fila \"Para revisar\": domínio")
class ReviewDomainTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);
    private static final Instant NOW = Instant.parse("2026-12-15T15:00:00Z");

    private static ReviewItem item(String amount, LocalDate date, String text) {
        return ReviewItem.create(UUID.randomUUID(), ReviewOrigin.NOTIFICATION, "f", false,
                amount == null ? null : new BigDecimal(amount), date, text, Suggestion.NONE, null, null,
                UUID.randomUUID(), TODAY, NOW);
    }

    private static void fails(Runnable call, Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ImportsException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Test
    @DisplayName("texto do banco: limpo, chave de comparação e descrição de até 60 caracteres")
    void bankText() {
        assertThat(BankText.clean("  Compra   aprovada ")).isEqualTo("Compra aprovada");
        assertThat(BankText.key("Pão de Mel*Superm. — 02/11")).isEqualTo("PAO DE MEL SUPERM");
        assertThat(BankText.key("Compra de R$ 32,00 em MOBI*VIAGEM"))
                .isEqualTo(BankText.key("Compra de R$ 18,50 em MOBI*VIAGEM"));
        assertThat(BankText.description("x".repeat(80))).hasSize(60);
        fails(() -> BankText.clean(" "), Reason.INVALID_TEXT);
        fails(() -> BankText.clean("x".repeat(201)), Reason.INVALID_TEXT);
    }

    @Test
    @DisplayName("item novo: valor positivo com até 2 casas, data de 2000 a um ano à frente; nasce pendente")
    void validation() {
        ReviewItem ok = item("45.9", TODAY, "PADARIA");
        assertThat(ok.amount()).isEqualByComparingTo("45.90");
        assertThat(ok.status()).isEqualTo(ReviewStatus.PENDING);
        assertThat(ok.duplicate()).isFalse();
        fails(() -> item("0", TODAY, "x"), Reason.INVALID_AMOUNT);
        fails(() -> item("1.234", TODAY, "x"), Reason.INVALID_AMOUNT);
        fails(() -> item(null, TODAY, "x"), Reason.INVALID_AMOUNT);
        fails(() -> item("1", LocalDate.of(1999, 12, 31), "x"), Reason.INVALID_DATE);
        fails(() -> item("1", TODAY.plusYears(1).plusDays(1), "x"), Reason.INVALID_DATE);
        assertThat(ok.toString()).doesNotContain("PADARIA").doesNotContain("45");
    }

    @Test
    @DisplayName("já decidido não pode ser confirmado nem ignorado de novo")
    void decided() {
        ReviewItem pending = item("10", TODAY, "x");
        ReviewItem confirmed = new ReviewItem(pending.id(), pending.accountId(), pending.origin(),
                pending.fingerprint(), false, pending.amount(), pending.date(), pending.bankText(),
                ReviewStatus.CONFIRMED, Suggestion.NONE, null, null, UUID.randomUUID(), pending.createdBy(), NOW);
        pending.requirePending();
        fails(confirmed::requirePending, Reason.ALREADY_DECIDED);
    }

    @Test
    @DisplayName("cadeia de sugestões: a primeira regra que responde vence; nenhuma, sem sugestão")
    void chain() {
        Suggestion statement = new Suggestion(Suggestion.Source.STATEMENT, UUID.randomUUID(), UUID.randomUUID(),
                List.of("mercado"));
        Suggestion history = new Suggestion(Suggestion.Source.HISTORY, null, UUID.randomUUID(), List.of());
        SuggestionRequest request = new SuggestionRequest("x", "X", false);

        assertThat(SuggestionRule.chain(List.of(r -> Optional.empty(), r -> Optional.of(history)), request))
                .isEqualTo(history);
        assertThat(SuggestionRule.chain(List.of(r -> Optional.of(statement), r -> Optional.of(history)), request))
                .isEqualTo(statement);
        assertThat(SuggestionRule.chain(List.of(r -> Optional.empty()), request)).isEqualTo(Suggestion.NONE);
    }
}
