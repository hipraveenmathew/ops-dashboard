package com.marlowefinch.ops;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Parsing and validation of the query parameters shared by the {@code /api} endpoints
 * (TODO-232). Each method appends human-readable problems to {@code errors} rather than
 * throwing, so a request with several problems reports all of them; callers finish with
 * {@link InvalidRequestException#throwIfAny(List)}.
 */
final class QueryParams {

    static final int MAX_RANGE_DAYS = 366;
    static final int MIN_LIMIT = 1;
    static final int MAX_LIMIT = 500;

    private static final Pattern ISO_DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private QueryParams() {
    }

    /**
     * Resolves {@code from}/{@code to} (blank or missing means the default: the last
     * {@value DateRange#DEFAULT_DAYS} days ending today on {@code clock}) and checks that
     * both are strict ISO dates, that {@code from <= to}, and that the range spans at most
     * {@value #MAX_RANGE_DAYS} days inclusive. Returns {@code null} if anything is wrong.
     */
    static DateRange dateRange(String from, String to, Clock clock, List<String> errors) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = isBlank(from) ? today.minusDays(DateRange.DEFAULT_DAYS) : parseDate(from, "from", errors);
        LocalDate end = isBlank(to) ? today : parseDate(to, "to", errors);
        if (start == null || end == null) {
            return null;
        }
        if (start.isAfter(end)) {
            errors.add("from must be on or before to");
            return null;
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_RANGE_DAYS) {
            errors.add("range must span at most " + MAX_RANGE_DAYS + " days");
            return null;
        }
        return new DateRange(start, end);
    }

    /** Parses {@code limit}: blank or missing means {@code defaultValue}, otherwise an integer in 1..500. */
    static int limit(String raw, int defaultValue, List<String> errors) {
        if (isBlank(raw)) {
            return defaultValue;
        }
        try {
            int value = Integer.parseInt(raw);
            if (value >= MIN_LIMIT && value <= MAX_LIMIT) {
                return value;
            }
        } catch (NumberFormatException e) {
            // fall through to the error below
        }
        errors.add("limit must be an integer between " + MIN_LIMIT + " and " + MAX_LIMIT);
        return defaultValue;
    }

    private static LocalDate parseDate(String raw, String name, List<String> errors) {
        if (ISO_DATE.matcher(raw).matches()) {
            try {
                // ISO_LOCAL_DATE resolves strictly, so 2026-02-30 is rejected.
                return LocalDate.parse(raw);
            } catch (DateTimeParseException e) {
                // fall through to the error below
            }
        }
        errors.add(name + " must be an ISO date (YYYY-MM-DD)");
        return null;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
