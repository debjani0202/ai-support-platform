package com.supportai.common.email;

/**
 * Runtime exception thrown when an email dispatch fails.
 * Thrown during transactional password reset request processing
 * to ensure database changes (e.g. token generation) roll back cleanly.
 */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message) {
        super(message);
    }

    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
