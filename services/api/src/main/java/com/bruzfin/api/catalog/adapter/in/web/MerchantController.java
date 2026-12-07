package com.bruzfin.api.catalog.adapter.in.web;

import com.bruzfin.api.catalog.adapter.in.web.CatalogRequests.MerchantRequest;
import com.bruzfin.api.catalog.adapter.in.web.CatalogResponses.MerchantResponse;
import com.bruzfin.api.catalog.application.port.in.MerchantUseCases;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@PrimaryAdapter
@RestController
@RequestMapping("/api/v1/merchants")
@Tag(name = "Estabelecimentos", description = "Estabelecimentos do lar, com categoria e tags padrão")
class MerchantController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final MerchantUseCases merchants;

    MerchantController(MerchantUseCases merchants) {
        this.merchants = merchants;
    }

    @GetMapping
    @Operation(operationId = "listMerchants", summary = "Estabelecimentos do lar por nome")
    @ApiResponse(responseCode = "200", description = "Estabelecimentos", useReturnTypeSchema = true)
    List<MerchantResponse> list() {
        return merchants.list(AccessScopeHolder.require()).stream().map(MerchantResponse::from).toList();
    }

    @PostMapping
    @Operation(operationId = "createMerchant", summary = "Cria um estabelecimento; tags novas são criadas junto")
    @ApiResponse(responseCode = "201", description = "Criado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Categoria não encontrada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Nome ou nome no extrato repetido, ou limite atingido",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ResponseEntity<MerchantResponse> create(@Valid @RequestBody MerchantRequest request) {
        MerchantResponse created = MerchantResponse.from(
                merchants.create(AccessScopeHolder.require(), request.toCommand()));
        return ResponseEntity.created(URI.create("/api/v1/merchants/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateMerchant", summary = "Altera um estabelecimento")
    @ApiResponse(responseCode = "200", description = "Alterado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Estabelecimento ou categoria não encontrados",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Nome ou nome no extrato repetido",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    MerchantResponse update(@PathVariable UUID id, @Valid @RequestBody MerchantRequest request) {
        return MerchantResponse.from(merchants.update(AccessScopeHolder.require(), id, request.toCommand()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteMerchant", summary = "Exclui um estabelecimento")
    @ApiResponse(responseCode = "204", description = "Excluído")
    @ApiResponse(responseCode = "404", description = "Não encontrado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    void delete(@PathVariable UUID id) {
        merchants.delete(AccessScopeHolder.require(), id);
    }
}
