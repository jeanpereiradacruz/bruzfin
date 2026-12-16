package com.bruzfin.api.imports.application.port.out;

import com.bruzfin.api.imports.domain.StatementFile;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Lê o extrato pelo conteúdo (não pelo nome): CSV, XLSX/XLS ou OFX. */
@SecondaryPort
public interface StatementFiles {

    /**
     * @throws com.bruzfin.api.imports.domain.ImportsException UNSUPPORTED_FILE ou UNREADABLE_FILE
     */
    StatementFile read(byte[] content);
}
