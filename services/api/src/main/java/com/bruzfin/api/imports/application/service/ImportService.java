package com.bruzfin.api.imports.application.service;

import com.bruzfin.api.imports.application.port.in.ImportUseCases;
import com.bruzfin.api.imports.application.port.in.IncomingItem;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases;
import com.bruzfin.api.imports.application.port.in.ReviewUseCases.AddResult;
import com.bruzfin.api.imports.application.port.out.ReviewSources;
import com.bruzfin.api.imports.application.port.out.ReviewSources.Account;
import com.bruzfin.api.imports.application.port.out.StatementFiles;
import com.bruzfin.api.imports.domain.BankText;
import com.bruzfin.api.imports.domain.CellText;
import com.bruzfin.api.imports.domain.ColumnMapping;
import com.bruzfin.api.imports.domain.ColumnMapping.Header;
import com.bruzfin.api.imports.domain.ImportsException;
import com.bruzfin.api.imports.domain.ImportsException.Reason;
import com.bruzfin.api.imports.domain.ReviewItem;
import com.bruzfin.api.imports.domain.ReviewOrigin;
import com.bruzfin.api.imports.domain.StatementFile;
import com.bruzfin.api.imports.domain.StatementFile.Ledger;
import com.bruzfin.api.imports.domain.StatementFile.LedgerLine;
import com.bruzfin.api.imports.domain.StatementFile.Table;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Importação de extrato (Strategy na leitura: CSV, XLSX ou OFX). Nada vira lançamento aqui: cada compra entra na
 * fila "Para revisar", com sugestão e aviso de duplicidade. Reenviar o mesmo arquivo não repete nada.
 */
public final class ImportService implements ImportUseCases {

    private static final LocalDate OLDEST = LocalDate.of(2000, 1, 1);
    private static final String NO_TEXT = "Lançamento sem descrição";

    private final StatementFiles files;
    private final ReviewSources sources;
    private final ReviewUseCases review;
    private final TransactionOperations transactions;
    private final Clock clock;

    public ImportService(StatementFiles files, ReviewSources sources, ReviewUseCases review,
            TransactionOperations transactions, Clock clock) {
        this.files = Objects.requireNonNull(files, "files");
        this.sources = Objects.requireNonNull(sources, "sources");
        this.review = Objects.requireNonNull(review, "review");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Preview preview(AccessScope scope, byte[] content) {
        household(scope);
        StatementFile file = read(content);
        if (file instanceof Ledger ledger) {
            return new Preview(ledger.format(), List.of(), List.of(), null, ledger.lines().size());
        }
        Table table = (Table) file;
        Optional<Header> header = ColumnMapping.findHeader(table.rows());
        int first = header.map(h -> h.row() + 1).orElse(0);
        int width = table.rows().stream().limit(ColumnMapping.HEADER_SEARCH_ROWS + SAMPLE_ROWS)
                .mapToInt(List::size).max().orElse(0);
        List<String> columns = header.map(h -> pad(table.rows().get(h.row()), width))
                .orElseGet(() -> IntStream.rangeClosed(1, width).mapToObj(i -> "Coluna " + i).toList());
        List<List<String>> sample = table.rows().stream().skip(first)
                .filter(row -> row.stream().anyMatch(c -> !c.isBlank()))
                .limit(SAMPLE_ROWS).map(row -> pad(row, width)).toList();
        return new Preview(table.format(), columns, sample, header.map(Header::mapping).orElse(null),
                table.rows().size() - first);
    }

    @Override
    public ImportResult importFile(AccessScope scope, UUID accountId, byte[] content, ColumnMapping mapping,
            Boolean positiveIsExpense) {
        household(scope);
        Account account = transactions.execute(status -> sources.account(scope, accountId))
                .orElseThrow(() -> new ImportsException(Reason.ACCOUNT_NOT_FOUND));
        StatementFile file = read(content);
        List<Line> lines;
        boolean positiveOut;
        if (file instanceof Ledger ledger) {
            lines = ledger.lines().stream().map(l -> new Line(l.id(), l.date(), l.amount(), l.text())).toList();
            positiveOut = Boolean.TRUE.equals(positiveIsExpense);
        } else {
            lines = tableLines((Table) file, mapping);
            positiveOut = positiveIsExpense != null ? positiveIsExpense : account.card();
        }

        LocalDate today = LocalDate.now(clock.withZone(ReviewService.ZONE));
        List<IncomingItem> items = new ArrayList<>();
        Map<String, Integer> occurrences = new HashMap<>();
        int skipped = 0;
        for (Line line : lines) {
            Optional<IncomingItem> item = item(account, line, positiveOut, today, occurrences);
            if (item.isPresent()) {
                items.add(item.get());
            } else {
                skipped++;
            }
        }
        if (items.size() > ReviewUseCases.MAX_ITEMS) {
            throw new ImportsException(Reason.TOO_MANY_ITEMS);
        }
        AddResult added = items.isEmpty() ? new AddResult(List.of(), 0)
                : review.add(scope, ReviewOrigin.FILE, items);
        int duplicates = (int) added.created().stream().filter(ReviewItem::duplicate).count();
        return new ImportResult(file.format(), items.size(), added.created().size(), added.repeated(), duplicates,
                skipped);
    }

    private StatementFile read(byte[] content) {
        if (content == null || content.length == 0) {
            throw new ImportsException(Reason.EMPTY_FILE);
        }
        if (content.length > MAX_BYTES) {
            throw new ImportsException(Reason.FILE_TOO_LARGE);
        }
        return files.read(content);
    }

    private static List<Line> tableLines(Table table, ColumnMapping requested) {
        Optional<Header> header = ColumnMapping.findHeader(table.rows());
        ColumnMapping mapping = requested != null ? requested
                : header.map(Header::mapping).orElseThrow(() -> new ImportsException(Reason.COLUMNS_REQUIRED));
        int first = header.map(h -> h.row() + 1).orElse(0);
        List<Line> lines = new ArrayList<>();
        for (List<String> row : table.rows().subList(first, table.rows().size())) {
            if (row.stream().allMatch(String::isBlank)) {
                continue;
            }
            lines.add(new Line(null, CellText.date(cell(row, mapping.date())).orElse(null),
                    CellText.amount(cell(row, mapping.amount())).orElse(null), cell(row, mapping.description())));
        }
        return lines;
    }

    /** Vira item da fila, ou fica de fora: sem data ou valor, valor zerado, saldo, data fora do período. */
    private static Optional<IncomingItem> item(Account account, Line line, boolean positiveOut, LocalDate today,
            Map<String, Integer> occurrences) {
        if (line.date() == null || line.amount() == null || line.amount().signum() == 0
                || line.date().isBefore(OLDEST) || line.date().isAfter(today.plusYears(1))) {
            return Optional.empty();
        }
        BigDecimal amount = line.amount().abs().stripTrailingZeros();
        if (amount.scale() > 2) {
            return Optional.empty();
        }
        String text = text(line.text());
        if (BankText.key(text).startsWith("SALDO")) {
            return Optional.empty();
        }
        boolean income = positiveOut ? line.amount().signum() < 0 : line.amount().signum() > 0;
        String base = String.join("|", account.id().toString(), line.date().toString(),
                line.amount().stripTrailingZeros().toPlainString(), text);
        String sourceKey;
        if (line.id() != null && !line.id().isBlank()) {
            sourceKey = "ofx|" + line.id().strip() + "|" + base;
        } else {
            // Sem identificador: a mesma linha repetida no arquivo é outra compra (1ª, 2ª...).
            int nth = occurrences.merge(base, 1, Integer::sum);
            sourceKey = "row|" + nth + "|" + base;
        }
        return Optional.of(new IncomingItem(account.id(), income, amount, line.date(), text,
                sourceKey.length() > 512 ? sourceKey.substring(0, 512) : sourceKey));
    }

    private static String text(String raw) {
        String text = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        if (text.isEmpty()) {
            return NO_TEXT;
        }
        return text.length() > BankText.MAX_LENGTH ? text.substring(0, BankText.MAX_LENGTH).strip() : text;
    }

    private static String cell(List<String> row, int index) {
        return index < row.size() ? row.get(index) : "";
    }

    private static List<String> pad(List<String> row, int width) {
        List<String> padded = new ArrayList<>(row.subList(0, Math.min(row.size(), width)));
        while (padded.size() < width) {
            padded.add("");
        }
        return padded;
    }

    private static UUID household(AccessScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.household().orElseThrow(() -> new ImportsException(Reason.HOUSEHOLD_NOT_READY));
    }

    private record Line(String id, LocalDate date, BigDecimal amount, String text) {
    }
}
