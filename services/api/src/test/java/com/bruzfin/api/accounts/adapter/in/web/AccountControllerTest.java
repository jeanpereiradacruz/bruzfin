package com.bruzfin.api.accounts.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.port.in.CreateAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.DeleteAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.GetAccountUseCase;
import com.bruzfin.api.accounts.application.port.in.ListAccountsUseCase;
import com.bruzfin.api.accounts.application.port.in.UpdateAccountUseCase;
import com.bruzfin.api.accounts.domain.AccountException;
import com.bruzfin.api.accounts.domain.AccountException.Reason;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.platform.security.SecurityConfiguration;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = AccountController.class,
        properties = "bruzfin.security.issuer-uri=http://issuer.test/realms/bruzfin")
@Import(SecurityConfiguration.class)
@DisplayName("API de contas")
class AccountControllerTest {

    private static final AccessScope SCOPE = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final UUID CHECKING = UUID.randomUUID();
    private static final UUID CARD = UUID.randomUUID();
    private static final AccountView CHECKING_VIEW = new AccountView(CHECKING, AccountType.CHECKING, "Conta corrente",
            Visibility.SHARED, true, true, new BigDecimal("5420.18"), null, null, null, null);
    private static final AccountView CARD_VIEW = new AccountView(CARD, AccountType.CREDIT_CARD, "Cartão",
            Visibility.PRIVATE, false, false, null, new BigDecimal("5000.00"), 10, 17, CHECKING);
    private static final String CARD_JSON = """
            {"type":"CREDIT_CARD","name":"Cartão","visibility":"PRIVATE","includeInTotal":false,
             "creditLimit":"5000","closingDay":10,"dueDay":17,"paymentAccountId":"%s"}""".formatted(CHECKING);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ListAccountsUseCase listAccounts;

    @MockitoBean
    private GetAccountUseCase getAccount;

    @MockitoBean
    private CreateAccountUseCase createAccount;

    @MockitoBean
    private UpdateAccountUseCase updateAccount;

    @MockitoBean
    private DeleteAccountUseCase deleteAccount;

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

    @Test
    @DisplayName("GET lista contas e cartões com valores em texto decimal")
    void lists() throws Exception {
        given(listAccounts.list(SCOPE)).willReturn(List.of(CHECKING_VIEW, CARD_VIEW));

        mvc.perform(get("/api/v1/accounts").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(CHECKING.toString()))
                .andExpect(jsonPath("$[0].type").value("CHECKING"))
                .andExpect(jsonPath("$[0].currentBalance").value("5420.18"))
                .andExpect(jsonPath("$[0].ownedByMe").value(true))
                .andExpect(jsonPath("$[0].creditLimit").doesNotExist())
                .andExpect(jsonPath("$[1].visibility").value("PRIVATE"))
                .andExpect(jsonPath("$[1].creditLimit").value("5000.00"))
                .andExpect(jsonPath("$[1].closingDay").value(10))
                .andExpect(jsonPath("$[1].paymentAccountId").value(CHECKING.toString()));
    }

    @Test
    @DisplayName("sem token responde 401")
    void requiresToken() throws Exception {
        mvc.perform(get("/api/v1/accounts")).andExpect(status().isUnauthorized());
        verifyNoInteractions(listAccounts);
    }

    @Test
    @DisplayName("POST cria e responde 201 com Location; valores chegam como BigDecimal")
    void creates() throws Exception {
        given(createAccount.create(eq(SCOPE), any())).willReturn(CARD_VIEW);

        mvc.perform(post("/api/v1/accounts").with(user()).contentType(MediaType.APPLICATION_JSON).content(CARD_JSON))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/accounts/" + CARD))
                .andExpect(jsonPath("$.id").value(CARD.toString()));

        ArgumentCaptor<AccountCommand> command = ArgumentCaptor.forClass(AccountCommand.class);
        verify(createAccount).create(eq(SCOPE), command.capture());
        assertThat(command.getValue().type()).isEqualTo(AccountType.CREDIT_CARD);
        assertThat(command.getValue().creditLimit()).isEqualByComparingTo("5000");
        assertThat(command.getValue().paymentAccountId()).isEqualTo(CHECKING);
        assertThat(command.getValue().includeInTotal()).isFalse();
    }

    static Stream<String> invalidBodies() {
        String base = "\"type\":\"CHECKING\",\"name\":\"Conta\",\"visibility\":\"SHARED\",\"includeInTotal\":true";
        return Stream.of(
                "{" + base + ",\"currentBalance\":\"12.345\"}",
                "{" + base + ",\"currentBalance\":\"1e5\"}",
                "{" + base + ",\"currentBalance\":\"1000000000000\"}",
                "{" + base.replace("\"Conta\"", "\" \"") + ",\"currentBalance\":\"1\"}",
                "{" + base.replace("\"Conta\"", "\"" + "a".repeat(41) + "\"") + ",\"currentBalance\":\"1\"}",
                "{" + base.replace("CHECKING", "LOAN") + ",\"currentBalance\":\"1\"}",
                "{" + base.replace(",\"includeInTotal\":true", "") + ",\"currentBalance\":\"1\"}",
                "{" + base.replace("CHECKING", "CREDIT_CARD") + ",\"creditLimit\":\"-5\",\"closingDay\":10}",
                "{" + base.replace("CHECKING", "CREDIT_CARD") + ",\"creditLimit\":\"5\",\"closingDay\":32}");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("invalidBodies")
    @DisplayName("POST com campo inválido responde 400 sem chamar o caso de uso")
    void validates(String body) throws Exception {
        mvc.perform(post("/api/v1/accounts").with(user()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(createAccount);
    }

    @Test
    @DisplayName("PUT altera e DELETE responde 204")
    void updatesAndDeletes() throws Exception {
        given(updateAccount.update(eq(SCOPE), eq(CARD), any())).willReturn(CARD_VIEW);

        mvc.perform(put("/api/v1/accounts/" + CARD).with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(CARD_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cartão"));
        mvc.perform(delete("/api/v1/accounts/" + CARD).with(user())).andExpect(status().isNoContent());
        verify(deleteAccount).delete(SCOPE, CARD);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"NOT_FOUND", "VISIBILITY_OWNER_ONLY", "INVALID_PAYMENT_ACCOUNT", "PAYS_A_CARD",
            "PAYS_SOMEONE_ELSES_CARD", "TOO_MANY_ACCOUNTS", "HOUSEHOLD_NOT_READY"})
    @DisplayName("regra violada responde Problem Details com code estável e mensagem em português")
    void mapsProblems(String name) throws Exception {
        Reason reason = Reason.valueOf(name);
        given(getAccount.get(SCOPE, CHECKING)).willThrow(new AccountException(reason));

        mvc.perform(get("/api/v1/accounts/" + CHECKING).with(user()))
                .andExpect(status().is(AccountProblems.status(reason).value()))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value(AccountProblems.code(reason)))
                .andExpect(jsonPath("$.detail").value(reason.message()));
    }

    @Test
    @DisplayName("status por motivo: 404, 403, 400 e 409")
    void statuses() {
        assertThat(AccountProblems.status(Reason.NOT_FOUND).value()).isEqualTo(404);
        assertThat(AccountProblems.status(Reason.VISIBILITY_OWNER_ONLY).value()).isEqualTo(403);
        assertThat(AccountProblems.status(Reason.PAYMENT_ACCOUNT_NOT_SHARED).value()).isEqualTo(400);
        assertThat(AccountProblems.status(Reason.PAYS_A_CARD).value()).isEqualTo(409);
        assertThat(AccountProblems.code(Reason.PAYS_SOMEONE_ELSES_CARD)).isEqualTo("account.pays-someone-elses-card");
        assertThat(Arrays.stream(Reason.values()).map(AccountProblems::status)).doesNotContainNull();
    }

    @Test
    @DisplayName("delete recusado (conta paga um cartão) responde 409")
    void deleteConflict() throws Exception {
        willThrow(new AccountException(Reason.PAYS_A_CARD)).given(deleteAccount).delete(SCOPE, CHECKING);
        mvc.perform(delete("/api/v1/accounts/" + CHECKING).with(user()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("account.pays-a-card"));
    }
}
