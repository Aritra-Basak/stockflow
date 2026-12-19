package com.aritra.stockflow.exception;

/** Thrown when a request breaks a business rule (e.g. not enough stock). Mapped to HTTP 400. */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
