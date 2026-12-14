package com.talenttrack.common.error;

/** The request is invalid in a way Bean Validation cannot express (e.g. min greater than max). Mapped to HTTP 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
