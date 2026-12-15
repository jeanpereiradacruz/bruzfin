package com.bruzfin.api.imports.adapter.in.web;

import com.bruzfin.api.imports.application.port.in.ReviewUseCases;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.AddResult;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.BulkResult;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@PrimaryAdapter
@RestController
@RequestMapping("/api/v1/review")
@Tag(name = "Para revisar", description = "Compras de arquivos e notificações esperando confirmação")
class ReviewController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final ReviewUseCases review;

    ReviewController(ReviewUseCases review) {
        this.review = review;
    }

    @GetMapping
    @Operation(operationId = "listReview", summary = "Itens pendentes que o usuário vê, do mais recente ao mais antigo")
    @ApiResponse(responseCode = "200", description = "Fila", useReturnTypeSchema = true)
    List<ReviewItemResponse> list() {
        return review.pending(AccessScopeHolder.require()).stream().map(ReviewItemResponse::from).toList();
    }

    @PostMapping("/notifications")
    @Operation(operationId = "addNotificationPurchase",
            summary = "Compra lida numa notificação do banco: entra na fila (o mesmo aviso não entra duas vezes)")
    @ApiResponse(responseCode = "201", description = "Entrou na fila", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "204", description = "Este aviso já tinha sido enviado")
    @ApiResponse(responseCode = "400", description = "Valor, data ou texto inválido (imports.*)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Conta não encontrada (imports.account-not-found)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ResponseEntity<ReviewItemResponse> notification(@Valid @RequestBody ReviewRequests.Notification request) {
        AccessScope scope = AccessScopeHolder.require();
        AddResult result = review.add(scope, ReviewOrigin.NOTIFICATION, List.of(request.toItem()));
        return result.created().isEmpty() ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.CREATED).body(ReviewItemResponse.from(result.created().getFirst()));
    }

    @PostMapping("/{id}/confirm")
    @Operation(operationId = "confirmReviewItem", summary = "Vira lançamento, com as correções ou a sugestão")
    @ApiResponse(responseCode = "200", description = "Id do lançamento criado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Sem categoria ou lançamento recusado (imports.*)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Não está mais na fila (imports.item-not-found)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Já adicionado ou ignorado (imports.already-decided)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    Confirmed confirm(@PathVariable UUID id, @Valid @RequestBody(required = false) ReviewRequests.Confirm request) {
        return new Confirmed(review.confirm(AccessScopeHolder.require(), id,
                request == null ? null : request.toCommand()));
    }

    @PostMapping("/confirm")
    @Operation(operationId = "confirmReviewItems",
            summary = "Adiciona vários com a sugestão; sem categoria e duplicados ficam na fila")
    @ApiResponse(responseCode = "200", description = "Os que entraram e os que ficaram", useReturnTypeSchema = true)
    Bulk confirmAll(@Valid @RequestBody ReviewRequests.Ids request) {
        BulkResult result = review.confirmAll(AccessScopeHolder.require(), request.ids());
        return new Bulk(result.confirmed(), result.skipped());
    }

    @PostMapping("/{id}/ignore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "ignoreReviewItem", summary = "Tira da fila sem lançar")
    @ApiResponse(responseCode = "204", description = "Ignorado")
    @ApiResponse(responseCode = "404", description = "Não está mais na fila (imports.item-not-found)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    void ignore(@PathVariable UUID id) {
        review.ignore(AccessScopeHolder.require(), id);
    }

    @Schema(name = "ReviewConfirmed")
    record Confirmed(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID transactionId) {
    }

    @Schema(name = "ReviewBulkResult")
    record Bulk(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> confirmed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> skipped) {
    }
}
