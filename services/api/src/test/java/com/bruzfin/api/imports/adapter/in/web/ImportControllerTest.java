package com.bruzfin.api.imports.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bruzfin.api.imports.application.port.in.ImportUseCases;
import com.bruzfin.api.imports.application.port.in.ImportUseCases.ImportResult;
import com.bruzfin.api.imports.application.port.in.ImportUseCases.Preview;
import com.bruzfin.api.imports.domain.ColumnMapping;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.StatementFormat;
import com.bruzfin.api.platform.security.SecurityConfiguration;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = ImportController.class,
        properties = "bruzfin.security.issuer-uri=http://issuer.test/realms/bruzfin")
@Import(SecurityConfiguration.class)
@DisplayName("API de importação de extrato")
class ImportControllerTest {

    private static final AccessScope SCOPE = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final byte[] CSV = "Data;Histórico;Valor\n02/11/2026;PADARIA;-45,90\n"
            .getBytes(StandardCharsets.UTF_8);
    private static final MockMultipartFile FILE = new MockMultipartFile("file", "extrato.csv", "text/csv", CSV);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ImportUseCases imports;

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
    @DisplayName("sem token é barrado (POST sem Bearer cai no CSRF: 403) e o caso de uso não roda")
    void requiresToken() throws Exception {
        mvc.perform(multipart("/api/v1/imports/preview").file(FILE)).andExpect(status().isForbidden());
        verifyNoInteractions(imports);
    }

    @Test
    @DisplayName("prévia com colunas, amostra e colunas reconhecidas")
    void preview() throws Exception {
        given(imports.preview(eq(SCOPE), any())).willReturn(new Preview(StatementFormat.CSV,
                List.of("Data", "Histórico", "Valor"), List.of(List.of("02/11/2026", "PADARIA", "-45,90")),
                new ColumnMapping(0, 1, 2), 1));

        mvc.perform(multipart("/api/v1/imports/preview").file(FILE).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value("CSV"))
                .andExpect(jsonPath("$.columns[1]").value("Histórico"))
                .andExpect(jsonPath("$.sample[0][2]").value("-45,90"))
                .andExpect(jsonPath("$.dateColumn").value(0))
                .andExpect(jsonPath("$.amountColumn").value(2))
                .andExpect(jsonPath("$.rows").value(1));
    }

    @Test
    @DisplayName("importa com as colunas escolhidas e devolve o resumo")
    void importWithMapping() throws Exception {
        given(imports.importFile(eq(SCOPE), eq(ACCOUNT), any(), eq(new ColumnMapping(0, 1, 2)), eq(true)))
                .willReturn(new ImportResult(StatementFormat.CSV, 10, 8, 1, 2, 3));

        mvc.perform(multipart("/api/v1/imports").file(FILE).with(user()).param("accountId", ACCOUNT.toString())
                        .param("dateColumn", "0").param("descriptionColumn", "1").param("amountColumn", "2")
                        .param("positiveIsExpense", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(8))
                .andExpect(jsonPath("$.repeated").value(1))
                .andExpect(jsonPath("$.duplicates").value(2))
                .andExpect(jsonPath("$.skipped").value(3));
    }

    @Test
    @DisplayName("sem colunas usa as reconhecidas; colunas pela metade ou sem cabeçalho viram Problem Details")
    void columns() throws Exception {
        given(imports.importFile(eq(SCOPE), eq(ACCOUNT), any(), isNull(), isNull()))
                .willThrow(new ImportsException(ImportsException.Reason.COLUMNS_REQUIRED));

        mvc.perform(multipart("/api/v1/imports").file(FILE).with(user()).param("accountId", ACCOUNT.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("imports.columns-required"));
        verify(imports).importFile(eq(SCOPE), eq(ACCOUNT), any(), isNull(), isNull());

        mvc.perform(multipart("/api/v1/imports").file(FILE).with(user()).param("accountId", ACCOUNT.toString())
                        .param("dateColumn", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("imports.columns-required"));
        mvc.perform(multipart("/api/v1/imports").file(FILE).with(user()).param("accountId", ACCOUNT.toString())
                        .param("dateColumn", "0").param("descriptionColumn", "0").param("amountColumn", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("imports.invalid-columns"));
    }

    @Test
    @DisplayName("formato não aceito: 400 com código")
    void unsupported() throws Exception {
        given(imports.preview(eq(SCOPE), any()))
                .willThrow(new ImportsException(ImportsException.Reason.UNSUPPORTED_FILE));
        mvc.perform(multipart("/api/v1/imports/preview").file(FILE).with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("imports.unsupported-file"));
    }
}
