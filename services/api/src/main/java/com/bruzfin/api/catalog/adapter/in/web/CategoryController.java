package com.bruzfin.api.catalog.adapter.in.web;

import com.bruzfin.api.catalog.adapter.in.web.CatalogRequests.CategoryRequest;
import com.bruzfin.api.catalog.adapter.in.web.CatalogResponses.CategoryResponse;
import com.bruzfin.api.catalog.application.port.in.CategoryUseCases;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@PrimaryAdapter
@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Categorias", description = "Categorias do lar, compartilhadas por todos os membros")
class CategoryController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final CategoryUseCases categories;

    CategoryController(CategoryUseCases categories) {
        this.categories = categories;
    }

    @GetMapping
    @Operation(operationId = "listCategories",
            summary = "Categorias do lar por tipo e nome; o lar recebe as categorias padrão no primeiro acesso")
    @ApiResponse(responseCode = "200", description = "Categorias", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "Lar ainda em preparação (catalog.household-not-ready)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    List<CategoryResponse> list() {
        return categories.list(AccessScopeHolder.require()).stream().map(CategoryResponse::from).toList();
    }

    @PostMapping
    @Operation(operationId = "createCategory", summary = "Cria uma categoria")
    @ApiResponse(responseCode = "201", description = "Criada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Nome repetido ou limite de categorias",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ResponseEntity<CategoryResponse> create(@Valid @RequestBody CategoryRequest request) {
        CategoryResponse created = CategoryResponse.from(
                categories.create(AccessScopeHolder.require(), request.toCommand()));
        return ResponseEntity.created(URI.create("/api/v1/categories/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateCategory", summary = "Altera uma categoria")
    @ApiResponse(responseCode = "200", description = "Alterada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Não encontrada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Nome repetido ou última categoria do tipo mudando de tipo",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    CategoryResponse update(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request) {
        return CategoryResponse.from(categories.update(AccessScopeHolder.require(), id, request.toCommand()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteCategory",
            summary = "Exclui a categoria, movendo estabelecimentos e lançamentos para outra do mesmo tipo")
    @ApiResponse(responseCode = "204", description = "Excluída")
    @ApiResponse(responseCode = "400", description = "Destino ausente ou de outro tipo",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Não encontrada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Única categoria do tipo (catalog.last-category-of-kind)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    void delete(@PathVariable UUID id,
            @Parameter(description = "Categoria que recebe os estabelecimentos e lançamentos")
            @RequestParam(required = false) UUID moveTo) {
        categories.delete(AccessScopeHolder.require(), id, moveTo);
    }
}
