package com.bruzfin.api.imports.adapter.out.file;

import com.bruzfin.api.imports.domain.StatementFile;
import com.bruzfin.api.imports.domain.StatementFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CSV com separador ";" (comum nos bancos brasileiros), "," ou tabulação, descoberto pelas primeiras linhas. Aceita
 * campos entre aspas (com aspas duplicadas dentro). É o formato de último caso: aceita qualquer texto.
 */
final class CsvReader implements StatementReader {

    private static final char[] SEPARATORS = {';', ',', '\t'};
    private static final int SAMPLE_LINES = 15;

    @Override
    public boolean accepts(byte[] content) {
        for (int i = 0; i < Math.min(content.length, 4096); i++) {
            if (content[i] == 0) {
                return false;
            }
        }
        return true;
    }

    @Override
    public StatementFile read(byte[] content) {
        String text = TextDecoding.decode(content);
        List<String> lines = text.lines().toList();
        char separator = separator(lines);
        List<List<String>> rows = new ArrayList<>();
        StringBuilder pending = null;
        for (String line : lines) {
            // Campo entre aspas com quebra de linha: junta com a linha seguinte.
            String current = pending == null ? line : pending.append('\n').append(line).toString();
            if (openQuote(current)) {
                pending = new StringBuilder(current);
                continue;
            }
            pending = null;
            rows.add(split(current, separator));
        }
        if (pending != null) {
            rows.add(split(pending.toString(), separator));
        }
        return new StatementFile.Table(StatementFormat.CSV, rows);
    }

    /** O separador que aparece o mesmo número de vezes no maior número de linhas. */
    static char separator(List<String> lines) {
        char best = ';';
        int bestLines = 0;
        for (char candidate : SEPARATORS) {
            Map<Integer, Integer> linesByCount = new HashMap<>();
            lines.stream().filter(l -> !l.isBlank()).limit(SAMPLE_LINES).forEach(line -> {
                int count = split(line, candidate).size() - 1;
                if (count > 0) {
                    linesByCount.merge(count, 1, Integer::sum);
                }
            });
            int consistent = linesByCount.values().stream().max(Integer::compare).orElse(0);
            if (consistent > bestLines) {
                best = candidate;
                bestLines = consistent;
            }
        }
        return best;
    }

    private static boolean openQuote(String line) {
        boolean inside = false;
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) == '"') {
                inside = !inside;
            }
        }
        return inside;
    }

    static List<String> split(String line, char separator) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == separator) {
                cells.add(cell.toString().strip());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString().strip());
        return cells;
    }
}
