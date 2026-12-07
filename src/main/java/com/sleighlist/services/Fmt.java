package com.sleighlist.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Formatting helpers for values shown in the templates. */
public final class Fmt {

    private static final String[] COLORS = {
        "#2F6B5A", "#A8233A", "#3D5A99", "#8A5A2B", "#9A3D6B", "#6B4C9A",
        "#B5651D", "#2C7A8C", "#5C7A2C", "#7A2C4F", "#4F5D75"
    };
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

    private Fmt() {}

    public static String money(Object value) {
        return NumberFormat.getCurrencyInstance(Locale.US).format(dec(value));
    }

    public static BigDecimal dec(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal b) return b;
        return new BigDecimal(value.toString());
    }

    public static int num(Object value) {
        if (value == null) return 0;
        if (value instanceof Number n) return n.intValue();
        if (value instanceof Boolean b) return b ? 1 : 0;
        return Integer.parseInt(value.toString());
    }

    public static boolean bool(Object value) {
        return num(value) != 0;
    }

    public static String date(Object value) {
        LocalDate d = value instanceof Date sd ? sd.toLocalDate() : (LocalDate) value;
        return d == null ? "" : d.format(DATE);
    }

    public static String initials(Object first, Object last) {
        String f = first == null ? "" : first.toString().trim();
        String l = last == null ? "" : last.toString().trim();
        return ((f.isEmpty() ? "" : f.substring(0, 1)) + (l.isEmpty() ? "" : l.substring(0, 1))).toUpperCase();
    }

    /** A stable avatar color per user id. */
    public static String color(Object userId) {
        return COLORS[Math.floorMod(num(userId), COLORS.length)];
    }

    public static String percent(BigDecimal part, BigDecimal whole) {
        if (whole.signum() <= 0) return "0";
        return part.multiply(BigDecimal.valueOf(100)).divide(whole, 2, RoundingMode.HALF_UP).toPlainString();
    }
}
