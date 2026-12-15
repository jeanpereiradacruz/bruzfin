package com.bruzfin.api.imports.domain;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Texto do banco (linha do extrato ou notificação), como chegou e na forma de comparação. */
public final class BankText {

    public static final int MAX_LENGTH = 200;
    /** Tamanho da descrição de um lançamento. */
    public static final int DESCRIPTION_LENGTH = 60;

    private BankText() {
    }

    /** Sem espaços nas pontas nem repetidos; vazio ou longo demais é recusado. */
    public static String clean(String text) {
        String clean = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (clean.isEmpty() || clean.length() > MAX_LENGTH) {
            throw new ImportsException(ImportsException.Reason.INVALID_TEXT);
        }
        return clean;
    }

    /**
     * Forma de comparação: sem acentos, maiúsculas, só palavras, sem números nem "R$". Valores e datas mudam a cada
     * compra no mesmo lugar ("Compra de R$ 32,00 em MOBI*VIAGEM" e "... R$ 18,50 ...") e não podem separá-las.
     */
    public static String key(String clean) {
        String decomposed = Normalizer.normalize(clean, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String words = decomposed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", " ");
        return Arrays.stream(words.split(" "))
                .filter(w -> !w.isEmpty() && !w.equals("R") && w.chars().noneMatch(Character::isDigit))
                .collect(Collectors.joining(" "));
    }

    /** Descrição do lançamento quando não há estabelecimento: o começo do texto do banco. */
    public static String description(String clean) {
        return clean.length() <= DESCRIPTION_LENGTH ? clean : clean.substring(0, DESCRIPTION_LENGTH).strip();
    }
}
