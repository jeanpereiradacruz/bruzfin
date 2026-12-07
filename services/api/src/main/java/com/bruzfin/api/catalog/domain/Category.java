package com.bruzfin.api.catalog.domain;

import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.shared.domain.UuidV7;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;

/** Categoria do lar. O limite mensal (opcional) só existe em categorias de saída. */
@AggregateRoot
public record Category(UUID id, UUID householdId, String name, CategoryKind kind, CategoryIcon icon,
        BigDecimal monthlyLimit, Instant createdAt, Instant updatedAt) {

    public static final int NAME_MAX_LENGTH = 40;
    private static final BigDecimal MAX_LIMIT = new BigDecimal("1000000000000");

    public Category {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(householdId, "householdId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(icon, "icon");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        name = Names.clean(name);
        if (name.isEmpty() || name.length() > NAME_MAX_LENGTH) {
            throw new CatalogException(Reason.INVALID_CATEGORY_NAME);
        }
        monthlyLimit = limit(kind, monthlyLimit);
    }

    public static Category create(UUID householdId, String name, CategoryKind kind, CategoryIcon icon,
            BigDecimal monthlyLimit, Instant now) {
        return new Category(UuidV7.next(), householdId, name, kind, icon, monthlyLimit, now, now);
    }

    public Category edit(String newName, CategoryKind newKind, CategoryIcon newIcon, BigDecimal newLimit, Instant now) {
        return new Category(id, householdId, newName, newKind, newIcon, newLimit, createdAt, now);
    }

    private static BigDecimal limit(CategoryKind kind, BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (kind != CategoryKind.EXPENSE) {
            throw new CatalogException(Reason.LIMIT_ONLY_FOR_EXPENSES);
        }
        if (value.signum() <= 0 || value.stripTrailingZeros().scale() > 2 || value.compareTo(MAX_LIMIT) >= 0) {
            throw new CatalogException(Reason.INVALID_LIMIT);
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    /** O nome é dado do usuário: fora de logs. */
    @Override
    public String toString() {
        return "Category[id=" + id + ", kind=" + kind + "]";
    }
}
