package com.bruzfin.api.imports.domain;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Valores e datas escritos do jeito dos bancos brasileiros (e alguns estrangeiros). */
public final class CellText {

    private static final Pattern THOUSANDS_DOT = Pattern.compile("\\d{1,3}(\\.\\d{3})+");
    private static final Pattern NUMBER = Pattern.compile("\\d+(\\.\\d+)?");
    private static final Pattern DAY_FIRST = Pattern.compile("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})");
    private static final Pattern ISO = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})");
    private static final Pattern COMPACT = Pattern.compile("(\\d{4})(\\d{2})(\\d{2})\\d*");

    private CellText() {
    }

    /**
     * "1.234,56", "-1.234,56", "R$ 45,90", "45.90", "(12,30)", "12,30-" e "1,234.56". Sem número reconhecível,
     * vazio.
     */
    public static Optional<BigDecimal> amount(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String s = raw.replace("R$", "").replaceAll("[\\s\\u00A0]", "");
        boolean negative = false;
        if (s.length() > 2 && s.startsWith("(") && s.endsWith(")")) {
            negative = true;
            s = s.substring(1, s.length() - 1);
        }
        if (s.endsWith("-")) {
            negative = true;
            s = s.substring(0, s.length() - 1);
        }
        if (s.startsWith("-")) {
            negative = true;
            s = s.substring(1);
        } else if (s.startsWith("+")) {
            s = s.substring(1);
        }
        int comma = s.lastIndexOf(',');
        int dot = s.lastIndexOf('.');
        if (comma >= 0 && dot >= 0) {
            s = comma > dot ? s.replace(".", "").replace(',', '.') : s.replace(",", "");
        } else if (comma >= 0) {
            s = s.replace(',', '.');
        } else if (dot >= 0 && THOUSANDS_DOT.matcher(s).matches()) {
            s = s.replace(".", "");
        }
        if (!NUMBER.matcher(s).matches()) {
            return Optional.empty();
        }
        BigDecimal value = new BigDecimal(s);
        return Optional.of(negative ? value.negate() : value);
    }

    /** "02/11/2026", "2/11/26", "02-11-2026", "2026-11-02", "20261102" (com ou sem hora depois). */
    public static Optional<LocalDate> date(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String s = raw.strip().split("[\\sT\\[]", 2)[0];
        try {
            Matcher m = ISO.matcher(s);
            if (m.matches()) {
                return Optional.of(LocalDate.of(num(m, 1), num(m, 2), num(m, 3)));
            }
            m = DAY_FIRST.matcher(s);
            if (m.matches()) {
                int year = num(m, 3);
                return Optional.of(LocalDate.of(year < 100 ? 2000 + year : year, num(m, 2), num(m, 1)));
            }
            m = COMPACT.matcher(s);
            if (m.matches()) {
                return Optional.of(LocalDate.of(num(m, 1), num(m, 2), num(m, 3)));
            }
        } catch (DateTimeException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static int num(Matcher m, int group) {
        return Integer.parseInt(m.group(group));
    }
}
