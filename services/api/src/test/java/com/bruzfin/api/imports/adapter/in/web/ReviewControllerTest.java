package com.bruzfin.api.imports.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bruzfin.api.imports.application.port.in.ConfirmCommand;
import com.bruzfin.api.imports.application.port.in.IncomingItem;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.AddResult;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.BulkResult;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.ImportsException.Reason;
import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.Suggestion;
import com.bruzfin.api.platform.security.SecurityConfiguration;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = ReviewController.class,
        properties = "bruzfin.security.issuer-uri=http://issuer.test/realms/bruzfin")
@Import(SecurityConfiguration.class)
@DisplayName("API da fila \"Para revisar\"")
class ReviewControllerTest {

    private static final AccessScope SCOPE = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID FOOD = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ReviewUseCases review;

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

    private static ReviewItem item(UUID duplicateOf) {
        return new ReviewItem(UUID.randomUUID(), ACCOUNT, ReviewOrigin.NOTIFICATION, "f", false,
                new BigDecimal("45.90"), LocalDate.of(2026, 11, 2), "Compra aprovada em PADARIA BOM GRAO",
                com.bruzfin.api.imports.domain.ReviewStatus.PENDING,
                new Suggestion(Suggestion.Source.STATEMENT, UUID.randomUUID(), FOOD, List.of("padaria")),
                duplicateOf, null, null, SCOPE.userId(), Instant.now());
    }

    private static final String NOTIFICATION = """
            {"accountId": "%s", "amount": "45.90", "date": "2026-11-02",
             "text": "Compra aprovada de R$ 45,90 em PADARIA BOM GRAO", "key": "pkg|123"}""".formatted(ACCOUNT);

    @Test
    @DisplayName("sem token responde 401")
    void requiresToken() throws Exception {
        mvc.perform(get("/api/v1/review")).andExpect(status().isUnauthorized());
        verifyNoInteractions(review);
    }

    @Test
    @DisplayName("lista com sugestão, direção, valor em texto e duplicidade")
    void list() throws Exception {
        given(review.pending(SCOPE)).willReturn(List.of(item(UUID.randomUUID())));

        mvc.perform(get("/api/v1/review").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].direction").value("OUT"))
                .andExpect(jsonPath("$[0].amount").value("45.90"))
                .andExpect(jsonPath("$[0].suggestion").value("STATEMENT"))
                .andExpect(jsonPath("$[0].categoryId").value(FOOD.toString()))
                .andExpect(jsonPath("$[0].tags[0]").value("padaria"))
                .andExpect(jsonPath("$[0].duplicate").value(true));
    }

    @Test
    @DisplayName("notificação nova entra (201); o mesmo aviso de novo responde 204")
    void notification() throws Exception {
        given(review.add(eq(SCOPE), eq(ReviewOrigin.NOTIFICATION), any()))
                .willReturn(new AddResult(List.of(item(null)), 0))
                .willReturn(new AddResult(List.of(), 1));

        mvc.perform(post("/api/v1/review/notifications").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(NOTIFICATION))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.duplicate").value(false));
        mvc.perform(post("/api/v1/review/notifications").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(NOTIFICATION))
                .andExpect(status().isNoContent());
        verify(review, org.mockito.Mockito.times(2)).add(SCOPE, ReviewOrigin.NOTIFICATION,
                List.of(new IncomingItem(ACCOUNT, false, new BigDecimal("45.90"), LocalDate.of(2026, 11, 2),
                        "Compra aprovada de R$ 45,90 em PADARIA BOM GRAO", "pkg|123")));
    }

    @Test
    @DisplayName("notificação com valor inválido: 400 sem chamar o caso de uso")
    void invalidNotification() throws Exception {
        mvc.perform(post("/api/v1/review/notifications").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(NOTIFICATION.replace("45.90", "45,90")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(review);
    }

    @Test
    @DisplayName("confirma com correções ou como sugerido; sem categoria e já decidido viram Problem Details")
    void confirm() throws Exception {
        UUID id = UUID.randomUUID();
        UUID entry = UUID.randomUUID();
        given(review.confirm(eq(SCOPE), eq(id), any())).willReturn(entry);

        mvc.perform(post("/api/v1/review/" + id + "/confirm").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\": \"%s\", \"tags\": [\"mercado\"]}".formatted(FOOD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value(entry.toString()));
        verify(review).confirm(SCOPE, id, new ConfirmCommand(null, FOOD, List.of("mercado"), null));

        mvc.perform(post("/api/v1/review/" + id + "/confirm").with(user())).andExpect(status().isOk());
        verify(review).confirm(SCOPE, id, null);

        UUID other = UUID.randomUUID();
        given(review.confirm(eq(SCOPE), eq(other), any())).willThrow(new ImportsException(Reason.CATEGORY_REQUIRED));
        mvc.perform(post("/api/v1/review/" + other + "/confirm").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("imports.category-required"));

        UUID decided = UUID.randomUUID();
        given(review.confirm(eq(SCOPE), eq(decided), any())).willThrow(new ImportsException(Reason.ALREADY_DECIDED));
        mvc.perform(post("/api/v1/review/" + decided + "/confirm").with(user()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("imports.already-decided"));
    }

    @Test
    @DisplayName("adicionar vários e ignorar")
    void bulkAndIgnore() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        given(review.confirmAll(SCOPE, List.of(a, b))).willReturn(new BulkResult(List.of(a), List.of(b)));

        mvc.perform(post("/api/v1/review/confirm").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"%s\", \"%s\"]}".formatted(a, b)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed[0]").value(a.toString()))
                .andExpect(jsonPath("$.skipped[0]").value(b.toString()));

        mvc.perform(post("/api/v1/review/" + a + "/ignore").with(user())).andExpect(status().isNoContent());
        verify(review).ignore(SCOPE, a);

        UUID gone = UUID.randomUUID();
        org.mockito.Mockito.doThrow(new ImportsException(Reason.ITEM_NOT_FOUND)).when(review).ignore(SCOPE, gone);
        mvc.perform(post("/api/v1/review/" + gone + "/ignore").with(user()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("imports.item-not-found"));
    }
}
