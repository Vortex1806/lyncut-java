package com.lyncut.shared;

public class ValidationException extends AppException {

    public ValidationException() {
        this("Invalid input");
    }

    public ValidationException(String message) {
        super(message, 400, "VALIDATION_ERROR");
    }
}
