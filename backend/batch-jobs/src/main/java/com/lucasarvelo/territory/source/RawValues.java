package com.lucasarvelo.territory.source;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Parsing helpers for Spanish-formatted source values (dot thousands, comma decimals). */
public final class RawValues {

    private RawValues() {
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Parses an INE integer such as {@code "2.222"}. Returns {@code null} for blank,
     * {@code "."} or non-numeric values so callers can treat them as malformed.
     */
    public static Integer parseSpanishInt(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.trim().replace(".", "");
        if (cleaned.isEmpty() || !cleaned.chars().allMatch(Character::isDigit)) {
            return null;
        }
        try {
            return Integer.valueOf(cleaned);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Parses a decimal such as {@code "1,539"} or {@code "1.539"}. Returns {@code null}
     * for blank or unparseable values (stations with blank prices are kept).
     */
    public static BigDecimal parseDecimalOrNull(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            if (text.contains(",")) {
                text = text.replace(".", "").replace(",", ".");
            }
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Double parseDoubleOrNull(String value) {
        BigDecimal decimal = parseDecimalOrNull(value);
        return decimal == null ? null : decimal.doubleValue();
    }

    public static BigDecimal round(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP);
    }

    public static BigDecimal round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}
