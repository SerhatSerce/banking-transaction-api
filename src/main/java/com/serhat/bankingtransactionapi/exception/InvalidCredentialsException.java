package com.serhat.bankingtransactionapi.exception;

/**
 * Thrown when login fails. Uses one message for both unknown user and wrong password (mapped to 401).
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException(String message) {
        super(message);
    }
}
