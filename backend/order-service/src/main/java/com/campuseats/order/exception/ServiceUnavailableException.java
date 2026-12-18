package com.campuseats.order.exception;

/** A dependency (receipt-function) is down or too slow: answered with 503. */
public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException(String message) {
        super(message);
    }
}
