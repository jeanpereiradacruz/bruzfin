package com.bruzfin.api.imports.adapter.out.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.StatementFile;
import com.bruzfin.api.imports.domain.StatementFile.Ledger;
import com.bruzfin.api.imports.domain.StatementFile.LedgerLine;
import com.bruzfin.api.imports.domain.StatementFile.Table;
import com.bruzfin.api.imports.domain.StatementFormat;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@DisplayName("Leitura de extratos (CSV, XLSX/XLS, OFX)")
class StatementFileReaderTest {

    private final StatementFileReader reader = new StatementFileReader();

    private Table table(String text, Charset charset) {
        StatementFile file = reader.read(text.getBytes(charset));
        assertThat(file).isInstanceOf(Table.class);
        return (Table) file;
    }

    @Test
    @DisplayName("CSV com \";\", Windows-1252, aspas e valores com vírgula")
    void csvSemicolon() {
        Table t = table("""
                Data;Histórico;Valor
                02/11/2026;"PADARIA ""BOM"" GRÃO; CENTRO";-1.234,56
                03/11/2026;PIX RECEBIDO;100,00
                """, Charset.forName("windows-1252"));
        assertThat(t.format()).isEqualTo(StatementFormat.CSV);
        assertThat(t.rows()).containsExactly(List.of("Data", "Histórico", "Valor"),
                List.of("02/11/2026", "PADARIA \"BOM\" GRÃO; CENTRO", "-1.234,56"),
                List.of("03/11/2026", "PIX RECEBIDO", "100,00"));
    }

    @Test
    @DisplayName("CSV com \",\" e BOM (exportação de cartão)")
    void csvComma() {
        Table t = table("﻿date,title,amount\n2026-11-02,Padaria,45.90\n2026-11-03,\"Loja, Centro\",10\n",
                StandardCharsets.UTF_8);
        assertThat(t.rows().get(0)).containsExactly("date", "title", "amount");
        assertThat(t.rows().get(2)).containsExactly("2026-11-03", "Loja, Centro", "10");
    }

    @Test
    @DisplayName("XLSX: primeira aba, datas em ISO e números com ponto")
    void xlsx() throws IOException {
        Table t = (Table) reader.read(spreadsheet(new XSSFWorkbook()));
        assertThat(t.format()).isEqualTo(StatementFormat.XLSX);
        assertThat(t.rows()).containsExactly(List.of("Data", "Descrição", "Valor"),
                List.of("2026-11-02", "PADARIA", "-45.90"), List.of("2026-11-03", "PIX", "100"));
    }

    @Test
    @DisplayName("XLS antigo também")
    void xls() throws IOException {
        Table t = (Table) reader.read(spreadsheet(new HSSFWorkbook()));
        assertThat(t.rows().get(1)).containsExactly("2026-11-02", "PADARIA", "-45.90");
    }

    @Test
    @DisplayName("OFX 1 (SGML) em Windows-1252: data, valor, FITID e NAME + MEMO")
    void ofxSgml() {
        String ofx = """
                OFXHEADER:100
                DATA:OFXSGML
                CHARSET:1252

                <OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><BANKTRANLIST>
                <STMTTRN>
                <TRNTYPE>DEBIT
                <DTPOSTED>20261102120000[-3:BRT]
                <TRNAMT>-45.90
                <FITID>2026110201
                <MEMO>Compra no débito PADARIA PÃO &amp; CIA
                </STMTTRN>
                <STMTTRN>
                <TRNTYPE>CREDIT
                <DTPOSTED>20261103
                <TRNAMT>100,00
                <FITID>2026110301
                <NAME>PIX RECEBIDO
                <MEMO>PIX RECEBIDO
                </STMTTRN>
                </BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>
                """;
        Ledger l = (Ledger) reader.read(ofx.getBytes(Charset.forName("windows-1252")));
        assertThat(l.lines()).containsExactly(
                new LedgerLine("2026110201", LocalDate.of(2026, 11, 2), new BigDecimal("-45.90"),
                        "Compra no débito PADARIA PÃO & CIA"),
                new LedgerLine("2026110301", LocalDate.of(2026, 11, 3), new BigDecimal("100.00"), "PIX RECEBIDO"));
    }

    @Test
    @DisplayName("OFX 2 (XML) sem ler DTD nem entidades")
    void ofxXml() {
        String ofx = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]>
                <?OFX OFXHEADER="200" VERSION="220"?>
                <OFX><STMTTRN><DTPOSTED>20261102</DTPOSTED><TRNAMT>-10.00</TRNAMT><FITID>a1</FITID>
                <NAME>&e;</NAME></STMTTRN></OFX>""";
        Ledger l = (Ledger) reader.read(ofx.getBytes(StandardCharsets.UTF_8));
        assertThat(l.lines()).singleElement().satisfies(line -> {
            assertThat(line.amount()).isEqualByComparingTo("-10");
            assertThat(line.text()).isEqualTo("&e;");
        });
    }

    @Test
    @DisplayName("OFX com <STMTTRN> sem fechamento é lido em tempo linear")
    @Timeout(5)
    void ofxUnclosedTransactions() {
        String ofx = "OFXHEADER:100\n<OFX><STMTTRN><TRNAMT>-1.00</TRNAMT></stmttrn>" + "<STMTTRN>a".repeat(200_000);
        Ledger l = (Ledger) reader.read(ofx.getBytes(StandardCharsets.US_ASCII));
        assertThat(l.lines()).singleElement().satisfies(line -> assertThat(line.amount()).isEqualByComparingTo("-1"));
    }

    @Test
    @DisplayName("PDF, binário e planilha corrompida são recusados")
    void unsupported() {
        assertThatThrownBy(() -> reader.read("%PDF-1.7 ...".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOfSatisfying(ImportsException.class,
                        e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.UNSUPPORTED_FILE));
        assertThatThrownBy(() -> reader.read(new byte[] {1, 0, 2, 3}))
                .isInstanceOfSatisfying(ImportsException.class,
                        e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.UNSUPPORTED_FILE));
        assertThatThrownBy(() -> reader.read("PK\u0003\u0004lixo".getBytes(StandardCharsets.ISO_8859_1)))
                .isInstanceOfSatisfying(ImportsException.class,
                        e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.UNREADABLE_FILE));
    }

    private static byte[] spreadsheet(Workbook workbook) throws IOException {
        try (workbook) {
            Sheet sheet = workbook.createSheet("Extrato");
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Data");
            header.createCell(1).setCellValue("Descrição");
            header.createCell(2).setCellValue("Valor");
            Object[][] data = {{LocalDate.of(2026, 11, 2), "PADARIA", -45.9}, {LocalDate.of(2026, 11, 3), "PIX", 100.0}};
            for (int i = 0; i < data.length; i++) {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue((LocalDate) data[i][0]);
                row.getCell(0).setCellStyle(dateStyle);
                row.createCell(1).setCellValue((String) data[i][1]);
                row.createCell(2).setCellValue((Double) data[i][2]);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }
}
