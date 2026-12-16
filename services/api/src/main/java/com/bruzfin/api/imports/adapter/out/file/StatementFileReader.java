package com.bruzfin.api.imports.adapter.out.file;

import com.bruzfin.api.imports.application.port.out.StatementFiles;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.StatementFile;
import java.util.List;
import org.jmolecules.architecture.hexagonal.SecondaryAdapter;

/** Escolhe o leitor pelo conteúdo: planilha do Excel, OFX e, por último, CSV. PDF e outros binários são recusados. */
@SecondaryAdapter
public final class StatementFileReader implements StatementFiles {

    private final List<StatementReader> readers = List.of(new SpreadsheetReader(), new OfxReader(), new CsvReader());

    @Override
    public StatementFile read(byte[] content) {
        if (TextDecoding.head(content, 5).startsWith("%PDF")) {
            throw new ImportsException(ImportsException.Reason.UNSUPPORTED_FILE);
        }
        return readers.stream().filter(r -> r.accepts(content)).findFirst()
                .orElseThrow(() -> new ImportsException(ImportsException.Reason.UNSUPPORTED_FILE))
                .read(content);
    }
}
