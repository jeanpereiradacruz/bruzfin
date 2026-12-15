package com.bruzfin.api.imports.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Extrato lido do arquivo. Planilhas (CSV, XLSX) chegam como tabela de textos e precisam das colunas; o OFX já
 * traz cada lançamento com data, valor (negativo é saída) e identificador.
 */
public sealed interface StatementFile {

    StatementFormat format();

    /** Linhas e células como texto; datas de planilha em ISO (2026-11-02) e números com ponto decimal. */
    record Table(StatementFormat format, List<List<String>> rows) implements StatementFile {

        public Table {
            rows = rows.stream().map(List::copyOf).toList();
        }

        @Override
        public String toString() {
            return "Table[format=" + format + ", rows=" + rows.size() + "]";
        }
    }

    record Ledger(List<LedgerLine> lines) implements StatementFile {

        public Ledger {
            lines = List.copyOf(lines);
        }

        @Override
        public StatementFormat format() {
            return StatementFormat.OFX;
        }

        @Override
        public String toString() {
            return "Ledger[lines=" + lines.size() + "]";
        }
    }

    /** Lançamento do OFX; data ou valor nulos quando o banco mandou algo que não dá para ler. */
    record LedgerLine(String id, LocalDate date, BigDecimal amount, String text) {

        @Override
        public String toString() {
            return "LedgerLine[date=" + date + "]";
        }
    }
}
