package com.bruzfin.api.transactions.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bruzfin.api.platform.security.SecurityConfiguration;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.port.in.TransactionFilter;
import com.bruzfin.api.transactions.application.port.in.TransactionUseCases;
import com.bruzfin.api.transactions.application.port.in.TransactionView;
import com.bruzfin.api.transactions.domain.Direction;
import com.bruzfin.api.transactions.domain.TransactionException;
import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = TransactionController.class,
        properties = "bruzfin.security.issuer-uri=http://issuer.test/realms/bruzfin")
@Import(SecurityConfiguration.class)
@DisplayName("API de lançamentos")
class TransactionControllerTest {

    private static final AccessScope SCOPE = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final UUID ID = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID CATEGORY = UUID.randomUUID();
    private static final TransactionView PURCHASE = new TransactionView(ID, ACCOUNT, Direction.OUT,
            new BigDecimal("214.37"), "Supermercado", null, CATEGORY, LocalDate.of(2026, 11, 2),
            List.of("mercado"), true, true);
    private static final String BODY = """
            {"accountId":"%s","direction":"OUT","amount":"%s","description":"Supermercado",
             "categoryId":"%s","date":"2026-11-02","tags":["#Mercado"]}""";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private TransactionUseCases useCases;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void scope() {
        AccessScopeHolder.set(SCOPE);
    }

    @AfterEach
    void clearScope() {
        AccessScopeHolder.clear();
    }

    private static RequestPostProcessor user() {
        return jwt().jwt(token -> token.subject("sub-1").claim("email", "a@bruzfin.local").claim("email_verified", true));
    }

    private static String body(String amount) {
        return BODY.formatted(ACCOUNT, amount, CATEGORY);
    }

    @Test
    @DisplayName("sem token responde 401")
    void requiresToken() throws Exception {
        mvc.perform(get("/api/v1/transactions?month=2026-11")).andExpect(status().isUnauthorized());
        verifyNoInteractions(useCases);
    }

    @Test
    @DisplayName("GET do mês com filtros; valor em texto decimal")
    void lists() throws Exception {
        given(useCases.list(SCOPE, new TransactionFilter(YearMonth.of(2026, 11), ACCOUNT, Direction.OUT)))
                .willReturn(List.of(PURCHASE));

        mvc.perform(get("/api/v1/transactions?month=2026-11&accountId=" + ACCOUNT + "&direction=OUT").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(ID.toString()))
                .andExpect(jsonPath("$[0].amount").value("214.37"))
                .andExpect(jsonPath("$[0].direction").value("OUT"))
                .andExpect(jsonPath("$[0].date").value("2026-11-02"))
                .andExpect(jsonPath("$[0].tags[0]").value("mercado"))
                .andExpect(jsonPath("$[0].createdByMe").value(true))
                .andExpect(jsonPath("$[0].shared").value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-13", "novembro", "1999-12", ""})
    @DisplayName("mês inválido responde 400 com code")
    void invalidMonth(String month) throws Exception {
        mvc.perform(get("/api/v1/transactions?month=" + month).with(user()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(useCases);
    }

    @Test
    @DisplayName("POST responde 201 com Location; valor chega como BigDecimal")
    void creates() throws Exception {
        given(useCases.create(eq(SCOPE), any())).willReturn(PURCHASE);

        mvc.perform(post("/api/v1/transactions").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("214.37")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/transactions/" + ID));

        ArgumentCaptor<TransactionCommand> command = ArgumentCaptor.forClass(TransactionCommand.class);
        verify(useCases).create(eq(SCOPE), command.capture());
        assertThat(command.getValue().amount()).isEqualByComparingTo("214.37");
        assertThat(command.getValue().tags()).containsExactly("#Mercado");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.234", "1e3", "abc", "1234567890123"})
    @DisplayName("valor fora do formato responde 400 sem chamar o caso de uso")
    void invalidAmount(String amount) throws Exception {
        mvc.perform(post("/api/v1/transactions").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(amount)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(useCases);
    }

    @Test
    @DisplayName("PUT e DELETE; regra violada vira Problem Details com code")
    void updatesAndDeletes() throws Exception {
        given(useCases.update(eq(SCOPE), eq(ID), any())).willThrow(new TransactionException(Reason.CATEGORY_DOES_NOT_MATCH));
        willThrow(new TransactionException(Reason.NOT_FOUND)).given(useCases).delete(SCOPE, ID);

        mvc.perform(put("/api/v1/transactions/" + ID).with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("10")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("transaction.category-does-not-match"));
        mvc.perform(delete("/api/v1/transactions/" + ID).with(user()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("transaction.not-found"));
    }

    @Test
    @DisplayName("todo motivo tem status e code")
    void everyReasonMapped() {
        Arrays.stream(Reason.values()).forEach(reason -> {
            assertThat(TransactionProblems.status(reason)).isNotNull();
            assertThat(TransactionProblems.code(reason)).startsWith("transaction.");
        });
        assertThat(TransactionProblems.code(Reason.TOO_MANY_HOUSEHOLD_TAGS)).isEqualTo("transaction.too-many-household-tags");
    }
}
