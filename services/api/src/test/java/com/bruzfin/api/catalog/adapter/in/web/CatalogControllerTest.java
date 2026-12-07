package com.bruzfin.api.catalog.adapter.in.web;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bruzfin.api.catalog.application.port.in.CategoryCommand;
import com.bruzfin.api.catalog.application.port.in.CategoryUseCases;
import com.bruzfin.api.catalog.application.port.in.CategoryView;
import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantUseCases;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.port.in.TagUseCases;
import com.bruzfin.api.catalog.application.port.in.TagView;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import com.bruzfin.api.platform.security.SecurityConfiguration;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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

@WebMvcTest(controllers = {CategoryController.class, MerchantController.class, TagController.class},
        properties = "bruzfin.security.issuer-uri=http://issuer.test/realms/bruzfin")
@Import(SecurityConfiguration.class)
@DisplayName("API de cadastros")
class CatalogControllerTest {

    private static final AccessScope SCOPE = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final UUID CATEGORY = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID MERCHANT = UUID.randomUUID();
    private static final UUID TAG = UUID.randomUUID();
    private static final CategoryView FOOD = new CategoryView(CATEGORY, "Alimentação", CategoryKind.EXPENSE,
            CategoryIcon.FOOD, new BigDecimal("1200.00"), 3);
    private static final MerchantView BAKERY = new MerchantView(MERCHANT, "Padaria", "PADARIA BOM GRAO", CATEGORY,
            List.of("padaria"));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CategoryUseCases categories;

    @MockitoBean
    private MerchantUseCases merchants;

    @MockitoBean
    private TagUseCases tags;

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
    @DisplayName("sem token responde 401")
    void requiresToken() throws Exception {
        mvc.perform(get("/api/v1/categories")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/merchants")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/tags")).andExpect(status().isUnauthorized());
        verifyNoInteractions(categories, merchants, tags);
    }

    @Test
    @DisplayName("GET categorias com limite em texto decimal e quantidade de estabelecimentos")
    void listsCategories() throws Exception {
        given(categories.list(SCOPE)).willReturn(List.of(FOOD));

        mvc.perform(get("/api/v1/categories").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(CATEGORY.toString()))
                .andExpect(jsonPath("$[0].kind").value("EXPENSE"))
                .andExpect(jsonPath("$[0].icon").value("FOOD"))
                .andExpect(jsonPath("$[0].monthlyLimit").value("1200.00"))
                .andExpect(jsonPath("$[0].merchantCount").value(3));
    }

    @Test
    @DisplayName("POST categoria responde 201 com Location; limite chega como BigDecimal")
    void createsCategory() throws Exception {
        given(categories.create(eq(SCOPE), any())).willReturn(FOOD);

        mvc.perform(post("/api/v1/categories").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Alimentação","kind":"EXPENSE","icon":"FOOD","monthlyLimit":"1200"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/categories/" + CATEGORY));

        ArgumentCaptor<CategoryCommand> command = ArgumentCaptor.forClass(CategoryCommand.class);
        verify(categories).create(eq(SCOPE), command.capture());
        assertThat(command.getValue().monthlyLimit()).isEqualByComparingTo("1200");
        assertThat(command.getValue().kind()).isEqualTo(CategoryKind.EXPENSE);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"name\":\"\",\"kind\":\"EXPENSE\",\"icon\":\"FOOD\"}",
            "{\"name\":\"X\",\"kind\":\"OTHER\",\"icon\":\"FOOD\"}",
            "{\"name\":\"X\",\"kind\":\"EXPENSE\",\"icon\":\"DOG\"}",
            "{\"name\":\"X\",\"kind\":\"EXPENSE\",\"icon\":\"FOOD\",\"monthlyLimit\":\"-5\"}",
            "{\"name\":\"X\",\"kind\":\"EXPENSE\",\"icon\":\"FOOD\",\"monthlyLimit\":\"1.234\"}"})
    @DisplayName("POST categoria inválida responde 400 sem chamar o caso de uso")
    void rejectsCategory(String body) throws Exception {
        mvc.perform(post("/api/v1/categories").with(user()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(categories);
    }

    @Test
    @DisplayName("DELETE categoria repassa o destino (moveTo)")
    void deletesCategory() throws Exception {
        mvc.perform(delete("/api/v1/categories/{id}", CATEGORY).param("moveTo", OTHER.toString()).with(user()))
                .andExpect(status().isNoContent());
        verify(categories).delete(SCOPE, CATEGORY, OTHER);
    }

    @Test
    @DisplayName("PUT categoria altera")
    void updatesCategory() throws Exception {
        given(categories.update(eq(SCOPE), eq(CATEGORY), any())).willReturn(FOOD);

        mvc.perform(put("/api/v1/categories/{id}", CATEGORY).with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Comida\",\"kind\":\"EXPENSE\",\"icon\":\"FOOD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alimentação"));
    }

    @Test
    @DisplayName("estabelecimentos: lista, cria com tags, altera e exclui")
    void merchants() throws Exception {
        given(merchants.list(SCOPE)).willReturn(List.of(BAKERY));
        given(merchants.create(eq(SCOPE), any())).willReturn(BAKERY);
        given(merchants.update(eq(SCOPE), eq(MERCHANT), any())).willReturn(BAKERY);
        String body = """
                {"name":"Padaria","statementName":"PADARIA BOM GRAO","categoryId":"%s","tags":["padaria"]}"""
                .formatted(CATEGORY);

        mvc.perform(get("/api/v1/merchants").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].statementName").value("PADARIA BOM GRAO"))
                .andExpect(jsonPath("$[0].tags[0]").value("padaria"));
        mvc.perform(post("/api/v1/merchants").with(user()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/merchants/" + MERCHANT));
        mvc.perform(put("/api/v1/merchants/{id}", MERCHANT).with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/v1/merchants/{id}", MERCHANT).with(user())).andExpect(status().isNoContent());

        ArgumentCaptor<MerchantCommand> command = ArgumentCaptor.forClass(MerchantCommand.class);
        verify(merchants).create(eq(SCOPE), command.capture());
        assertThat(command.getValue().tags()).containsExactly("padaria");
        assertThat(command.getValue().categoryId()).isEqualTo(CATEGORY);
        verify(merchants).delete(SCOPE, MERCHANT);
    }

    @Test
    @DisplayName("estabelecimento sem categoria ou com mais de 10 tags responde 400")
    void rejectsMerchant() throws Exception {
        String eleven = Arrays.toString(java.util.stream.IntStream.range(0, 11).mapToObj(i -> "\"t" + i + "\"")
                .toArray());
        mvc.perform(post("/api/v1/merchants").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Padaria\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/merchants").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Padaria\",\"categoryId\":\"%s\",\"tags\":%s}".formatted(CATEGORY, eleven)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(merchants);
    }

    @Test
    @DisplayName("tags: lista com uso, cria, renomeia e exclui")
    void tags() throws Exception {
        TagView mercado = new TagView(TAG, "mercado", 14);
        given(tags.list(SCOPE)).willReturn(List.of(mercado));
        given(tags.create(SCOPE, "Mercado")).willReturn(mercado);
        given(tags.rename(SCOPE, TAG, "super")).willReturn(new TagView(TAG, "super", 14));

        mvc.perform(get("/api/v1/tags").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("mercado"))
                .andExpect(jsonPath("$[0].usage").value(14));
        mvc.perform(post("/api/v1/tags").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mercado\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/tags/" + TAG));
        mvc.perform(put("/api/v1/tags/{id}", TAG).with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"super\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("super"));
        mvc.perform(delete("/api/v1/tags/{id}", TAG).with(user())).andExpect(status().isNoContent());
        verify(tags).delete(SCOPE, TAG);
    }

    @Test
    @DisplayName("cada regra violada vira Problem Details com o status e o code certos")
    void problems() throws Exception {
        for (Reason reason : Reason.values()) {
            willThrow(new CatalogException(reason)).given(tags).list(SCOPE);
            int expected = CatalogProblems.status(reason).value();

            mvc.perform(get("/api/v1/tags").with(user()))
                    .andExpect(status().is(expected))
                    .andExpect(jsonPath("$.code").value(CatalogProblems.code(reason)))
                    .andExpect(jsonPath("$.detail").value(reason.message()));
        }
        assertThat(CatalogProblems.code(Reason.LAST_CATEGORY_OF_KIND)).isEqualTo("catalog.last-category-of-kind");
    }
}
