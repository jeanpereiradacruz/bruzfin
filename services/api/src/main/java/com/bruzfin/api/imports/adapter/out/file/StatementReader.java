package com.bruzfin.api.imports.adapter.out.file;

import com.bruzfin.api.imports.domain.StatementFile;

/** Um formato de extrato (Strategy). */
interface StatementReader {

    /** Reconhece o formato pelos primeiros bytes. */
    boolean accepts(byte[] content);

    StatementFile read(byte[] content);
}
