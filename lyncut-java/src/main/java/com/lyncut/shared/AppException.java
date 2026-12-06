package com.lyncut.shared;

/** Base for errors that map to a specific HTTP status and machine-readable code. */
public class AppException extends RuntimeException {

    private final int statusCode;
    private final String code;

    public AppException(String message, int statusCode, String code) {
        super(message);
        this.statusCode = statusCode;
        this.code = code;
    }

    public int statusCode() {
        return statusCode;
    }

    public String code() {
        return code;
    }
}
