package com.aritra.stockflow.exception;

/** Thrown when a request is based on data that someone else has changed in the meantime. Mapped to HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
