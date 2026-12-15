package com.bruzfin.api.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Domínio dos cadastros")
class CatalogDomainTest {

    private static final UUID HOUSEHOLD = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CatalogException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    @Nested
    @DisplayName("Categoria")
    class Categories {

        @Test
        @DisplayName("limpa o nome e guarda o limite com 2 casas")
        void cleans() {
            Category c = Category.create(HOUSEHOLD, "  Casa   e  contas ", CategoryKind.EXPENSE, CategoryIcon.HOME,
                    new BigDecimal("1200.5"), NOW);

            assertThat(c.name()).isEqualTo("Casa e contas");
            assertThat(c.monthlyLimit()).isEqualByComparingTo("1200.50").hasScaleOf(2);
            assertThat(c.toString()).doesNotContain("Casa");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   ", "12345678901234567890123456789012345678901"})
        @DisplayName("recusa nome vazio ou com mais de 40 caracteres")
        void rejectsName(String name) {
            fails(() -> Category.create(HOUSEHOLD, name, CategoryKind.EXPENSE, CategoryIcon.HOME, null, NOW),
                    Reason.INVALID_CATEGORY_NAME);
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "-1", "10.001", "1000000000000"})
        @DisplayName("recusa limite zero, negativo, com 3 casas ou grande demais")
        void rejectsLimit(String limit) {
            fails(() -> Category.create(HOUSEHOLD, "Lazer", CategoryKind.EXPENSE, CategoryIcon.FUN,
                    new BigDecimal(limit), NOW), Reason.INVALID_LIMIT);
        }

        @ParameterizedTest
        @ValueSource(strings = {"INCOME", "TRANSFER"})
        @DisplayName("só categoria de saída tem limite")
        void limitOnlyForExpenses(CategoryKind kind) {
            fails(() -> Category.create(HOUSEHOLD, "Salário", kind, CategoryIcon.WALLET, BigDecimal.TEN, NOW),
                    Reason.LIMIT_ONLY_FOR_EXPENSES);
        }

        @Test
        @DisplayName("as categorias padrão cobrem os três tipos, com nomes únicos")
        void defaults() {
            List<Category> defaults = DefaultCategories.forHousehold(HOUSEHOLD, NOW);

            assertThat(defaults).extracting(Category::kind).contains(CategoryKind.values());
            assertThat(defaults).extracting(c -> c.name().toLowerCase()).doesNotHaveDuplicates();
            assertThat(defaults).allSatisfy(c -> {
                assertThat(c.householdId()).isEqualTo(HOUSEHOLD);
                assertThat(c.monthlyLimit()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Tag")
    class Tags {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "mercado|mercado",
                "#Compras do Mês|compras-do-mes",
                "  ## Farmácia  |farmacia",
                "fim_de  semana|fim-de-semana",
                "uber--99|uber-99"})
        @DisplayName("normaliza o que foi digitado")
        void normalizes(String typed, String expected) {
            assertThat(TagName.of(typed).value()).isEqualTo(expected);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "#", "café!", "-mercado", "mercado-", "1234567890123456789012345678901"})
        @DisplayName("recusa o que não vira um nome válido")
        void rejects(String typed) {
            fails(() -> TagName.of(typed), Reason.INVALID_TAG_NAME);
        }
    }

    @Nested
    @DisplayName("Estabelecimento")
    class Merchants {

        @Test
        @DisplayName("nome no extrato vazio vira ausente; a chave de comparação ignora acentos e maiúsculas")
        void statement() {
            UUID category = UUID.randomUUID();
            Merchant semExtrato = Merchant.create(HOUSEHOLD, "Padaria", "  ", category, List.of(), NOW);
            Merchant comExtrato = Merchant.create(HOUSEHOLD, "Padaria", " Padaria  Pão de Mel ", category, List.of(), NOW);

            assertThat(semExtrato.statementName()).isNull();
            assertThat(semExtrato.statementKey()).isNull();
            assertThat(comExtrato.statementName()).isEqualTo("Padaria Pão de Mel");
            assertThat(comExtrato.statementKey()).isEqualTo("PADARIA PAO DE MEL");
        }

        @Test
        @DisplayName("tags repetidas contam uma vez, em ordem alfabética; mais de 10 é recusado")
        void tags() {
            UUID category = UUID.randomUUID();
            Merchant m = Merchant.create(HOUSEHOLD, "Mercado", null, category,
                    List.of(TagName.of("mercado"), TagName.of("#Mercado"), TagName.of("essencial")), NOW);
            assertThat(m.tags()).extracting(TagName::value).containsExactly("essencial", "mercado");

            List<TagName> eleven = IntStream.range(0, 11).mapToObj(i -> TagName.of("t" + i)).toList();
            fails(() -> Merchant.create(HOUSEHOLD, "Mercado", null, category, eleven, NOW),
                    Reason.TOO_MANY_TAGS_ON_MERCHANT);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " "})
        @DisplayName("recusa nome vazio")
        void rejectsName(String name) {
            fails(() -> Merchant.create(HOUSEHOLD, name, null, UUID.randomUUID(), List.of(), NOW),
                    Reason.INVALID_MERCHANT_NAME);
        }

        @Test
        @DisplayName("recusa nome no extrato com mais de 60 caracteres")
        void rejectsStatement() {
            fails(() -> Merchant.create(HOUSEHOLD, "Loja", "x".repeat(61), UUID.randomUUID(), List.of(), NOW),
                    Reason.INVALID_STATEMENT_NAME);
        }

        @Test
        @DisplayName("acha no texto do banco pelo nome no extrato (palavras inteiras) ou pelo nome; o mais longo vence")
        void foundInBankText() {
            UUID category = UUID.randomUUID();
            Merchant padaria = Merchant.create(HOUSEHOLD, "Padaria", null, category, List.of(), NOW);
            Merchant bomGrao = Merchant.create(HOUSEHOLD, "Padaria Bom Grão", "PADARIA BOM GRAO", category, List.of(),
                    NOW);
            Merchant bar = Merchant.create(HOUSEHOLD, "Bar do Zé", "BAR", category, List.of(), NOW);
            List<Merchant> all = List.of(padaria, bomGrao, bar);

            assertThat(Merchant.foundIn(all, "Compra aprovada de R$ 45,90 em Padaria Bom Grão")).contains(bomGrao);
            assertThat(Merchant.foundIn(all, "PADARIA CENTRAL")).contains(padaria);
            assertThat(Merchant.foundIn(all, "BARBEARIA DO CENTRO")).as("só palavras inteiras").isEmpty();
            assertThat(Merchant.foundIn(all, "  ")).isEmpty();
        }
    }
}
