package com.bruzfin.api.insights.adapter.in.web;

import com.bruzfin.api.insights.application.port.in.SummaryUseCase;
import com.bruzfin.api.insights.domain.InsightsException;
import com.bruzfin.api.insights.domain.InsightsException.Reason;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@PrimaryAdapter
@RestController
@RequestMapping("/api/v1/summary")
@Tag(name = "Resumo", description = "Totais do mês para a tela Início")
class SummaryController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final SummaryUseCase summary;

    SummaryController(SummaryUseCase summary) {
        this.summary = summary;
    }

    @GetMapping
    @Operation(operationId = "getSummary", summary = "Entradas, saídas e gastos por categoria do mês (Lar · Só eu)")
    @ApiResponse(responseCode = "200", description = "Resumo; categorias \"Não conta nos gastos\" ficam de fora",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Mês inválido (insights.invalid-month)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Lar em preparação (insights.household-not-ready)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    SummaryResponse get(
            @Parameter(description = "Mês no formato AAAA-MM", example = "2026-11", required = true)
            @RequestParam String month,
            @Parameter(description = "HOUSEHOLD: contas compartilhadas do lar; MINE: contas privadas do usuário")
            @RequestParam(defaultValue = "HOUSEHOLD") SummaryScope scope) {
        return SummaryResponse.from(summary.summary(AccessScopeHolder.require(), month(month), scope));
    }

    private static YearMonth month(String text) {
        try {
            YearMonth month = YearMonth.parse(text);
            if (month.getYear() < 2000 || month.getYear() > 2100) {
                throw new InsightsException(Reason.INVALID_MONTH);
            }
            return month;
        } catch (DateTimeParseException e) {
            throw new InsightsException(Reason.INVALID_MONTH);
        }
    }
}
