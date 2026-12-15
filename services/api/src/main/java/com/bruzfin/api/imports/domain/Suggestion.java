package com.bruzfin.api.imports.domain;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * O que a fila sugere para o lançamento. {@code STATEMENT}: um estabelecimento cadastrado aparece no texto;
 * {@code HISTORY}: o mesmo texto já foi confirmado antes; {@code NONE}: o usuário escolhe.
 */
public record Suggestion(Source source, UUID merchantId, UUID categoryId, List<String> tags) {

    public enum Source {
        STATEMENT, HISTORY, NONE
    }

    public static final Suggestion NONE = new Suggestion(Source.NONE, null, null, List.of());

    public Suggestion {
        Objects.requireNonNull(source, "source");
        tags = tags == null ? List.of() : List.copyOf(tags);
    }
}
