package com.chatz.application;

public class ApplicationException extends RuntimeException {
    private final int status;

    public ApplicationException(String message, int status) {
        super(message);
        this.status = status;
    }

    public ApplicationException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
