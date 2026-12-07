package com.bruzfin.api.catalog.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.catalog.application.port.in.CategoryCommand;
import com.bruzfin.api.catalog.application.port.in.CategoryView;
import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.port.in.TagView;
import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.catalog.domain.CategoryIcon;
import com.bruzfin.api.catalog.domain.CategoryKind;
import com.bruzfin.api.catalog.domain.DefaultCategories;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

@DisplayName("Casos de uso dos cadastros")
class CatalogServicesTest {

    private static final UUID HOUSEHOLD = UUID.randomUUID();
    private static final AccessScope ME = new AccessScope(UUID.randomUUID(), HOUSEHOLD);
    private static final AccessScope OTHER_HOUSEHOLD = new AccessScope(UUID.randomUUID(), UUID.randomUUID());
    private static final AccessScope NO_HOUSEHOLD = new AccessScope(UUID.randomUUID(), null);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), ZoneOffset.UTC);

    private final InMemoryCatalog store = new InMemoryCatalog();
    private final TransactionOperations tx = TransactionOperations.withoutTransaction();
    private final CategoryService categories = new CategoryService(store.categoryRepository,
            store.merchantRepository, tx, CLOCK);
    private final MerchantService merchants = new MerchantService(store.merchantRepository,
            store.categoryRepository, store.tagRepository, tx, CLOCK);
    private final TagService tags = new TagService(store.tagRepository, tx, CLOCK);

    private static void fails(ThrowingCallable call, Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CatalogException.class,
                e -> assertThat(e.reason()).isEqualTo(reason));
    }

    private UUID id(String categoryName) {
        return store.category(categoryName).id();
    }

    @Test
    @DisplayName("sem lar, todos os casos de uso respondem que o lar está em preparação")
    void householdNotReady() {
        fails(() -> categories.list(NO_HOUSEHOLD), Reason.HOUSEHOLD_NOT_READY);
        fails(() -> merchants.list(NO_HOUSEHOLD), Reason.HOUSEHOLD_NOT_READY);
        fails(() -> tags.list(NO_HOUSEHOLD), Reason.HOUSEHOLD_NOT_READY);
    }

    @Nested
    @DisplayName("Categorias")
    class Categories {

        @BeforeEach
        void defaults() {
            categories.list(ME);
        }

        @Test
        @DisplayName("a primeira listagem cria as categorias padrão uma única vez, ordenadas por tipo e nome")
        void seedsOnce() {
            List<CategoryView> again = categories.list(ME);

            assertThat(again).hasSize(DefaultCategories.forHousehold(HOUSEHOLD, CLOCK.instant()).size());
            assertThat(again.getFirst().kind()).isEqualTo(CategoryKind.EXPENSE);
            assertThat(again.getLast().kind()).isEqualTo(CategoryKind.TRANSFER);
            assertThat(again.stream().filter(c -> c.kind() == CategoryKind.EXPENSE).map(CategoryView::name))
                    .isSortedAccordingTo(java.text.Collator.getInstance(java.util.Locale.of("pt", "BR")));
            assertThat(categories.list(OTHER_HOUSEHOLD)).isNotEmpty()
                    .noneMatch(c -> again.stream().anyMatch(mine -> mine.id().equals(c.id())));
        }

        @Test
        @DisplayName("cria e altera; nome repetido (sem diferenciar maiúsculas) é recusado")
        void createsAndEdits() {
            CategoryView pets = categories.create(ME, new CategoryCommand("Pets", CategoryKind.EXPENSE,
                    CategoryIcon.OTHER, new BigDecimal("300")));
            assertThat(pets.monthlyLimit()).isEqualByComparingTo("300.00");

            CategoryView edited = categories.update(ME, pets.id(), new CategoryCommand("Bichos", CategoryKind.EXPENSE,
                    CategoryIcon.FUN, null));
            assertThat(edited.name()).isEqualTo("Bichos");
            assertThat(edited.monthlyLimit()).isNull();

            fails(() -> categories.create(ME, new CategoryCommand("lazer", CategoryKind.EXPENSE, CategoryIcon.FUN,
                    null)), Reason.CATEGORY_NAME_TAKEN);
            fails(() -> categories.update(OTHER_HOUSEHOLD, pets.id(), new CategoryCommand("X", CategoryKind.EXPENSE,
                    CategoryIcon.FUN, null)), Reason.CATEGORY_NOT_FOUND);
        }

        @Test
        @DisplayName("excluir move os estabelecimentos para a categoria de destino do mesmo tipo")
        void deleteMoves() {
            MerchantView padaria = merchants.create(ME, new MerchantCommand("Padaria", null, id("Lazer"), List.of()));

            fails(() -> categories.delete(ME, id("Lazer"), null), Reason.REPLACEMENT_REQUIRED);
            fails(() -> categories.delete(ME, id("Lazer"), id("Salário")), Reason.INVALID_REPLACEMENT);
            fails(() -> categories.delete(ME, id("Lazer"), id("Lazer")), Reason.INVALID_REPLACEMENT);

            UUID alimentacao = id("Alimentação");
            categories.delete(ME, id("Lazer"), alimentacao);

            assertThat(store.merchants.get(padaria.id()).categoryId()).isEqualTo(alimentacao);
            assertThat(categories.list(ME)).noneMatch(c -> c.name().equals("Lazer"))
                    .filteredOn(c -> c.id().equals(alimentacao)).singleElement()
                    .extracting(CategoryView::merchantCount).isEqualTo(1);
        }

        @Test
        @DisplayName("a última categoria de um tipo não pode ser excluída nem mudar de tipo")
        void keepsOnePerKind() {
            UUID transfer = id("Transferência / fatura");

            fails(() -> categories.delete(ME, transfer, id("Moradia")), Reason.LAST_CATEGORY_OF_KIND);
            fails(() -> categories.update(ME, transfer, new CategoryCommand("Transferência", CategoryKind.EXPENSE,
                    CategoryIcon.SWAP, null)), Reason.LAST_CATEGORY_OF_KIND);
        }

        @Test
        @DisplayName("limite de 100 categorias por lar")
        void limit() {
            int existing = categories.list(ME).size();
            for (int i = existing; i < CategoryService.MAX_CATEGORIES; i++) {
                categories.create(ME, new CategoryCommand("Categoria " + i, CategoryKind.EXPENSE, CategoryIcon.OTHER,
                        null));
            }
            fails(() -> categories.create(ME, new CategoryCommand("Mais uma", CategoryKind.EXPENSE, CategoryIcon.OTHER,
                    null)), Reason.TOO_MANY_CATEGORIES);
        }
    }

    @Nested
    @DisplayName("Estabelecimentos e tags")
    class MerchantsAndTags {

        @BeforeEach
        void defaults() {
            categories.list(ME);
        }

        @Test
        @DisplayName("criar com tags novas cria as tags; a contagem de uso acompanha")
        void createsTags() {
            tags.create(ME, "mercado");
            MerchantView mercado = merchants.create(ME, new MerchantCommand("Supermercado Pão de Mel",
                    "SUPERMERC PAO DE MEL", id("Alimentação"), List.of("#Mercado", "Essencial")));

            assertThat(mercado.tags()).containsExactly("essencial", "mercado");
            assertThat(tags.list(ME)).extracting(TagView::name, TagView::usage)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("essencial", 1),
                            org.assertj.core.groups.Tuple.tuple("mercado", 1));
        }

        @Test
        @DisplayName("nome e nome no extrato são únicos no lar; o extrato compara sem acentos")
        void unique() {
            merchants.create(ME, new MerchantCommand("Padaria", "Padaria Pão", id("Alimentação"), List.of()));

            fails(() -> merchants.create(ME, new MerchantCommand("PADARIA", null, id("Alimentação"), List.of())),
                    Reason.MERCHANT_NAME_TAKEN);
            fails(() -> merchants.create(ME, new MerchantCommand("Outra", "padaria pao", id("Alimentação"), List.of())),
                    Reason.STATEMENT_NAME_TAKEN);
        }

        @Test
        @DisplayName("a categoria precisa ser do mesmo lar")
        void categoryOfHousehold() {
            UUID otherCategory = categories.list(OTHER_HOUSEHOLD).getFirst().id();

            fails(() -> merchants.create(ME, new MerchantCommand("Loja", null, otherCategory, List.of())),
                    Reason.CATEGORY_NOT_FOUND);
            fails(() -> merchants.create(ME, new MerchantCommand("Loja", null, null, List.of())),
                    Reason.CATEGORY_NOT_FOUND);
        }

        @Test
        @DisplayName("editar troca categoria e tags; excluir remove")
        void editsAndDeletes() {
            MerchantView posto = merchants.create(ME, new MerchantCommand("Posto", null, id("Lazer"), List.of("a")));

            MerchantView edited = merchants.update(ME, posto.id(), new MerchantCommand("Posto Avenida", "POSTO AV",
                    id("Transporte"), List.of("combustivel")));
            assertThat(edited.categoryId()).isEqualTo(id("Transporte"));
            assertThat(edited.tags()).containsExactly("combustivel");
            assertThat(edited.statementName()).isEqualTo("POSTO AV");

            merchants.delete(ME, posto.id());
            assertThat(merchants.list(ME)).isEmpty();
            fails(() -> merchants.delete(ME, posto.id()), Reason.MERCHANT_NOT_FOUND);
        }

        @Test
        @DisplayName("renomear e excluir tag reflete nos estabelecimentos; nome repetido é recusado")
        void tagLifecycle() {
            MerchantView farmacia = merchants.create(ME, new MerchantCommand("Farmácia", null, id("Saúde"),
                    List.of("farmacia", "saude")));
            UUID farmaciaTag = tags.list(ME).stream().filter(t -> t.name().equals("farmacia")).findFirst()
                    .orElseThrow().id();

            fails(() -> tags.rename(ME, farmaciaTag, "saude"), Reason.TAG_NAME_TAKEN);
            fails(() -> tags.create(ME, "Saúde"), Reason.TAG_NAME_TAKEN);

            assertThat(tags.rename(ME, farmaciaTag, "Remédios").name()).isEqualTo("remedios");
            assertThat(merchants.list(ME).getFirst().tags()).contains("remedios");

            tags.delete(ME, farmaciaTag);
            assertThat(store.merchants.get(farmacia.id()).tags()).extracting(t -> t.value()).containsExactly("saude");
            fails(() -> tags.delete(OTHER_HOUSEHOLD, farmaciaTag), Reason.TAG_NOT_FOUND);
        }
    }
}
