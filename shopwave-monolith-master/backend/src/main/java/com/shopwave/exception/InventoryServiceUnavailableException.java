package com.shopwave.exception;

/**
 * LAB-6: inventory-service'e ulaşılamadığında fırlatılır.
 * HTTP 503 Service Unavailable döner.
 */
public class InventoryServiceUnavailableException extends RuntimeException {
    public InventoryServiceUnavailableException(String message) {
        super(message);
    }

    public InventoryServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
