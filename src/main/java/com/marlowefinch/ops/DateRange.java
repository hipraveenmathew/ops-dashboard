package com.marlowefinch.ops;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A closed date range for the query endpoints.
 *
 * Both bounds default to "the last 30 days ending today". {@link #resolve} validates the
 * raw request parameters (TODO-232, rules in {@link QueryParams#dateRange}): each bound,
 * when given, must be a strict ISO date ({@code YYYY-MM-DD}), {@code from} must be on or
 * before {@code to}, and the range may span at most 366 days. Violations throw
 * {@link InvalidRequestException}, which the API maps to {@code 400}.
 *
 * The canonical constructor itself does not validate, so code that builds a range
 * directly (e.g. repository tests) may still create a backwards range; it matches nothing.
 */
public record DateRange(LocalDate from, LocalDate to) {

    public static final int DEFAULT_DAYS = 30;

    public static DateRange resolve(String from, String to, Clock clock) {
        List<String> errors = new ArrayList<>();
        DateRange range = QueryParams.dateRange(from, to, clock, errors);
        InvalidRequestException.throwIfAny(errors);
        return range;
    }
}
