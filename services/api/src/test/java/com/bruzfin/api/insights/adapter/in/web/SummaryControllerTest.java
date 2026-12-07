package com.bruzfin.api.insights.adapter.in.web;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bruzfin.api.insights.application.port.in.SummaryUseCase;
import com.bruzfin.api.insights.domain.CategorySpending;
import com.bruzfin.api.insights.domain.InsightsException;
import com.bruzfin.api.insights.domain.InsightsException.Reason;
import com.bruzfin.api.insights.domain.MonthSummary;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.platform.security.SecurityConfiguration;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = SummaryController.class,
        properties = "bruzfin.security.issuer-uri=http://issuer.test/realms/bruzfin")
@Import(SecurityConfiguration.class)
@DisplayName("API de resumo do mês")
class SummaryControllerTest {

    private static final AccessScope SCOPE = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final YearMonth MONTH = YearMonth.of(2026, 11);
    private static final UUID FOOD = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SummaryUseCase summary;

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

    @Test
    @DisplayName("sem token responde 401")
    void requiresToken() throws Exception {
        mvc.perform(get("/api/v1/summary?month=2026-11")).andExpect(status().isUnauthorized());
        verifyNoInteractions(summary);
    }

    @Test
    @DisplayName("GET com escopo padrão Lar; valores em texto decimal e alerta de limite")
    void household() throws Exception {
        given(summary.summary(SCOPE, MONTH, SummaryScope.HOUSEHOLD)).willReturn(new MonthSummary(MONTH,
                SummaryScope.HOUSEHOLD, new BigDecimal("8500.00"), new BigDecimal("2416.27"), List.of(
                new CategorySpending(FOOD, "Alimentação", "FOOD", new BigDecimal("330.00"), new BigDecimal("400.00")))));

        mvc.perform(get("/api/v1/summary?month=2026-11").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-11"))
                .andExpect(jsonPath("$.scope").value("HOUSEHOLD"))
                .andExpect(jsonPath("$.income").value("8500.00"))
                .andExpect(jsonPath("$.expense").value("2416.27"))
                .andExpect(jsonPath("$.balance").value("6083.73"))
                .andExpect(jsonPath("$.categories[0].categoryId").value(FOOD.toString()))
                .andExpect(jsonPath("$.categories[0].spent").value("330.00"))
                .andExpect(jsonPath("$.categories[0].monthlyLimit").value("400.00"))
                .andExpect(jsonPath("$.categories[0].limitPercent").value(82))
                .andExpect(jsonPath("$.categories[0].nearLimit").value(true))
                .andExpect(jsonPath("$.categories[0].overLimit").value(false));
    }

    @Test
    @DisplayName("Só eu chega como MINE; lar em preparação responde 409")
    void mine() throws Exception {
        given(summary.summary(SCOPE, MONTH, SummaryScope.MINE))
                .willThrow(new InsightsException(Reason.HOUSEHOLD_NOT_READY));

        mvc.perform(get("/api/v1/summary?month=2026-11&scope=MINE").with(user()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("insights.household-not-ready"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"month=2026-13", "month=x", "month=1999-01", "month=2026-11&scope=EVERYONE"})
    @DisplayName("mês ou escopo inválido responde 400")
    void invalid(String query) throws Exception {
        mvc.perform(get("/api/v1/summary?" + query).with(user())).andExpect(status().isBadRequest());
        verifyNoInteractions(summary);
    }
}
