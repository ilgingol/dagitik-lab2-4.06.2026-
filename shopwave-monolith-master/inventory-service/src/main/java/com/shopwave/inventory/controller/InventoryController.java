package com.shopwave.inventory.controller;

import com.shopwave.inventory.dto.AddStockRequest;
import com.shopwave.inventory.dto.InventoryResponse;
import com.shopwave.inventory.dto.ReserveRequest;
import com.shopwave.inventory.service.InventoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * InventoryController — inventory-service REST API.
 *
 * LAB-6: Bu endpoint'ler artık HTTP üzerinden dışarıya açık.
 * Backend (OrderService) bu endpoint'leri RestClient ile çağırır.
 *
 * Endpoint listesi:
 *   GET  /api/v1/inventory/{productId}      → stok durumu sorgula
 *   GET  /api/v1/inventory/low-stock        → az stok uyarısı
 *   POST /api/v1/inventory/reserve          → stok rezerve et
 *   POST /api/v1/inventory/release          → rezervasyonu geri bırak
 *   POST /api/v1/inventory/deduct           → fiziksel stok düş
 *   POST /api/v1/inventory/{productId}/add  → stok ekle
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @GetMapping("/{productId}")
    public ResponseEntity<InventoryResponse> getStock(@PathVariable Long productId) {
        return ResponseEntity.ok(inventoryService.getByProductId(productId));
    }

    @GetMapping("/low-stock")
    public ResponseEntity<List<InventoryResponse>> lowStock(
            @RequestParam(defaultValue = "10") int threshold) {
        return ResponseEntity.ok(inventoryService.getLowStock(threshold));
    }

    /**
     * Stok rezerve et.
     * OrderService sipariş alırken her ürün için bu endpoint'i çağırır.
     *
     * LAB-6 PARTIAL FAILURE GÖZLEM:
     *   Bu çağrı başarılı olsa bile OrderService'in DB commit'i başarısız olabilir.
     *   Böyle bir durumda stok rezerve ama sipariş yok → tutarsızlık!
     */
    @PostMapping("/reserve")
    public ResponseEntity<InventoryResponse> reserve(@RequestBody ReserveRequest req) {
        log.info("[HTTP] RESERVE productId={} qty={}", req.getProductId(), req.getQuantity());
        return ResponseEntity.ok(inventoryService.reserve(req.getProductId(), req.getQuantity()));
    }

    /**
     * Rezervasyonu geri bırak.
     * Sipariş iptalinde veya partial failure kompansasyonunda çağrılır.
     */
    @PostMapping("/release")
    public ResponseEntity<InventoryResponse> release(@RequestBody ReserveRequest req) {
        log.info("[HTTP] RELEASE productId={} qty={}", req.getProductId(), req.getQuantity());
        return ResponseEntity.ok(inventoryService.release(req.getProductId(), req.getQuantity()));
    }

    /** Sipariş teslim edildiğinde fiziksel stok düş. */
    @PostMapping("/deduct")
    public ResponseEntity<InventoryResponse> deduct(@RequestBody ReserveRequest req) {
        log.info("[HTTP] DEDUCT productId={} qty={}", req.getProductId(), req.getQuantity());
        return ResponseEntity.ok(inventoryService.deduct(req.getProductId(), req.getQuantity()));
    }

    /** Manuel stok ekle. */
    @PostMapping("/{productId}/add")
    public ResponseEntity<Map<String, Object>> addStock(
            @PathVariable Long productId,
            @RequestBody AddStockRequest req) {
        InventoryResponse response = inventoryService.addStock(productId, req.getQuantity());
        return ResponseEntity.ok(Map.of(
                "message", "Stock added",
                "productId", productId,
                "newQuantity", response.getQuantity(),
                "available", response.getAvailable()
        ));
    }
}
