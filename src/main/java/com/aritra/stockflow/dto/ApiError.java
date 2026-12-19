package com.aritra.stockflow.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

/** The single error format every endpoint returns, so the UI can always show "message". */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(Instant timestamp, int status, String error, String message, Map<String, String> fieldErrors) {

    public ApiError(int status, String error, String message) {
        this(Instant.now(), status, error, message, null);
    }
}
