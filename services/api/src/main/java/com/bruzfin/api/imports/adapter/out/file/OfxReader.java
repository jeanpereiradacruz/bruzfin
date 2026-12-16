package com.bruzfin.api.imports.adapter.out.file;

import com.bruzfin.api.imports.domain.CellText;
import com.bruzfin.api.imports.domain.StatementFile;
import com.bruzfin.api.imports.domain.StatementFile.LedgerLine;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OFX 1 (SGML, tags sem fechamento) e 2 (XML). Lido por expressões, sem parser XML: nada de entidades nem DTD
 * externos. Cada {@code <STMTTRN>} vira um lançamento; o {@code FITID} identifica a compra entre importações.
 */
final class OfxReader implements StatementReader {

    private static final String OPEN = "<STMTTRN>";
    private static final String CLOSE = "</STMTTRN>";
    private static final int MAX_TRANSACTIONS = 2_500;

    @Override
    public boolean accepts(byte[] content) {
        String head = TextDecoding.head(content, 2048).toUpperCase(Locale.ROOT);
        return head.contains("OFXHEADER") || head.contains("<OFX>");
    }

    @Override
    public StatementFile read(byte[] content) {
        String text = decode(content);
        // Busca linear por índice (sem regex no arquivo inteiro): um <STMTTRN> sem fechamento encerra a leitura.
        List<LedgerLine> lines = new ArrayList<>();
        int from = 0;
        while (lines.size() < MAX_TRANSACTIONS) {
            int start = indexOf(text, OPEN, from);
            if (start < 0) {
                break;
            }
            int end = indexOf(text, CLOSE, start + OPEN.length());
            if (end < 0) {
                break;
            }
            String block = text.substring(start + OPEN.length(), end);
            from = end + CLOSE.length();
            Set<String> words = new LinkedHashSet<>();
            tag(block, "NAME").ifPresent(words::add);
            tag(block, "MEMO").ifPresent(words::add);
            lines.add(new LedgerLine(tag(block, "FITID").orElse(null),
                    tag(block, "DTPOSTED").flatMap(CellText::date).orElse(null),
                    tag(block, "TRNAMT").flatMap(CellText::amount).orElse(null), String.join(" ", words)));
        }
        return new StatementFile.Ledger(lines);
    }

    private static int indexOf(String text, String tag, int from) {
        for (int i = from; i <= text.length() - tag.length(); i++) {
            if (text.charAt(i) == '<' && text.regionMatches(true, i, tag, 0, tag.length())) {
                return i;
            }
        }
        return -1;
    }

    /** O cabeçalho diz a codificação (CHARSET:1252, encoding="UTF-8"); sem ele, tenta UTF-8. */
    private static String decode(byte[] content) {
        String head = TextDecoding.head(content, 1024).toUpperCase(Locale.ROOT);
        if (head.contains("CHARSET:1252") || head.contains("ENCODING:USASCII") && !head.contains("UTF")) {
            return new String(content, TextDecoding.WINDOWS_1252);
        }
        if (head.contains("UTF-8") || head.contains("ENCODING:UTF")) {
            return new String(content, StandardCharsets.UTF_8);
        }
        return TextDecoding.decode(content);
    }

    private static java.util.Optional<String> tag(String block, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<\\r\\n]*)", Pattern.CASE_INSENSITIVE).matcher(block);
        if (!m.find()) {
            return java.util.Optional.empty();
        }
        String value = unescape(m.group(1).strip());
        return value.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(value);
    }

    private static String unescape(String value) {
        return value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&amp;", "&");
    }
}
