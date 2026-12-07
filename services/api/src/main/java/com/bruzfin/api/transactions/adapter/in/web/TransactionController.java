package com.bruzfin.api.transactions.adapter.in.web;

import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.transactions.application.port.in.TransactionFilter;
import com.bruzfin.api.transactions.application.port.in.TransactionUseCases;
import com.bruzfin.api.transactions.domain.Direction;
import com.bruzfin.api.transactions.domain.TransactionException;
import com.bruzfin.api.transactions.domain.TransactionException.Reason;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/v1/transactions")
@Tag(name = "Lançamentos", description = "Compras e entradas nas contas e cartões que o usuário vê")
class TransactionController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final TransactionUseCases useCases;

    TransactionController(TransactionUseCases useCases) {
        this.useCases = useCases;
    }

    @GetMapping
    @Operation(operationId = "listTransactions", summary = "Lançamentos do mês, do mais recente para o mais antigo")
    @ApiResponse(responseCode = "200", description = "Lançamentos que o usuário vê (até 2.000)",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Mês inválido (transaction.invalid-month)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    List<TransactionResponse> list(
            @Parameter(description = "Mês no formato AAAA-MM", example = "2026-11", required = true)
            @RequestParam String month,
            @Parameter(description = "Só desta conta") @RequestParam(required = false) UUID accountId,
            @Parameter(description = "Só saídas ou só entradas") @RequestParam(required = false) Direction direction) {
        TransactionFilter filter = new TransactionFilter(month(month), accountId, direction);
        return useCases.list(AccessScopeHolder.require(), filter).stream().map(TransactionResponse::from).toList();
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getTransaction", summary = "Um lançamento")
    @ApiResponse(responseCode = "200", description = "Lançamento", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Não existe ou é de uma conta \"Só minha\" de outra pessoa",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    TransactionResponse get(@PathVariable UUID id) {
        return TransactionResponse.from(useCases.get(AccessScopeHolder.require(), id));
    }

    @PostMapping
    @Operation(operationId = "createTransaction", summary = "Lança uma compra ou entrada; herda a visibilidade da conta")
    @ApiResponse(responseCode = "201", description = "Lançado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos ou categoria que não combina com a direção",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Conta, categoria ou estabelecimento não encontrado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Lar em preparação ou no limite de tags",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ResponseEntity<TransactionResponse> create(@Valid @RequestBody TransactionRequest request) {
        TransactionResponse created = TransactionResponse.from(
                useCases.create(AccessScopeHolder.require(), request.toCommand()));
        return ResponseEntity.created(URI.create("/api/v1/transactions/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateTransaction", summary = "Corrige um lançamento (inclusive a conta)")
    @ApiResponse(responseCode = "200", description = "Alterado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos ou categoria que não combina com a direção",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Lançamento, conta, categoria ou estabelecimento não encontrado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Lar em preparação ou no limite de tags",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    TransactionResponse update(@PathVariable UUID id, @Valid @RequestBody TransactionRequest request) {
        return TransactionResponse.from(useCases.update(AccessScopeHolder.require(), id, request.toCommand()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteTransaction", summary = "Exclui um lançamento; o saldo da conta é recalculado")
    @ApiResponse(responseCode = "204", description = "Excluído")
    @ApiResponse(responseCode = "404", description = "Não encontrado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    void delete(@PathVariable UUID id) {
        useCases.delete(AccessScopeHolder.require(), id);
    }

    private static YearMonth month(String text) {
        try {
            YearMonth month = YearMonth.parse(text);
            if (month.getYear() < 2000 || month.getYear() > 2100) {
                throw new TransactionException(Reason.INVALID_MONTH);
            }
            return month;
        } catch (DateTimeParseException e) {
            throw new TransactionException(Reason.INVALID_MONTH);
        }
    }
}
