package com.ecommerce.common.exception;

public class ResourceNotFoundException extends EcommerceException {

    public ResourceNotFoundException(String resource, String id) {
        super("RESOURCE_NOT_FOUND",
              String.format("%s not found with id: %s", resource, id),
              404);
    }
}
