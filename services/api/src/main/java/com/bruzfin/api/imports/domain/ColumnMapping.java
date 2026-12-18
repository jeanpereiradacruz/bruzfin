package com.bruzfin.api.imports.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

/** Quais colunas da planilha têm a data, a descrição e o valor (a partir de 0). */
public record ColumnMapping(int date, int description, int amount) {

    /** Cabeçalho procurado só no começo: depois disso são lançamentos. */
    public static final int HEADER_SEARCH_ROWS = 30;
    private static final List<String> DESCRIPTION_WORDS = List.of("DESCRICAO", "HISTORICO", "LANCAMENTO", "TITLE",
            "TITULO", "ESTABELECIMENTO", "DESCRIPTION", "MEMO", "DETALHE", "DETALHES");

    public ColumnMapping {
        if (date < 0 || description < 0 || amount < 0 || date == description || date == amount
                || description == amount) {
            throw new ImportsException(ImportsException.Reason.INVALID_COLUMNS);
        }
    }

    /** O cabeçalho nas primeiras linhas (data e valor reconhecidos) e as colunas dele. */
    public static Optional<Header> findHeader(List<List<String>> rows) {
        for (int i = 0; i < Math.min(rows.size(), HEADER_SEARCH_ROWS); i++) {
            Optional<ColumnMapping> mapping = detect(rows.get(i));
            if (mapping.isPresent()) {
                return Optional.of(new Header(i, mapping.get()));
            }
        }
        return Optional.empty();
    }

    /** Reconhece "Data", "Descrição"/"Histórico"/"Lançamento"/"title" e "Valor"/"amount", sem acento e caixa. */
    public static Optional<ColumnMapping> detect(List<String> header) {
        List<String> keys = header.stream().map(ColumnMapping::key).toList();
        List<Integer> taken = new ArrayList<>();
        Optional<Integer> date = find(keys, taken, k -> k.equals("DATA") || k.equals("DATE"),
                k -> k.startsWith("DATA ") || k.startsWith("DATE ") || k.equals("DT") || k.startsWith("DT "));
        date.ifPresent(taken::add);
        Optional<Integer> amount = find(keys, taken, k -> k.equals("VALOR") || k.equals("AMOUNT"),
                k -> amountWord(k) && inReais(k), k -> amountWord(k) && !foreign(k));
        amount.ifPresent(taken::add);
        Optional<Integer> description = find(keys, taken, DESCRIPTION_WORDS::contains,
                k -> DESCRIPTION_WORDS.stream().anyMatch(w -> (" " + k + " ").contains(" " + w + " ")));
        if (date.isEmpty() || amount.isEmpty() || description.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ColumnMapping(date.get(), description.get(), amount.get()));
    }

    private static boolean amountWord(String key) {
        return (key.contains("VALOR") || key.contains("AMOUNT") || key.contains("QUANTIA")) && !key.contains("SALDO");
    }

    /** "Valor (em R$)", "Valor BRL", "Valor em reais": a coluna em reais vence as outras (ex.: fatura do C6). */
    private static boolean inReais(String key) {
        String spaced = " " + key + " ";
        return spaced.contains(" R ") || spaced.contains(" BRL ") || spaced.contains(" REAIS ");
    }

    /** Coluna em dólar ou cotação: nunca é o valor lançado. */
    private static boolean foreign(String key) {
        String spaced = " " + key + " ";
        return spaced.contains(" US ") || spaced.contains(" USD ") || spaced.contains(" DOLAR ")
                || spaced.contains(" DOLARES ") || spaced.contains(" COTACAO ");
    }

    @SafeVarargs
    private static Optional<Integer> find(List<String> keys, List<Integer> taken, Predicate<String>... tests) {
        for (Predicate<String> test : tests) {
            for (int i = 0; i < keys.size(); i++) {
                if (!taken.contains(i) && test.test(keys.get(i))) {
                    return Optional.of(i);
                }
            }
        }
        return Optional.empty();
    }

    private static String key(String cell) {
        String text = cell == null ? "" : Normalizer.normalize(cell, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", " ").strip();
    }

    /** Linha do cabeçalho e as colunas reconhecidas nela. */
    public record Header(int row, ColumnMapping mapping) {
    }
}
