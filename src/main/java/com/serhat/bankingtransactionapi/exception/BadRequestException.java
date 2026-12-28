package com.serhat.bankingtransactionapi.exception;

/**
 * Thrown on purpose for invalid requests or broken business rules (mapped to 400).
 */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
