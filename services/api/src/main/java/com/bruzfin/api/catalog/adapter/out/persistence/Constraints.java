package com.bruzfin.api.catalog.adapter.out.persistence;

import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;

/** Traduz restrições violadas em regras do domínio. O nome vem na mensagem principal do PostgreSQL (o DETAIL fica de fora). */
final class Constraints {

    private static final Map<String, Reason> REASONS = Map.of(
            "category_name_uk", Reason.CATEGORY_NAME_TAKEN,
            "merchant_name_uk", Reason.MERCHANT_NAME_TAKEN,
            "merchant_statement_uk", Reason.STATEMENT_NAME_TAKEN,
            "tag_name_uk", Reason.TAG_NAME_TAKEN,
            "merchant_category_fk", Reason.CATEGORY_NOT_FOUND);

    private Constraints() {
    }

    static <T> T translate(Supplier<T> statement) {
        try {
            return statement.get();
        } catch (DataIntegrityViolationException e) {
            String message = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (message != null) {
                for (Map.Entry<String, Reason> entry : REASONS.entrySet()) {
                    if (message.contains("\"" + entry.getKey() + "\"")) {
                        throw new CatalogException(entry.getValue());
                    }
                }
            }
            throw e;
        }
    }

    static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }
}
