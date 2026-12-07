package com.bruzfin.api.catalog.domain;

import java.text.Normalizer;
import java.util.Locale;

/** Limpeza de nomes digitados pelo usuário. */
final class Names {

    private Names() {
    }

    /** Sem espaços nas pontas e com espaços internos simples. */
    static String clean(String value) {
        return value == null ? "" : value.strip().replaceAll("\\s+", " ");
    }

    /** Forma de comparação do nome no extrato: sem acentos, maiúsculas e espaços simples ("Padaria Pão" → "PADARIA PAO"). */
    static String statementKey(String value) {
        String decomposed = Normalizer.normalize(clean(value), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").toUpperCase(Locale.ROOT);
    }
}
