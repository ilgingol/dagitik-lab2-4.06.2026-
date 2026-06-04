package com.shopwave.inventory.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;

/**
 * InventoryItem — inventory-service'in kendi domain entity'si.
 *
 * LAB-6 NOTU:
 *   Monolith'teki Inventory entity'si Product'a @OneToOne FK ile bağlıydı.
 *   Servis ayrımı sonrası product_id sadece bir Long referans ID'sidir —
 *   cross-service foreign key olmaz, tutarlılık uygulama katmanında sağlanır.
 */
@Entity
@Table(name = "inventory")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class InventoryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Catalog servisindeki product_id — yalnızca referans, FK değil. */
    @Column(name = "product_id", nullable = false, unique = true)
    private Long productId;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private int reserved;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public int availableQuantity() {
        return quantity - reserved;
    }

    public boolean canReserve(int amount) {
        return availableQuantity() >= amount;
    }

    /** Stok ayır — sipariş onaylanana kadar rezerve tutulur. */
    public void reserve(int amount) {
        if (!canReserve(amount)) {
            throw new IllegalStateException(
                "Insufficient stock: available=%d, requested=%d"
                    .formatted(availableQuantity(), amount));
        }
        this.reserved += amount;
    }

    /** Rezervasyonu iptal et (sipariş iptalinde). */
    public void release(int amount) {
        this.reserved = Math.max(0, this.reserved - amount);
    }

    /** Sipariş teslim edildiğinde fiziksel stoktan düş. */
    public void deduct(int amount) {
        this.reserved = Math.max(0, this.reserved - amount);
        this.quantity = Math.max(0, this.quantity - amount);
    }
}
