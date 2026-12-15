package com.bruzfin.api.insights.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bruzfin.api.insights.application.port.in.ChartCommand;
import com.bruzfin.api.insights.application.port.in.ChartUseCases;
import com.bruzfin.api.insights.domain.Chart;
import com.bruzfin.api.insights.domain.ChartConfig;
import com.bruzfin.api.insights.domain.ChartData;
import com.bruzfin.api.insights.domain.ChartGrouping;
import com.bruzfin.api.insights.domain.ChartPeriod;
import com.bruzfin.api.insights.domain.ChartResult;
import com.bruzfin.api.insights.domain.ChartSeries;
import com.bruzfin.api.insights.domain.ChartType;
import com.bruzfin.api.insights.domain.InsightsException;
import com.bruzfin.api.insights.domain.InsightsException.Reason;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = ChartController.class,
        properties = "bruzfin.security.issuer-uri=http://issuer.test/realms/bruzfin")
@Import(SecurityConfiguration.class)
@DisplayName("API de gráficos")
class ChartControllerTest {

    private static final AccessScope SCOPE = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final ChartConfig DONUT = new ChartConfig(ChartType.DONUT, ChartData.OUT, ChartGrouping.CATEGORY,
            ChartPeriod.THIS_MONTH, null, null);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChartUseCases charts;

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

    private static String body(String name, String type, String data, String groupBy, String period, String extra) {
        return """
                {"name": "%s", "type": "%s", "data": "%s", "groupBy": "%s", "period": "%s"%s}"""
                .formatted(name, type, data, groupBy, period, extra);
    }

    @Test
    @DisplayName("sem token responde 401")
    void requiresToken() throws Exception {
        mvc.perform(get("/api/v1/charts")).andExpect(status().isUnauthorized());
        verifyNoInteractions(charts);
    }

    @Test
    @DisplayName("lista os gráficos com a configuração")
    void list() throws Exception {
        Chart chart = Chart.create("Gastos por categoria", DONUT, 0);
        given(charts.list(SCOPE)).willReturn(List.of(chart));

        mvc.perform(get("/api/v1/charts").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(chart.id().toString()))
                .andExpect(jsonPath("$[0].type").value("DONUT"))
                .andExpect(jsonPath("$[0].groupBy").value("CATEGORY"))
                .andExpect(jsonPath("$[0].from").doesNotExist());
    }

    @Test
    @DisplayName("cria com período personalizado e responde 201")
    void create() throws Exception {
        ChartConfig custom = new ChartConfig(ChartType.LINE, ChartData.OUT, ChartGrouping.NONE, ChartPeriod.CUSTOM,
                YearMonth.of(2026, 1), YearMonth.of(2026, 6));
        given(charts.create(eq(SCOPE), any())).willReturn(Chart.create("Gastos do semestre", custom, 2));

        mvc.perform(post("/api/v1/charts").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Gastos do semestre", "LINE", "OUT", "NONE", "CUSTOM",
                                ", \"from\": \"2026-01\", \"to\": \"2026-06\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.from").value("2026-01"))
                .andExpect(jsonPath("$.to").value("2026-06"));
        verify(charts).create(SCOPE, new ChartCommand("Gastos do semestre", custom));
    }

    @Test
    @DisplayName("combinação sem sentido: 400 com o motivo, sem chamar o caso de uso")
    void invalidCombination() throws Exception {
        mvc.perform(post("/api/v1/charts").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Saldo", "BAR", "BALANCE", "CATEGORY", "THIS_MONTH", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("insights.chart-balance-grouped"));
        mvc.perform(post("/api/v1/charts").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("x", "BAR", "OUT", "NONE", "THIS_MONTH", ", \"from\": \"2026-13\"")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/charts").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("", "BAR", "OUT", "NONE", "THIS_MONTH", "")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(charts);
    }

    @Test
    @DisplayName("limite de gráficos responde 409 e gráfico que sumiu responde 404")
    void limitAndNotFound() throws Exception {
        given(charts.create(eq(SCOPE), any())).willThrow(new InsightsException(Reason.CHART_LIMIT_REACHED));
        mvc.perform(post("/api/v1/charts").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Mais um", "BAR", "OUT", "NONE", "THIS_MONTH", "")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("insights.chart-limit-reached"));

        UUID id = UUID.randomUUID();
        given(charts.update(eq(SCOPE), eq(id), any())).willThrow(new InsightsException(Reason.CHART_NOT_FOUND));
        mvc.perform(put("/api/v1/charts/" + id).with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Outro", "BAR", "OUT", "NONE", "THIS_MONTH", "")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("insights.chart-not-found"));
    }

    @Test
    @DisplayName("exclui e reordena")
    void deleteAndReorder() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        mvc.perform(delete("/api/v1/charts/" + a).with(user())).andExpect(status().isNoContent());
        verify(charts).delete(SCOPE, a);

        given(charts.reorder(SCOPE, List.of(b, a))).willReturn(List.of());
        mvc.perform(put("/api/v1/charts/order").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"%s\", \"%s\"]}".formatted(b, a)))
                .andExpect(status().isOk());
        verify(charts).reorder(SCOPE, List.of(b, a));
    }

    @Test
    @DisplayName("dados: meses e séries em texto decimal, com o filtro Só eu")
    void data() throws Exception {
        given(charts.data(SCOPE, DONUT, SummaryScope.MINE)).willReturn(new ChartResult(List.of(YearMonth.of(2026, 12)),
                List.of(new ChartSeries("food", "Alimentação", ChartSeries.Kind.GROUP,
                        List.of(new BigDecimal("214.37")), new BigDecimal("214.37")))));

        mvc.perform(get("/api/v1/charts/data?type=DONUT&data=OUT&groupBy=CATEGORY&period=THIS_MONTH&scope=MINE")
                        .with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.months[0]").value("2026-12"))
                .andExpect(jsonPath("$.series[0].label").value("Alimentação"))
                .andExpect(jsonPath("$.series[0].values[0]").value("214.37"))
                .andExpect(jsonPath("$.series[0].total").value("214.37"));

        mvc.perform(get("/api/v1/charts/data?type=DONUT&data=OUT&groupBy=NONE&period=THIS_MONTH").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("insights.chart-donut-ungrouped"));
    }
}
