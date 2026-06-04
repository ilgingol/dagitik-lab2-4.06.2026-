package com.shopwave.client;

import com.shopwave.exception.InsufficientStockException;
import com.shopwave.exception.InventoryServiceUnavailableException;
import com.shopwave.exception.InventoryTimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * InventoryClient — inventory-service ile HTTP iletişimi.
 *
 * LAB-6: Bu client, monolith'in InventoryService'e doğrudan çağrı
 * yapmasının HTTP karşılığıdır.
 *
 * ┌─────────────────────────────────────────────────────────────────┐
 * │  Hata Senaryoları ve Davranışlar:                               │
 * │                                                                  │
 * │  1. ConnectException (servis down)                              │
 * │     → InventoryServiceUnavailableException (HTTP 503)           │
 * │                                                                  │
 * │  2. SocketTimeoutException (servis yavaş, timeout)              │
 * │     → InventoryTimeoutException (HTTP 504)                      │
 * │                                                                  │
 * │  3. HTTP 409 Conflict (yetersiz stok)                           │
 * │     → InsufficientStockException (HTTP 409)                     │
 * │                                                                  │
 * │  4. HTTP 4xx/5xx (diğer hatalar)                                │
 * │     → InventoryServiceUnavailableException (HTTP 503)           │
 * │                                                                  │
 * │  5. Başarılı çağrı                                              │
 * │     → Süre loglanır (ağ gecikmesi gözlemi için)                 │
 * └─────────────────────────────────────────────────────────────────┘
 */
@Slf4j
@Component
public class InventoryClient {

    private final RestClient restClient;

    public InventoryClient(
            RestClient.Builder builder,
            @Value("${inventory.service.url:http://localhost:8082}") String inventoryServiceUrl) {

        this.restClient = builder
                .baseUrl(inventoryServiceUrl)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .defaultStatusHandler(HttpStatusCode::is4xxClientError, (req, res) -> {
                    if (res.getStatusCode().value() == 409) {
                        throw new InsufficientStockException(0L, 0, 0);
                    }
                    throw new InventoryServiceUnavailableException(
                            "Inventory service returned " + res.getStatusCode());
                })
                .defaultStatusHandler(HttpStatusCode::is5xxServerError, (req, res) -> {
                    throw new InventoryServiceUnavailableException(
                            "Inventory service server error: " + res.getStatusCode());
                })
                .build();
    }

    /**
     * Stok rezerve et.
     * Partial failure riski: Bu çağrı başarılı olup backend DB commit'i başarısız olabilir.
     */
    public void reserve(Long productId, int quantity) {
        call("RESERVE", productId, quantity, "/api/v1/inventory/reserve");
    }

    /**
     * Rezervasyonu geri bırak.
     * Partial failure kompansasyonu: OrderService DB'ye kaydedemezse bu çağrılır.
     */
    public void release(Long productId, int quantity) {
        call("RELEASE", productId, quantity, "/api/v1/inventory/release");
    }

    /**
     * Fiziksel stok düş (sipariş tesliminde).
     */
    public void deduct(Long productId, int quantity) {
        call("DEDUCT", productId, quantity, "/api/v1/inventory/deduct");
    }

    /**
     * Yeni ürün için başlangıç stoğu ekle (ProductService.create içinden).
     */
    public void addStock(Long productId, int quantity) {
        Instant start = Instant.now();
        log.info("[INVENTORY-CLIENT] ADD_STOCK productId={} qty={} → sending HTTP request",
                productId, quantity);
        try {
            restClient.post()
                    .uri("/api/v1/inventory/" + productId + "/add")
                    .body(Map.of("quantity", quantity))
                    .retrieve()
                    .toBodilessEntity();
            long ms = Duration.between(start, Instant.now()).toMillis();
            log.info("[INVENTORY-CLIENT] ADD_STOCK productId={} qty={} ← OK ({}ms)",
                    productId, quantity, ms);
        } catch (Exception e) {
            long ms = Duration.between(start, Instant.now()).toMillis();
            log.error("[INVENTORY-CLIENT] ADD_STOCK productId={} ← FAILED: {} ({}ms)",
                    productId, e.getMessage(), ms);
            throw new InventoryServiceUnavailableException(
                    "Could not initialize stock for product " + productId, e);
        }
    }

    // ─── Private helpers ──────────────────────────────────────

    private void call(String operation, Long productId, int quantity, String path) {
        Instant start = Instant.now();
        log.info("[INVENTORY-CLIENT] {} productId={} qty={} → sending HTTP request",
                operation, productId, quantity);

        try {
            restClient.post()
                    .uri(path)
                    .body(Map.of("productId", productId, "quantity", quantity))
                    .retrieve()
                    .toBodilessEntity();

            long ms = Duration.between(start, Instant.now()).toMillis();
            log.info("[INVENTORY-CLIENT] {} productId={} qty={} ← OK ({}ms)",
                    operation, productId, quantity, ms);

        } catch (InsufficientStockException | InventoryServiceUnavailableException e) {
            long ms = Duration.between(start, Instant.now()).toMillis();
            log.warn("[INVENTORY-CLIENT] {} productId={} qty={} ← FAILED: {} ({}ms)",
                    operation, productId, quantity, e.getMessage(), ms);
            throw e;

        } catch (ResourceAccessException e) {
            long ms = Duration.between(start, Instant.now()).toMillis();

            if (e.getCause() instanceof SocketTimeoutException) {
                log.error("[INVENTORY-CLIENT] {} productId={} ← TIMEOUT ({}ms)",
                        operation, productId, ms);
                throw new InventoryTimeoutException(
                        "Inventory service timed out for operation: " + operation, e);
            }

            log.error("[INVENTORY-CLIENT] {} productId={} ← UNREACHABLE: {} ({}ms)",
                    operation, productId, e.getMessage(), ms);
            throw new InventoryServiceUnavailableException(
                    "Inventory service is unreachable: " + e.getMessage(), e);

        } catch (Exception e) {
            long ms = Duration.between(start, Instant.now()).toMillis();
            log.error("[INVENTORY-CLIENT] {} productId={} ← UNEXPECTED ERROR: {} ({}ms)",
                    operation, productId, e.getMessage(), ms);
            throw new InventoryServiceUnavailableException(
                    "Unexpected error calling inventory service: " + e.getMessage(), e);
        }
    }
}
