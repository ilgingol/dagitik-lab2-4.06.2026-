package com.shopwave.inventory.service;

import com.shopwave.inventory.domain.InventoryItem;
import com.shopwave.inventory.dto.InventoryResponse;
import com.shopwave.inventory.exception.InsufficientStockException;
import com.shopwave.inventory.exception.NotFoundException;
import com.shopwave.inventory.repository.InventoryItemRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * InventoryService — LAB-6 mikroservis versiyonu.
 *
 * Monolith'teki farklar:
 *   - AuditService bağımlılığı yok (audit kendi DB'sindeydi, artık farklı servis)
 *   - product_id bir Long referans, JPA ilişkisi değil
 *   - Her işlem HTTP üzerinden gelir, transaction boundary bu servis içinde kalır
 *
 * LAB-6 GÖZLEM NOKTASI (Partial Failure):
 *   reserve() başarılı oldu → HTTP 200 döndü
 *   Ama backend'de order kaydı başarısız oldu → sipariş yok ama stok rezerve!
 *   Bu tutarsızlığı çözmek için: Saga Pattern, 2PC veya Outbox gerekir.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InventoryItemRepository repository;

    // ─── Queries ──────────────────────────────────────────────

    @Transactional(readOnly = true)
    public InventoryResponse getByProductId(Long productId) {
        InventoryItem item = findOrThrow(productId);
        return toResponse(item);
    }

    @Transactional(readOnly = true)
    public List<InventoryResponse> getLowStock(int threshold) {
        return repository.findLowStock(threshold).stream()
                .map(this::toResponse)
                .toList();
    }

    // ─── Commands ─────────────────────────────────────────────

    /**
     * Stok rezerve et.
     * Pessimistic lock: aynı anda gelen paralel isteklerde race condition önlenir.
     *
     * LAB-6 AĞIR YÜKLEME NOTU:
     *   Monolith'te OrderService transaction'ı bu metodu sarmalar.
     *   Şimdi her HTTP isteği bağımsız bir transaction → lock granüler.
     */
    @Transactional
    public InventoryResponse reserve(Long productId, int quantity) {
        InventoryItem item = repository.findByProductIdWithLock(productId)
                .orElseThrow(() -> new NotFoundException("Inventory not found: " + productId));

        if (!item.canReserve(quantity)) {
            throw new InsufficientStockException(productId, item.availableQuantity(), quantity);
        }

        item.reserve(quantity);
        repository.save(item);

        log.info("[INVENTORY] RESERVED productId={} qty={} available={}",
                productId, quantity, item.availableQuantity());

        return toResponse(item);
    }

    /**
     * Rezervasyonu geri bırak (sipariş iptalinde veya partial failure kompansasyonu).
     *
     * LAB-6 PARTIAL FAILURE:
     *   Backend sipariş kaydını yapamadıysa bu metodu çağırarak
     *   "kompansasyon" uygular. Bu manuel saga adımıdır.
     */
    @Transactional
    public InventoryResponse release(Long productId, int quantity) {
        InventoryItem item = repository.findByProductIdWithLock(productId)
                .orElseThrow(() -> new NotFoundException("Inventory not found: " + productId));

        item.release(quantity);
        repository.save(item);

        log.info("[INVENTORY] RELEASED productId={} qty={} available={}",
                productId, quantity, item.availableQuantity());

        return toResponse(item);
    }

    /** Sipariş teslim edildiğinde fiziksel stoktan düş. */
    @Transactional
    public InventoryResponse deduct(Long productId, int quantity) {
        InventoryItem item = repository.findByProductIdWithLock(productId)
                .orElseThrow(() -> new NotFoundException("Inventory not found: " + productId));

        item.deduct(quantity);
        repository.save(item);

        log.info("[INVENTORY] DEDUCTED productId={} qty={} remaining={}",
                productId, quantity, item.availableQuantity());

        return toResponse(item);
    }

    /** Manuel stok ekle (yeni sevkiyat veya yeni ürün kaydı). */
    @Transactional
    public InventoryResponse addStock(Long productId, int quantity) {
        // Upsert: kayıt yoksa oluştur (yeni ürün eklemesi için)
        InventoryItem item = repository.findByProductIdWithLock(productId)
                .orElseGet(() -> {
                    log.info("[INVENTORY] Creating new inventory record for productId={}", productId);
                    return InventoryItem.builder()
                            .productId(productId)
                            .quantity(0)
                            .reserved(0)
                            .build();
                });

        item.setQuantity(item.getQuantity() + quantity);
        repository.save(item);

        log.info("[INVENTORY] ADDED productId={} qty={} total={}",
                productId, quantity, item.getQuantity());

        return toResponse(item);
    }

    // ─── Helpers ──────────────────────────────────────────────

    private InventoryItem findOrThrow(Long productId) {
        return repository.findByProductId(productId)
                .orElseThrow(() -> new NotFoundException("Inventory not found: " + productId));
    }

    private InventoryResponse toResponse(InventoryItem item) {
        return InventoryResponse.builder()
                .id(item.getId())
                .productId(item.getProductId())
                .quantity(item.getQuantity())
                .reserved(item.getReserved())
                .available(item.availableQuantity())
                .updatedAt(item.getUpdatedAt())
                .build();
    }
}
