package com.bruzfin.api.imports.adapter.out.file;

import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.StatementFile;
import com.bruzfin.api.imports.domain.StatementFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

/** Planilha do Excel (.xlsx ou .xls): a primeira aba, com datas em ISO e números com ponto decimal. */
final class SpreadsheetReader implements StatementReader {

    /** Folga sobre o limite de compras: cabeçalho, linhas em branco e saldos. */
    static final int MAX_ROWS = 2_500;
    private static final int MAX_COLUMNS = 50;

    static {
        // Um .xlsx de 2 MB não tem motivo para descompactar em mais que isso (proteção contra "zip bomb").
        ZipSecureFile.setMaxEntrySize(30L * 1024 * 1024);
        ZipSecureFile.setMinInflateRatio(0.01);
    }

    @Override
    public boolean accepts(byte[] content) {
        return content.length >= 4 && ((content[0] == 'P' && content[1] == 'K')
                || ((content[0] & 0xFF) == 0xD0 && (content[1] & 0xFF) == 0xCF && (content[2] & 0xFF) == 0x11
                        && (content[3] & 0xFF) == 0xE0));
    }

    @Override
    public StatementFile read(byte[] content) {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            if (workbook.getNumberOfSheets() == 0) {
                return new StatementFile.Table(StatementFormat.XLSX, List.of());
            }
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            List<List<String>> rows = new ArrayList<>();
            int last = Math.min(sheet.getLastRowNum(), MAX_ROWS);
            for (int r = sheet.getFirstRowNum(); r >= 0 && r <= last; r++) {
                Row row = sheet.getRow(r);
                List<String> cells = new ArrayList<>();
                if (row != null && row.getLastCellNum() > 0) {
                    for (int c = 0; c < Math.min(row.getLastCellNum(), MAX_COLUMNS); c++) {
                        cells.add(text(row.getCell(c), formatter));
                    }
                }
                rows.add(cells);
            }
            return new StatementFile.Table(StatementFormat.XLSX, rows);
        } catch (IOException | RuntimeException e) {
            throw new ImportsException(ImportsException.Reason.UNREADABLE_FILE);
        }
    }

    private static String text(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType()
                : cell.getCellType();
        return switch (type) {
            case NUMERIC -> DateUtil.isCellDateFormatted(cell)
                    ? cell.getLocalDateTimeCellValue().toLocalDate().toString()
                    : number(cell.getNumericCellValue());
            case STRING -> cell.getStringCellValue().strip();
            case BOOLEAN -> formatter.formatCellValue(cell);
            default -> "";
        };
    }

    /** Até 2 casas: 45.9 vira "45.90" (nunca "1.234", que pareceria milhar). */
    private static String number(double value) {
        BigDecimal number = BigDecimal.valueOf(value);
        if (number.stripTrailingZeros().scale() <= 0) {
            return number.setScale(0, RoundingMode.UNNECESSARY).toPlainString();
        }
        return number.scale() <= 2 ? number.setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                : number.toPlainString();
    }
}
