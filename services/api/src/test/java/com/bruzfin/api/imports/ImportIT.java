package com.bruzfin.api.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.TestcontainersConfiguration;
import com.bruzfin.api.accounts.application.port.in.AccountCommand;
import com.bruzfin.api.accounts.application.port.in.AccountView;
import com.bruzfin.api.accounts.application.service.AccountService;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.catalog.application.port.in.MerchantCommand;
import com.bruzfin.api.catalog.application.port.in.MerchantView;
import com.bruzfin.api.catalog.application.service.CategoryService;
import com.bruzfin.api.catalog.application.service.MerchantService;
import com.bruzfin.api.imports.application.port.in.ConfirmCommand;
import com.bruzfin.api.imports.application.port.in.IncomingItem;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.AddResult;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.BulkResult;
import com.bruzfin.api.imports.application.port.in.ImportUseCases.ImportResult;
import com.bruzfin.api.imports.application.service.ImportService;
import com.bruzfin.api.imports.application.service.ReviewService;
import com.bruzfin.api.imports.domain.ColumnMapping;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.Suggestion;
import com.bruzfin.api.shared.tenancy.AccessScope;
import com.bruzfin.api.shared.tenancy.AccessScopeHolder;
import com.bruzfin.api.transactions.application.port.in.TransactionCommand;
import com.bruzfin.api.transactions.application.port.in.TransactionView;
import com.bruzfin.api.transactions.application.service.TransactionService;
import com.bruzfin.api.transactions.domain.Direction;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Importação de extrato com o PostgreSQL real: tudo vai para "Para revisar", sem repetir ao reenviar. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("Importação de extrato")
class ImportIT {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 2);

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private ReviewService review;

    @Autowired
    private ImportService imports;

    @Autowired
    private TransactionService entries;

    @Autowired
    private AccountService accounts;

    @Autowired
    private CategoryService categories;

    @Autowired
    private MerchantService merchants;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void clearScope() {
        AccessScopeHolder.clear();
    }

    private List<AccessScope> household(int members) {
        UUID household = UUID.randomUUID();
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(
                TestcontainersConfiguration.appJdbcUrl(postgres), postgres.getUsername(), postgres.getPassword()));
        admin.update("insert into household (id, name, created_at, updated_at) values (?, 'Lar', now(), now())",
                household);
        List<AccessScope> scopes = new ArrayList<>();
        for (int i = 0; i < members; i++) {
            UUID user = UUID.randomUUID();
            admin.update("insert into app_user (id, keycloak_sub, email, name, created_at, updated_at) "
                    + "values (?, ?, ?, 'Pessoa', now(), now())", user, "sub-" + user, user + "@bruzfin.local");
            admin.update("insert into household_member (household_id, user_id, role, joined_at) values (?, ?, ?, now())",
                    household, user, i == 0 ? "OWNER" : "MEMBER");
            scopes.add(new AccessScope(user, household));
        }
        return scopes;
    }

    private <T> T as(AccessScope scope, Supplier<T> action) {
        AccessScopeHolder.set(scope);
        try {
            return action.get();
        } finally {
            AccessScopeHolder.clear();
        }
    }

    private UUID category(AccessScope scope, String name) {
        return as(scope, () -> categories.list(scope)).stream().filter(c -> c.name().equals(name)).findFirst()
                .orElseThrow().id();
    }

    private AccountView account(AccessScope scope, Visibility visibility) {
        return as(scope, () -> accounts.create(scope, new AccountCommand(AccountType.CHECKING, "Conta " + visibility,
                visibility, true, BigDecimal.ZERO, null, null, null, null)));
    }

    private ReviewItem add(AccessScope scope, ReviewOrigin origin, AccountView account, String amount, LocalDate date,
            String text, String key) {
        AddResult result = as(scope, () -> review.add(scope, origin, List.of(
                new IncomingItem(account.id(), false, new BigDecimal(amount), date, text, key))));
        return result.created().isEmpty() ? null : result.created().getFirst();
    }

    private AccountView card(AccessScope scope) {
        UUID payer = account(scope, Visibility.SHARED).id();
        return as(scope, () -> accounts.create(scope, new AccountCommand(AccountType.CREDIT_CARD, "Cartão",
                Visibility.SHARED, true, null, new BigDecimal("5000"), 1, 10, payer)));
    }

    private ImportResult importFile(AccessScope scope, AccountView account, byte[] content, ColumnMapping mapping) {
        return as(scope, () -> imports.importFile(scope, account.id(), content, mapping, null));
    }

    private List<ReviewItem> pending(AccessScope scope) {
        return as(scope, () -> review.pending(scope));
    }

    private static final String BANK_CSV = """
            Extrato de conta corrente
            Agência;1234;Conta;56789-0

            Data;Histórico;Documento;Valor;Saldo
            01/11/2026;SALDO ANTERIOR;;;1.000,00
            02/11/2026;COMPRA CARTAO PADARIA BOM GRAO;111;-45,90;954,10
            02/11/2026;COMPRA CARTAO PADARIA BOM GRAO;112;-45,90;908,20
            03/11/2026;PIX RECEBIDO MARIA;113;1.200,00;2.108,20
            ;linha quebrada;;;
            04/11/2026;TARIFA ZERADA;;0,00;2.108,20
            """;

    @Test
    @DisplayName("CSV do banco: reconhece colunas, sinal, sugestão; saldo e zerado ficam de fora; reenviar não repete")
    void bankCsv() {
        AccessScope me = household(1).getFirst();
        UUID food = category(me, "Alimentação");
        MerchantView bakery = as(me, () -> merchants.create(me, new MerchantCommand("Padaria Bom Grão",
                "PADARIA BOM GRAO", food, List.of())));
        AccountView checking = account(me, Visibility.SHARED);
        byte[] csv = BANK_CSV.getBytes(Charset.forName("windows-1252"));

        assertThat(importFile(me, checking, csv, null))
                .as("duas compras iguais no mesmo dia são duas").isEqualTo(new ImportResult(
                        com.bruzfin.api.imports.domain.StatementFormat.CSV, 3, 3, 0, 0, 3));
        List<ReviewItem> queue = pending(me);
        assertThat(queue).hasSize(3);
        assertThat(queue).filteredOn(ReviewItem::income).singleElement().satisfies(pix -> {
            assertThat(pix.amount()).isEqualByComparingTo("1200.00");
            assertThat(pix.origin()).isEqualTo(ReviewOrigin.FILE);
        });
        assertThat(queue).filteredOn(i -> !i.income()).hasSize(2).allSatisfy(purchase -> {
            assertThat(purchase.amount()).isEqualByComparingTo("45.90");
            assertThat(purchase.suggestion().merchantId()).isEqualTo(bakery.id());
        });

        assertThat(importFile(me, checking, csv, null).repeated()).as("mesmo arquivo de novo").isEqualTo(3);
        assertThat(pending(me)).hasSize(3);
    }

    @Test
    @DisplayName("planilha de cartão: positivo é compra e negativo é pagamento; colunas escolhidas à mão")
    void cardWithMapping() {
        AccessScope me = household(1).getFirst();
        AccountView card = card(me);
        byte[] csv = """
                2026-11-02,Padaria,45.90,x
                2026-11-05,Pagamento recebido,-500,y
                """.getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> importFile(me, card, csv, null)).isInstanceOfSatisfying(ImportsException.class,
                e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.COLUMNS_REQUIRED));
        assertThat(importFile(me, card, csv, new ColumnMapping(0, 1, 2)).added()).isEqualTo(2);
        assertThat(pending(me)).extracting(ReviewItem::income, i -> i.amount().toPlainString())
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(false, "45.90"),
                        org.assertj.core.groups.Tuple.tuple(true, "500.00"));
    }

    @Test
    @DisplayName("OFX: lançamento manual vira duplicado; a notificação depois casa com o item do arquivo")
    void ofxAndDuplicates() {
        AccessScope me = household(1).getFirst();
        UUID food = category(me, "Alimentação");
        AccountView checking = account(me, Visibility.SHARED);
        UUID manual = as(me, () -> entries.create(me, new TransactionCommand(checking.id(), Direction.OUT,
                new BigDecimal("80.00"), "Mercado", null, food, DAY, List.of()))).id();
        String ofx = """
                OFXHEADER:100
                <OFX><BANKTRANLIST>
                <STMTTRN><DTPOSTED>20261102<TRNAMT>-80.00<FITID>A1<MEMO>MERCADO X</STMTTRN>
                <STMTTRN><DTPOSTED>20261103<TRNAMT>-32.00<FITID>A2<MEMO>MOBI VIAGEM</STMTTRN>
                </BANKTRANLIST></OFX>
                """;

        ImportResult result = importFile(me, checking, ofx.getBytes(StandardCharsets.UTF_8), null);
        assertThat(result.added()).isEqualTo(2);
        assertThat(result.duplicates()).isEqualTo(1);
        assertThat(pending(me)).filteredOn(ReviewItem::duplicate).singleElement()
                .satisfies(i -> assertThat(i.duplicateEntryId()).isEqualTo(manual));

        ReviewItem ride = pending(me).stream().filter(i -> !i.duplicate()).findFirst().orElseThrow();
        AddResult notified = as(me, () -> review.add(me, ReviewOrigin.NOTIFICATION, List.of(new IncomingItem(
                checking.id(), false, new BigDecimal("32.00"), DAY.plusDays(1), "Compra MOBI VIAGEM", "n-1"))));
        assertThat(notified.created().getFirst().duplicateItemId()).isEqualTo(ride.id());
        assertThat(importFile(me, checking, ofx.getBytes(StandardCharsets.UTF_8), null).repeated()).isEqualTo(2);
    }
}
