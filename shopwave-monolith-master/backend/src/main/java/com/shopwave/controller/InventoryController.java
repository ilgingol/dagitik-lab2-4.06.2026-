package com.shopwave.controller;

import com.shopwave.client.InventoryClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * InventoryController — LAB-6 proxy versiyonu.
 *
 * Frontend'in /api/v1/inventory/* isteklerini inventory-service'e iletir.
 * Bu bir API Gateway pattern'ının basit halidir.
 *
 * Sorgu endpoint'leri (GET) inventory-service'e proxy yapılır.
 * Stok ekleme (POST /add) de inventory-service'e iletilir.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final RestClient.Builder restClientBuilder;

    @Value("${inventory.service.url:http://localhost:8082}")
    private String inventoryServiceUrl;

    @GetMapping("/low-stock")
    public Object lowStock(@RequestParam(defaultValue = "10") int threshold) {
        log.info("[PROXY] GET /api/v1/inventory/low-stock → inventory-service");
        return getRestClient()
                .get()
                .uri("/api/v1/inventory/low-stock?threshold=" + threshold)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    @GetMapping("/{productId}")
    public Object getStock(@PathVariable Long productId) {
        log.info("[PROXY] GET /api/v1/inventory/{} → inventory-service", productId);
        return getRestClient()
                .get()
                .uri("/api/v1/inventory/" + productId)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    @PostMapping("/products/{productId}/add")
    public Object addStock(@PathVariable Long productId,
                           @RequestBody Map<String, Integer> body) {
        log.info("[PROXY] POST /api/v1/inventory/products/{}/add → inventory-service", productId);
        return getRestClient()
                .post()
                .uri("/api/v1/inventory/" + productId + "/add")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("quantity", body.get("quantity")))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    private RestClient getRestClient() {
        return restClientBuilder.baseUrl(inventoryServiceUrl).build();
    }
}
