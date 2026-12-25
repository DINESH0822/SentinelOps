package com.sentinelops.shared.exception;

import org.springframework.http.HttpStatus;

/**
 * Base runtime exception for domain and validation failures with safe client-facing error codes.
 */
public class SentinelOpsException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public SentinelOpsException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
