package com.bruzfin.api.imports.adapter.in.web;

import com.bruzfin.api.imports.application.port.in.ImportUseCases;
import com.bruzfin.api.imports.application.port.in.ImportUseCases.ImportResult;
import com.bruzfin.api.imports.application.port.in.ImportUseCases.Preview;
import com.bruzfin.api.imports.domain.ColumnMapping;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.StatementFormat;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryAdapter;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@PrimaryAdapter
@RestController
@RequestMapping("/api/v1/imports")
@Tag(name = "Importação", description = "Extrato do banco em CSV, XLSX ou OFX: as compras vão para \"Para revisar\"")
class ImportController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final ImportUseCases imports;

    ImportController(ImportUseCases imports) {
        this.imports = imports;
    }

    @PostMapping(path = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "previewImport",
            summary = "Como o arquivo foi lido: colunas, primeiras linhas e as colunas reconhecidas")
    @ApiResponse(responseCode = "200", description = "Prévia", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Arquivo vazio, ilegível ou de outro formato (imports.*)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    PreviewResponse preview(@RequestPart("file") MultipartFile file) {
        Preview preview = imports.preview(AccessScopeHolder.require(), bytes(file));
        ColumnMapping mapping = preview.mapping();
        return new PreviewResponse(preview.format(), preview.columns(), preview.sample(),
                mapping == null ? null : mapping.date(), mapping == null ? null : mapping.description(),
                mapping == null ? null : mapping.amount(), preview.rows());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "importStatement",
            summary = "Põe as compras do extrato na fila \"Para revisar\"; reenviar o mesmo arquivo não repete nada")
    @ApiResponse(responseCode = "200", description = "Resumo da importação", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Arquivo ou colunas inválidos (imports.*)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Conta não encontrada (imports.account-not-found)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "413", description = "Arquivo maior que 2 MB",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ResultResponse importStatement(@RequestPart("file") MultipartFile file,
            @Parameter(description = "Conta ou cartão do extrato") @RequestParam UUID accountId,
            @Parameter(description = "Coluna da data (a partir de 0); sem as três, usa as reconhecidas")
            @RequestParam(required = false) Integer dateColumn,
            @Parameter(description = "Coluna da descrição") @RequestParam(required = false) Integer descriptionColumn,
            @Parameter(description = "Coluna do valor") @RequestParam(required = false) Integer amountColumn,
            @Parameter(description = "Valor positivo é compra; padrão: sim em planilha de cartão, não no resto")
            @RequestParam(required = false) Boolean positiveIsExpense) {
        ColumnMapping mapping = null;
        if (dateColumn != null || descriptionColumn != null || amountColumn != null) {
            if (dateColumn == null || descriptionColumn == null || amountColumn == null) {
                throw new ImportsException(ImportsException.Reason.COLUMNS_REQUIRED);
            }
            mapping = new ColumnMapping(dateColumn, descriptionColumn, amountColumn);
        }
        ImportResult result = imports.importFile(AccessScopeHolder.require(), accountId, bytes(file), mapping,
                positiveIsExpense);
        return new ResultResponse(result.format(), result.read(), result.added(), result.repeated(),
                result.duplicates(), result.skipped());
    }

    private static byte[] bytes(MultipartFile file) {
        if (file.getSize() > ImportUseCases.MAX_BYTES) {
            throw new ImportsException(ImportsException.Reason.FILE_TOO_LARGE);
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new ImportsException(ImportsException.Reason.UNREADABLE_FILE);
        }
    }

    @Schema(name = "ImportPreview")
    record PreviewResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StatementFormat format,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Cabeçalho, ou \"Coluna 1\"... sem ele")
            List<String> columns,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Até 5 linhas depois do cabeçalho")
            List<List<String>> sample,
            @Schema(nullable = true) Integer dateColumn,
            @Schema(nullable = true) Integer descriptionColumn,
            @Schema(nullable = true) Integer amountColumn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int rows) {

        @Override
        public String toString() {
            return "PreviewResponse[format=" + format + ", rows=" + rows + "]";
        }
    }

    @Schema(name = "ImportResult")
    record ResultResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StatementFormat format,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Compras lidas") int read,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Entraram em \"Para revisar\"")
            int added,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Já tinham vindo noutra importação")
            int repeated,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Das que entraram, parecem já existir")
            int duplicates,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Sem data ou valor, saldos e zerados")
            int skipped) {
    }
}
