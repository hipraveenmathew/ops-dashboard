package com.marlowefinch.ops;

import java.util.List;

/**
 * One or more request parameters failed validation. Mapped to {@code 400 Bad Request}
 * with body {@code {"errors": [...]}} by {@link ApiExceptionHandler}.
 */
public class InvalidRequestException extends RuntimeException {

    private final List<String> errors;

    public InvalidRequestException(List<String> errors) {
        super(String.join("; ", errors));
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }

    /** Throws if {@code errors} is not empty; otherwise does nothing. */
    public static void throwIfAny(List<String> errors) {
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }
}
