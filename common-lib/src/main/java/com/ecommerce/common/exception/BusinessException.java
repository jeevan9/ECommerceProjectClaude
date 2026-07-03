package com.ecommerce.common.exception;

public class BusinessException extends EcommerceException {
    public BusinessException(String errorCode, String message) {
        super(errorCode, message, 422);
    }
}
