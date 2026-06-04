package com.shopwave.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * LAB-6: InventoryService artık bağımsız bir Spring Boot uygulaması.
 * Monolith'te com.shopwave.service.InventoryService olarak çalışırken
 * şimdi kendi process'inde, kendi DB'siyle çalışıyor.
 */
@SpringBootApplication
public class InventoryApplication {
    public static void main(String[] args) {
        SpringApplication.run(InventoryApplication.class, args);
    }
}
