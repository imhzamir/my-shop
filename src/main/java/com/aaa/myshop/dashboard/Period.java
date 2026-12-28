package com.aaa.myshop.dashboard;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/** An inclusive date range picked on the dashboard or reports page. */
public record Period(String key, LocalDate from, LocalDate to) {
    public static final Map<String, String> PRESETS = new LinkedHashMap<>();

    static {
        PRESETS.put("today", "Today");
        PRESETS.put("7d", "7 days");
        PRESETS.put("30d", "30 days");
        PRESETS.put("90d", "90 days");
        PRESETS.put("month", "This month");
        PRESETS.put("year", "This year");
    }

    public static Period of(String key, LocalDate from, LocalDate to, LocalDate today) {
        if (from != null && to != null) {
            return from.isAfter(to) ? new Period("custom", to, from) : new Period("custom", from, to);
        }
        return switch (key == null ? "" : key) {
            case "today" -> new Period("today", today, today);
            case "7d" -> new Period("7d", today.minusDays(6), today);
            case "90d" -> new Period("90d", today.minusDays(89), today);
            case "month" -> new Period("month", today.withDayOfMonth(1), today);
            case "year" -> new Period("year", today.withDayOfYear(1), today);
            default -> new Period("30d", today.minusDays(29), today);
        };
    }

    public long days() {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    /** The equally long range just before this one. */
    public Period previous() {
        return new Period("previous", from.minusDays(days()), from.minusDays(1));
    }
}
