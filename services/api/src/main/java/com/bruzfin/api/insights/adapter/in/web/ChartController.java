package com.bruzfin.api.insights.adapter.in.web;

import com.bruzfin.api.insights.application.port.in.ChartUseCases;
import com.bruzfin.api.insights.domain.ChartData;
import com.bruzfin.api.insights.domain.ChartGrouping;
import com.bruzfin.api.insights.domain.ChartPeriod;
import com.bruzfin.api.insights.domain.ChartType;
import com.bruzfin.api.insights.domain.SummaryScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@PrimaryAdapter
@RestController
@Validated
@RequestMapping("/api/v1/charts")
@Tag(name = "Gráficos", description = "Gráficos do usuário e os números de cada um")
class ChartController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final ChartUseCases charts;

    ChartController(ChartUseCases charts) {
        this.charts = charts;
    }

    @GetMapping
    @Operation(operationId = "listCharts", summary = "Gráficos do usuário na ordem dele (cria os padrão na primeira vez)")
    @ApiResponse(responseCode = "200", description = "Gráficos", useReturnTypeSchema = true)
    List<ChartResponse> list() {
        return charts.list(AccessScopeHolder.require()).stream().map(ChartResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createChart", summary = "Cria um gráfico no fim da lista")
    @ApiResponse(responseCode = "201", description = "Criado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Nome, combinação ou período inválido (insights.*)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Limite de 20 gráficos (insights.chart-limit-reached)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ChartResponse create(@Valid @RequestBody ChartRequest request) {
        return ChartResponse.from(charts.create(AccessScopeHolder.require(), request.toCommand()));
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateChart", summary = "Altera nome e configuração de um gráfico")
    @ApiResponse(responseCode = "200", description = "Alterado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Nome, combinação ou período inválido (insights.*)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Não existe (insights.chart-not-found)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ChartResponse update(@PathVariable UUID id, @Valid @RequestBody ChartRequest request) {
        return ChartResponse.from(charts.update(AccessScopeHolder.require(), id, request.toCommand()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteChart", summary = "Exclui um gráfico (os lançamentos não mudam)")
    @ApiResponse(responseCode = "204", description = "Excluído")
    @ApiResponse(responseCode = "404", description = "Não existe (insights.chart-not-found)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    void delete(@PathVariable UUID id) {
        charts.delete(AccessScopeHolder.require(), id);
    }

    @PutMapping("/order")
    @Operation(operationId = "reorderCharts", summary = "Muda a ordem dos gráficos")
    @ApiResponse(responseCode = "200", description = "Gráficos na nova ordem", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Faltou ou repetiu gráfico (insights.invalid-chart-order)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    List<ChartResponse> reorder(@RequestBody ChartResponse.Order order) {
        return charts.reorder(AccessScopeHolder.require(), order.ids()).stream().map(ChartResponse::from).toList();
    }

    @GetMapping("/data")
    @Operation(operationId = "getChartData",
            summary = "Números de uma configuração de gráfico (salvo ou prévia), com o filtro Lar · Só eu")
    @ApiResponse(responseCode = "200", description = "Meses e séries; \"Não conta nos gastos\" fica de fora",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Combinação ou período inválido (insights.*)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ChartResponse.Data data(
            @RequestParam ChartType type,
            @RequestParam ChartData data,
            @RequestParam ChartGrouping groupBy,
            @RequestParam ChartPeriod period,
            @Parameter(description = "Mês inicial AAAA-MM (só no personalizado)")
            @RequestParam(required = false) @Pattern(regexp = ChartRequest.MONTH) String from,
            @Parameter(description = "Mês final AAAA-MM (só no personalizado)")
            @RequestParam(required = false) @Pattern(regexp = ChartRequest.MONTH) String to,
            @Parameter(description = "HOUSEHOLD: contas compartilhadas do lar; MINE: contas privadas do usuário")
            @RequestParam(defaultValue = "HOUSEHOLD") SummaryScope scope) {
        return ChartResponse.Data.from(charts.data(AccessScopeHolder.require(),
                ChartRequest.config(type, data, groupBy, period, from, to), scope));
    }
}
