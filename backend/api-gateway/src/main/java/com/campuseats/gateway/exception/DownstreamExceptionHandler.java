package com.campuseats.gateway.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.campuseats.gateway.dto.ErrorResponse;

/**
 * Maps errors of the internal services to responses for the client.
 */
@RestControllerAdvice
public class DownstreamExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(DownstreamExceptionHandler.class);

    // The internal service answered with 4xx/5xx: return the same status and JSON body
    @ExceptionHandler(RestClientResponseException.class)
    ResponseEntity<String> downstreamError(RestClientResponseException e) {
        return ResponseEntity.status(e.getStatusCode())
                .contentType(MediaType.APPLICATION_JSON)
                .body(e.getResponseBodyAsString());
    }

    // The internal service is down or too slow (timeout)
    @ExceptionHandler(ResourceAccessException.class)
    ResponseEntity<ErrorResponse> serviceUnavailable(ResourceAccessException e) {
        log.warn("Internal service not reachable: {}", e.getMessage());
        return error(HttpStatus.SERVICE_UNAVAILABLE, "A backend service is unavailable, please try again");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> badRequest(Exception e) {
        return error(HttpStatus.BAD_REQUEST, "Malformed request");
    }

    private ResponseEntity<ErrorResponse> error(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .body(ErrorResponse.of(status.value(), status.getReasonPhrase(), message));
    }
}
