package com.talenttrack.common.error;

/** The request clashes with the current state, e.g. a duplicate email or a stale version. Mapped to HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
