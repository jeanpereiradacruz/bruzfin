package com.bruzfin.api.catalog.domain;

import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.shared.domain.UuidV7;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;

/**
 * Estabelecimento do lar. O nome no extrato (opcional) é como ele aparece no arquivo do banco: a importação
 * compara pela forma normalizada ({@link #statementKey()}), sem acentos nem diferença de maiúsculas.
 * As tags ficam em ordem alfabética, igual ao que a listagem devolve.
 */
@AggregateRoot
public record Merchant(UUID id, UUID householdId, String name, String statementName, UUID categoryId,
        List<TagName> tags, Instant createdAt, Instant updatedAt) {

    public static final int NAME_MAX_LENGTH = 60;
    public static final int MAX_TAGS = 10;

    public Merchant {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(householdId, "householdId");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        name = Names.clean(name);
        if (name.isEmpty() || name.length() > NAME_MAX_LENGTH) {
            throw new CatalogException(Reason.INVALID_MERCHANT_NAME);
        }
        statementName = Names.clean(statementName);
        if (statementName.length() > NAME_MAX_LENGTH) {
            throw new CatalogException(Reason.INVALID_STATEMENT_NAME);
        }
        if (statementName.isEmpty()) {
            statementName = null;
        }
        Set<TagName> unique = new LinkedHashSet<>(tags == null ? List.of() : tags);
        if (unique.size() > MAX_TAGS) {
            throw new CatalogException(Reason.TOO_MANY_TAGS_ON_MERCHANT);
        }
        tags = unique.stream().sorted(java.util.Comparator.comparing(TagName::value)).toList();
    }

    public static Merchant create(UUID householdId, String name, String statementName, UUID categoryId,
            List<TagName> tags, Instant now) {
        return new Merchant(UuidV7.next(), householdId, name, statementName, categoryId, tags, now, now);
    }

    public Merchant edit(String newName, String newStatementName, UUID newCategoryId, List<TagName> newTags,
            Instant now) {
        return new Merchant(id, householdId, newName, newStatementName, newCategoryId, newTags, createdAt, now);
    }

    public String statementKey() {
        return statementName == null ? null : Names.statementKey(statementName);
    }

    /**
     * O estabelecimento que aparece num texto do banco (linha do extrato ou notificação): o nome no extrato, ou o
     * próprio nome, como palavra(s) inteira(s) do texto, sem acentos nem diferença de maiúsculas. Havendo vários,
     * vence o nome no extrato e, entre iguais, o mais longo ("PADARIA BOM GRAO" antes de "PADARIA").
     */
    public static Optional<Merchant> foundIn(Collection<Merchant> merchants, String bankText) {
        if (bankText == null || bankText.isBlank()) {
            return Optional.empty();
        }
        String text = Names.statementKey(bankText);
        Merchant best = null;
        int bestScore = 0;
        for (Merchant m : merchants) {
            int score = 0;
            String statement = m.statementKey();
            if (statement != null && containsWords(text, statement)) {
                score = 1_000 + statement.length();
            } else if (containsWords(text, Names.statementKey(m.name()))) {
                score = Names.statementKey(m.name()).length();
            }
            if (score > bestScore) {
                best = m;
                bestScore = score;
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean containsWords(String text, String key) {
        if (key.isEmpty()) {
            return false;
        }
        for (int at = text.indexOf(key); at >= 0; at = text.indexOf(key, at + 1)) {
            int end = at + key.length();
            boolean startOk = at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1));
            boolean endOk = end == text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (startOk && endOk) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return "Merchant[id=" + id + "]";
    }
}
