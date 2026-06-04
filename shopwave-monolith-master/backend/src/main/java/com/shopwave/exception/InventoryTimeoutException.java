package com.shopwave.exception;

/**
 * LAB-6: inventory-service'e yapılan HTTP çağrısı timeout olduğunda fırlatılır.
 * HTTP 504 Gateway Timeout döner.
 */
public class InventoryTimeoutException extends RuntimeException {
    public InventoryTimeoutException(String message) {
        super(message);
    }

    public InventoryTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
