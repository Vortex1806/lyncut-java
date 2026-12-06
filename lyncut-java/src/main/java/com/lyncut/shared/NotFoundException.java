package com.lyncut.shared;

public class NotFoundException extends AppException {

    public NotFoundException() {
        this("Resource not found");
    }

    public NotFoundException(String message) {
        super(message, 404, "NOT_FOUND");
    }
}
