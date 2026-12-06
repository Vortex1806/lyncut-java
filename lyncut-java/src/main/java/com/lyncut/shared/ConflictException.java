package com.lyncut.shared;

public class ConflictException extends AppException {

    public ConflictException() {
        this("Resource conflict");
    }

    public ConflictException(String message) {
        super(message, 409, "CONFLICT");
    }
}
