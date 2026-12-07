package com.bruzfin.api.accounts.adapter.in.web;

import com.bruzfin.api.accounts.application.port.in.CreateAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.DeleteAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.GetAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.ListAccountsUseCase;
import com.bruzfin.api.accounts.application.port.in.UpdateAccountUseCase;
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
@RequestMapping("/api/v1/accounts")
@Tag(name = "Contas", description = "Contas e cartões do lar, compartilhados ou só do usuário")
class AccountController {

    private static final String PROBLEM = "#/components/schemas/Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    private final ListAccountsUseCase listAccounts;
    private final GetAccountUseCase getAccount;
    private final CreateAccountUseCase createAccount;
    private final UpdateAccountUseCase updateAccount;
    private final DeleteAccountUseCase deleteAccount;

    AccountController(ListAccountsUseCase listAccounts, GetAccountUseCase getAccount,
            CreateAccountUseCase createAccount, UpdateAccountUseCase updateAccount,
            DeleteAccountUseCase deleteAccount) {
        this.listAccounts = listAccounts;
        this.getAccount = getAccount;
        this.createAccount = createAccount;
        this.updateAccount = updateAccount;
        this.deleteAccount = deleteAccount;
    }

    @GetMapping
    @Operation(operationId = "listAccounts", summary = "Contas e cartões que o usuário vê, na ordem de criação")
    @ApiResponse(responseCode = "200", description = "Compartilhadas do lar e as do próprio usuário",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "Lar ainda em preparação (account.household-not-ready)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    List<AccountResponse> list() {
        return listAccounts.list(AccessScopeHolder.require()).stream().map(AccountResponse::from).toList();
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getAccount", summary = "Uma conta ou cartão")
    @ApiResponse(responseCode = "200", description = "Conta ou cartão", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Não existe ou é \"Só minha\" de outra pessoa (account.not-found)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    AccountResponse get(@PathVariable UUID id) {
        return AccountResponse.from(getAccount.get(AccessScopeHolder.require(), id));
    }

    @PostMapping
    @Operation(operationId = "createAccount", summary = "Cria uma conta ou um cartão; o usuário vira o dono")
    @ApiResponse(responseCode = "201", description = "Criada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos ou conta pagadora inválida",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Limite de contas atingido ou lar em preparação",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    ResponseEntity<AccountResponse> create(@Valid @RequestBody AccountRequest request) {
        AccountResponse created = AccountResponse.from(
                createAccount.create(AccessScopeHolder.require(), request.toCommand()));
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateAccount", summary = "Altera uma conta ou um cartão")
    @ApiResponse(responseCode = "200", description = "Alterada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos ou conta pagadora inválida",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "403", description = "Só o dono muda a visibilidade (account.visibility-owner-only)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "404", description = "Não encontrada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "Conta virando cartão ou conta que paga cartão de outra pessoa ficando privada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    AccountResponse update(@PathVariable UUID id, @Valid @RequestBody AccountRequest request) {
        return AccountResponse.from(updateAccount.update(AccessScopeHolder.require(), id, request.toCommand()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteAccount", summary = "Exclui uma conta ou um cartão")
    @ApiResponse(responseCode = "204", description = "Excluída")
    @ApiResponse(responseCode = "404", description = "Não encontrada",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    @ApiResponse(responseCode = "409", description = "A conta paga a fatura de um cartão (account.pays-a-card)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
    void delete(@PathVariable UUID id) {
        deleteAccount.delete(AccessScopeHolder.require(), id);
    }
}
