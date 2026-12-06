package com.lyncut.web;

import com.lyncut.shared.AppException;
import jakarta.servlet.ServletException;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Every error leaves the API as {"error": CODE, "message": "..."}; internals stay in the logs. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static ResponseEntity<Map<String, String>> body(HttpStatusCode status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of("error", code, "message", message));
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<Map<String, String>> handleApp(AppException e) {
        if (e.statusCode() >= 500) {
            log.error("Application error code={}", e.code(), e);
        } else {
            log.warn("Application error code={} status={} message={}", e.code(), e.statusCode(), e.getMessage());
        }
        return body(HttpStatusCode.valueOf(e.statusCode()), e.code(), e.getMessage());
    }

    @ExceptionHandler({
        MethodArgumentNotValidException.class,
        HandlerMethodValidationException.class,
        ConstraintViolationException.class,
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class
    })
    public ResponseEntity<Map<String, String>> handleValidation(Exception e) {
        log.warn("Request validation failed: {}", e.getClass().getSimpleName());
        return body(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Invalid request data");
    }

    /** Unknown path or wrong method: Express answered 404 with JSON, so do the same. */
    @ExceptionHandler({
        NoHandlerFoundException.class,
        NoResourceFoundException.class,
        HttpRequestMethodNotSupportedException.class
    })
    public ResponseEntity<Map<String, String>> handleNotFound(Exception e) {
        return body(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found");
    }

    /** Any other framework-raised error (unsupported media type, etc.). */
    @ExceptionHandler({ErrorResponseException.class, ServletException.class})
    public ResponseEntity<Map<String, String>> handleFrameworkError(Exception e) {
        if (e instanceof ErrorResponse er && er.getStatusCode().is4xxClientError()) {
            log.warn("Client request rejected status={}", er.getStatusCode().value());
            return body(er.getStatusCode(), "BAD_REQUEST", "The request could not be processed");
        }
        log.error("Unhandled framework error", e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "An unexpected error occurred.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleUnexpected(Exception e) {
        log.error("Unhandled request error", e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "An unexpected error occurred.");
    }
}
