package com.ecommerce.common.exception;

import lombok.Getter;

/**
 * Base runtime exception for all microservices.
 * Carries an error code for programmatic handling by clients.
 */
@Getter
public class EcommerceException extends RuntimeException {

    private final String errorCode;
    private final int httpStatus;

    public EcommerceException(String errorCode, String message, int httpStatus) {
        super(message);
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
    }

    public EcommerceException(String errorCode, String message, int httpStatus, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
    }
}
