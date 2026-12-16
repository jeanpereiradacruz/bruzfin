package com.bruzfin.api.imports.application.port.in;

import com.bruzfin.api.imports.domain.ColumnMapping;
import com.bruzfin.api.imports.domain.StatementFormat;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.UUID;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Importação de extrato: as compras do arquivo entram na fila "Para revisar". */
@PrimaryPort
public interface ImportUseCases {

    int MAX_BYTES = 2 * 1024 * 1024;
    int SAMPLE_ROWS = 5;

    /** Como o arquivo foi lido: colunas, algumas linhas e as colunas reconhecidas (planilhas). */
    Preview preview(AccessScope scope, byte[] content);

    /**
     * Lê o extrato e põe as compras na fila. Sem {@code mapping}, usa as colunas reconhecidas. Sem
     * {@code positiveIsExpense}, valor positivo é compra só em planilha de cartão.
     */
    ImportResult importFile(AccessScope scope, UUID accountId, byte[] content, ColumnMapping mapping,
            Boolean positiveIsExpense);

    /** {@code mapping} nulo quando não deu para reconhecer; no OFX não há colunas. */
    record Preview(StatementFormat format, List<String> columns, List<List<String>> sample, ColumnMapping mapping,
            int rows) {

        public Preview {
            columns = List.copyOf(columns);
            sample = sample.stream().map(List::copyOf).toList();
        }

        @Override
        public String toString() {
            return "Preview[format=" + format + ", rows=" + rows + "]";
        }
    }

    /**
     * {@code read}: compras lidas; {@code added}: entraram na fila; {@code repeated}: já tinham vindo noutra
     * importação; {@code duplicates}: das que entraram, as que parecem já existir; {@code skipped}: linhas sem data
     * ou valor, saldos e valores zerados.
     */
    record ImportResult(StatementFormat format, int read, int added, int repeated, int duplicates, int skipped) {
    }
}
