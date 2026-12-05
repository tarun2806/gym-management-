package com.gympro.api.config;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Serializes {@link ResponseStatusException} reasons into the API's standard
 * {@code {"message": ...}} error shape. Without this, Spring Boot's default
 * error attributes omit the reason and clients only see a bare status code
 * (e.g. "API 404" instead of "invalid invitation").
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleResponseStatus(ResponseStatusException ex) {
        String message = ex.getReason();
        if (message == null || message.isBlank()) {
            HttpStatusCode status = ex.getStatusCode();
            message = status instanceof org.springframework.http.HttpStatus hs
                    ? hs.getReasonPhrase() : status.toString();
        }
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "malformed request body"));
    }

    /**
     * Required request headers/parameters missing (e.g. X-Org-Id). Spring's
     * default error body omits {@code message}, which left clients showing a
     * bare "API 400". Return the same {@code {"message": ...}} shape without
     * leaking internals.
     */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<Map<String, String>> handleMissingHeader(MissingRequestHeaderException ex) {
        return ResponseEntity.badRequest()
                .body(Map.of("message", "missing required header '" + ex.getHeaderName() + "'"));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, String>> handleMissingParam(MissingServletRequestParameterException ex) {
        return ResponseEntity.badRequest()
                .body(Map.of("message", "missing required parameter '" + ex.getParameterName() + "'"));
    }
}
