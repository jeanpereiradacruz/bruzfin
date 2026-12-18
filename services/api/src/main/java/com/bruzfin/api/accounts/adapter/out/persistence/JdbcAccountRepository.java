package com.bruzfin.api.accounts.adapter.out.persistence;

import com.bruzfin.api.accounts.application.port.out.AccountRepository;
import com.bruzfin.api.accounts.domain.Account;
import com.bruzfin.api.accounts.domain.AccountException;
import com.bruzfin.api.accounts.domain.AccountException.Reason;
import com.bruzfin.api.accounts.domain.AccountId;
import com.bruzfin.api.accounts.domain.AccountName;
import com.bruzfin.api.accounts.domain.AccountType;
import com.bruzfin.api.accounts.domain.CardTerms;
import com.bruzfin.api.accounts.domain.Visibility;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * SQL com a regra de visibilidade explícita; a Row-Level Security (migração V4) aplica a mesma regra no banco.
 * A visibilidade e o dono da conta que paga a fatura são copiados para o cartão: a chave estrangeira com
 * ON UPDATE CASCADE mantém a cópia em dia e a restrição {@code account_payment_visible_ck} recusa a mudança
 * que esconderia a conta de quem vê o cartão.
 */
@SecondaryAdapter
public final class JdbcAccountRepository implements AccountRepository {

    private static final String COLUMNS = """
            id, household_id, owner_id, type, name, visibility, include_in_total, opening_balance,
            credit_limit, closing_day, due_day, payment_account_id, created_at, updated_at""";

    private static final String VISIBLE = """
            household_id = :household and (visibility = 'SHARED' or owner_id = :user)""";

    private final JdbcClient jdbc;

    public JdbcAccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Account> visible(AccessScope viewer) {
        return jdbc.sql("select " + COLUMNS + " from account where " + VISIBLE + " order by created_at, id")
                .params(viewerParams(viewer))
                .query(JdbcAccountRepository::account)
                .list();
    }

    @Override
    public Optional<Account> find(AccessScope viewer, AccountId id) {
        return jdbc.sql("select " + COLUMNS + " from account where id = :id and " + VISIBLE)
                .params(viewerParams(viewer))
                .param("id", id.value())
                .query(JdbcAccountRepository::account)
                .optional();
    }

    @Override
    public void insert(Account account) {
        jdbc.sql("""
                        insert into account (id, household_id, owner_id, type, name, visibility, include_in_total,
                            opening_balance, credit_limit, closing_day, due_day, payment_account_id,
                            payment_visibility, payment_owner_id, created_at, updated_at)
                        values (:id, :household, :owner, :type, :name, :visibility, :includeInTotal,
                            :openingBalance, :creditLimit, :closingDay, :dueDay, :payment,
                            (select p.visibility from account p where p.id = :payment),
                            (select p.owner_id from account p where p.id = :payment),
                            :createdAt, :updatedAt)""")
                .params(params(account))
                .update();
    }

    @Override
    public void update(Account account) {
        try {
            jdbc.sql("""
                            update account set type = :type, name = :name, visibility = :visibility,
                                include_in_total = :includeInTotal, opening_balance = :openingBalance,
                                credit_limit = :creditLimit, closing_day = :closingDay, due_day = :dueDay,
                                payment_account_id = :payment,
                                payment_visibility = (select p.visibility from account p where p.id = :payment),
                                payment_owner_id = (select p.owner_id from account p where p.id = :payment),
                                updated_at = :updatedAt
                            where id = :id and household_id = :household""")
                    .params(params(account))
                    .update();
        } catch (DataIntegrityViolationException e) {
            if (violated(e, "account_payment_visible_ck")) {
                throw new AccountException(Reason.PAYS_SOMEONE_ELSES_CARD);
            }
            throw e;
        }
    }

    @Override
    public void delete(AccountId id) {
        try {
            jdbc.sql("delete from account where id = ?").param(id.value()).update();
        } catch (DataIntegrityViolationException e) {
            if (violated(e, "account_payment_account_fk")) {
                throw new AccountException(Reason.PAYS_A_CARD);
            }
            throw e;
        }
    }

    @Override
    public int countVisible(AccessScope viewer) {
        return jdbc.sql("select count(*) from account where " + VISIBLE)
                .params(viewerParams(viewer))
                .query(Integer.class)
                .single();
    }

    @Override
    public boolean any(UUID householdId) {
        return jdbc.sql("select exists (select 1 from account where household_id = ?)")
                .param(householdId)
                .query(Boolean.class)
                .single();
    }

    /** O nome da restrição vem na mensagem principal do PostgreSQL (o DETAIL, com a linha, fica de fora). */
    private static boolean violated(DataIntegrityViolationException e, String constraint) {
        String message = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
        return message != null && message.contains("\"" + constraint + "\"");
    }

    private static Map<String, Object> viewerParams(AccessScope viewer) {
        return Map.of("household", viewer.household().orElseThrow(), "user", viewer.userId());
    }

    private static Map<String, Object> params(Account account) {
        CardTerms card = account.card();
        Map<String, Object> params = new HashMap<>();
        params.put("id", account.id().value());
        params.put("household", account.householdId());
        params.put("owner", account.ownerId());
        params.put("type", account.type().name());
        params.put("name", account.name().value());
        params.put("visibility", account.visibility().name());
        params.put("includeInTotal", account.includeInTotal());
        params.put("openingBalance", account.openingBalance());
        params.put("creditLimit", card == null ? null : card.creditLimit());
        params.put("closingDay", card == null ? null : card.closingDay());
        params.put("dueDay", card == null ? null : card.dueDay());
        params.put("payment", card == null ? null : card.payment().map(AccountId::value).orElse(null));
        params.put("createdAt", account.createdAt().atOffset(ZoneOffset.UTC));
        params.put("updatedAt", account.updatedAt().atOffset(ZoneOffset.UTC));
        return params;
    }

    private static AccountId paymentAccount(UUID id) {
        return id == null ? null : new AccountId(id);
    }

    private static Account account(ResultSet rs, int row) throws SQLException {
        AccountType type = AccountType.valueOf(rs.getString("type"));
        CardTerms card = type.isCard()
                ? new CardTerms(rs.getBigDecimal("credit_limit"), rs.getInt("closing_day"), rs.getInt("due_day"),
                        paymentAccount(rs.getObject("payment_account_id", UUID.class)))
                : null;
        return new Account(new AccountId(rs.getObject("id", UUID.class)), rs.getObject("household_id", UUID.class),
                rs.getObject("owner_id", UUID.class), type, new AccountName(rs.getString("name")),
                Visibility.valueOf(rs.getString("visibility")), rs.getBoolean("include_in_total"),
                rs.getBigDecimal("opening_balance"), card, instant(rs, "created_at"), instant(rs, "updated_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }
}
