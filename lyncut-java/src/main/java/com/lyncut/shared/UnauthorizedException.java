package com.lyncut.shared;

public class UnauthorizedException extends AppException {

    public UnauthorizedException() {
        this("Authentication required");
    }

    public UnauthorizedException(String message) {
        super(message, 401, "UNAUTHORIZED");
    }
}
