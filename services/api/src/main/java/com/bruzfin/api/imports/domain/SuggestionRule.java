package com.bruzfin.api.imports.domain;

import java.util.List;
import java.util.Optional;

/**
 * Um elo da cadeia de sugestões (Chain of Responsibility): responde se souber, senão passa para o próximo.
 */
@FunctionalInterface
public interface SuggestionRule {

    Optional<Suggestion> suggest(SuggestionRequest request);

    /** O que as regras olham: o texto do banco (limpo e normalizado) e a direção. */
    record SuggestionRequest(String bankText, String textKey, boolean income) {
    }

    /** Pergunta a cada regra, na ordem; a primeira que responder vence. Nenhuma: sem sugestão. */
    static Suggestion chain(List<SuggestionRule> rules, SuggestionRequest request) {
        for (SuggestionRule rule : rules) {
            Optional<Suggestion> found = rule.suggest(request);
            if (found.isPresent()) {
                return found.get();
            }
        }
        return Suggestion.NONE;
    }
}
