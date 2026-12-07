package com.bruzfin.api.catalog.adapter.in.web;

import com.bruzfin.api.catalog.adapter.in.web.CatalogRequests.TagRequest;
import com.bruzfin.api.catalog.adapter.in.web.CatalogResponses.TagResponse;
import com.bruzfin.api.catalog.application.port.in.TagUseCases;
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
@RequestMapping("/api/v1/tags")
@Tag(name = "Tags", description = "Tags do lar")
class TagController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final TagUseCases tags;

    TagController(TagUseCases tags) {
        this.tags = tags;
    }

    @GetMapping
    @Operation(operationId = "listTags", summary = "Tags do lar, das mais usadas para as menos usadas")
    @ApiResponse(responseCode = "200", description = "Tags", useReturnTypeSchema = true)
    List<TagResponse> list() {
        return tags.list(AccessScopeHolder.require()).stream().map(TagResponse::from).toList();
    }

    @PostMapping
    @Operation(operationId = "createTag", summary = "Cria uma tag (o nome é normalizado: \"Compras do Mês\" vira compras-do-mes)")
    @ApiResponse(responseCode = "201", description = "Criada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Nome inválido",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Nome repetido ou limite de tags",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ResponseEntity<TagResponse> create(@Valid @RequestBody TagRequest request) {
        TagResponse created = TagResponse.from(tags.create(AccessScopeHolder.require(), request.name()));
        return ResponseEntity.created(URI.create("/api/v1/tags/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(operationId = "renameTag", summary = "Renomeia uma tag")
    @ApiResponse(responseCode = "200", description = "Renomeada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Nome inválido",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Não encontrada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Nome repetido",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    TagResponse rename(@PathVariable UUID id, @Valid @RequestBody TagRequest request) {
        return TagResponse.from(tags.rename(AccessScopeHolder.require(), id, request.name()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteTag", summary = "Exclui a tag e a tira dos estabelecimentos")
    @ApiResponse(responseCode = "204", description = "Excluída")
    @ApiResponse(responseCode = "404", description = "Não encontrada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    void delete(@PathVariable UUID id) {
        tags.delete(AccessScopeHolder.require(), id);
    }
}
