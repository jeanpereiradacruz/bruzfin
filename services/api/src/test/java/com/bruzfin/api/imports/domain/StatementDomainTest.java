package com.bruzfin.api.imports.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.imports.domain.ColumnMapping.Header;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Importação: valores, datas e colunas")
class StatementDomainTest {

    @ParameterizedTest(name = "\"{0}\" → {1}")
    @CsvSource(delimiter = '|', value = {
        "1.234,56|1234.56", "-1.234,56|-1234.56", "R$ 45,90|45.90", "- R$ 45,90|-45.90", "45.90|45.90",
        "-45.9|-45.9", "(12,30)|-12.30", "12,30-|-12.30", "1,234.56|1234.56", "1.234|1234", "+7|7", "0,00|0.00"})
    void amounts(String text, String expected) {
        assertThat(CellText.amount(text)).hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo(expected));
    }

    @ParameterizedTest(name = "\"{0}\" não é valor")
    @ValueSource(strings = {"", "  ", "abc", "1,2,3", "--", "R$", "12/11/2026"})
    void notAmounts(String text) {
        assertThat(CellText.amount(text)).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\" → 2026-11-02")
    @ValueSource(strings = {"02/11/2026", "2/11/26", "02-11-2026", "02.11.2026", "2026-11-02",
        "2026-11-02T10:00:00", "02/11/2026 10:31", "20261102", "20261102120000[-3:BRT]"})
    void dates(String text) {
        assertThat(CellText.date(text)).contains(LocalDate.of(2026, 11, 2));
    }

    @ParameterizedTest(name = "\"{0}\" não é data")
    @ValueSource(strings = {"", "Data", "31/02/2026", "SALDO", "45,90"})
    void notDates(String text) {
        assertThat(CellText.date(text)).isEmpty();
    }

    @Test
    @DisplayName("reconhece o cabeçalho depois de linhas de apresentação, sem acento e caixa")
    void header() {
        List<List<String>> rows = List.of(List.of("Extrato de conta corrente"), List.of("Agência", "1234"),
                List.of(), List.of("Data Lançamento", "Histórico", "Documento", "Valor (R$)", "Saldo (R$)"),
                List.of("02/11/2026", "PADARIA", "123", "-45,90", "1.000,00"));
        assertThat(ColumnMapping.findHeader(rows)).contains(new Header(3, new ColumnMapping(0, 1, 3)));
        assertThat(ColumnMapping.detect(List.of("date", "title", "amount"))).contains(new ColumnMapping(0, 1, 2));
        assertThat(ColumnMapping.detect(List.of("Data", "Valor", "Identificador", "Descrição")))
                .contains(new ColumnMapping(0, 3, 1));
        assertThat(ColumnMapping.findHeader(List.of(List.of("02/11/2026", "PADARIA", "-45,90")))).isEmpty();
    }

    @Test
    @DisplayName("fatura com valor em dólar e em reais (C6): usa a coluna em reais, nunca dólar nem cotação")
    void reaisOverDollars() {
        assertThat(ColumnMapping.detect(List.of("Data de Compra", "Nome no Cartão", "Final do Cartão", "Categoria",
                "Descrição", "Parcela", "Valor (em US$)", "Cotação (em R$)", "Valor (em R$)")))
                .contains(new ColumnMapping(0, 4, 8));
        assertThat(ColumnMapping.detect(List.of("Data", "Descrição", "Valor USD", "Valor BRL")))
                .contains(new ColumnMapping(0, 1, 3));
        assertThat(ColumnMapping.detect(List.of("Data", "Descrição", "Valor em dólar", "Valor da compra")))
                .contains(new ColumnMapping(0, 1, 3));
    }

    @Test
    @DisplayName("colunas repetidas ou negativas são recusadas")
    void invalidMapping() {
        assertThatThrownBy(() -> new ColumnMapping(0, 0, 1)).isInstanceOfSatisfying(ImportsException.class,
                e -> assertThat(e.reason()).isEqualTo(ImportsException.Reason.INVALID_COLUMNS));
        assertThatThrownBy(() -> new ColumnMapping(-1, 0, 1)).isInstanceOf(ImportsException.class);
    }
}
