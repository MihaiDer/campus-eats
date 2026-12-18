package com.campuseats.analytics.exception;

/**
 * The event cannot be applied: not JSON, an unknown eventType or a required field is missing.
 * Retrying will not help; after the limited retries the error handler sends it to the
 * dead-letter topic (KafkaConfig).
 */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }

    public InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
