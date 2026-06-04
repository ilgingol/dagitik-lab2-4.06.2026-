package com.shopwave.service;

import com.shopwave.client.InventoryClient;
import com.shopwave.domain.*;
import com.shopwave.domain.Order.OrderStatus;
import com.shopwave.dto.OrderDto;
import com.shopwave.dto.OrderDto.OrderItemDto;
import com.shopwave.dto.PlaceOrderRequest;
import com.shopwave.exception.InvalidOrderStateException;
import com.shopwave.exception.NotFoundException;
import com.shopwave.repository.CustomerRepository;
import com.shopwave.repository.OrderRepository;
import com.shopwave.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * OrderService — LAB-6 dağıtık mimariye uyarlandı.
 *
 * PARTIAL FAILURE YÖNETİMİ:
 *   1. Stok rezervasyonları HTTP ile yapılır (InventoryClient)
 *   2. Rezervasyon başarılı ama DB kaydı başarısız → kompansasyon (release)
 *   3. Rezervasyon başarısız → sipariş kaydedilmez (tutarlı hata)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository    orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository  productRepository;
    private final InventoryClient    inventoryClient;
    private final AuditService       auditService;

    // ─── Queries ──────────────────────────────────────────────

    @Transactional(readOnly = true)
    public OrderDto getById(Long id) {
        Order order = orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new NotFoundException("Order not found: " + id));
        return toDto(order);
    }

    @Transactional(readOnly = true)
    public OrderDto getByRef(String ref) {
        Order order = orderRepository.findByOrderRef(ref)
                .orElseThrow(() -> new NotFoundException("Order not found: " + ref));
        return toDto(order);
    }

    @Transactional(readOnly = true)
    public List<OrderDto> getByCustomer(Long customerId) {
        return orderRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
                .stream().map(this::toDto).toList();
    }

    // ─── Commands ─────────────────────────────────────────────

    /**
     * Sipariş ver.
     *
     * LAB-6 PARTIAL FAILURE AKIŞI (Sipariş kaydedildi ama stok rezerve edilemedi):
     *   1. Ürünleri ve müşteriyi bul
     *   2. Siparişi PENDING statüsünde veritabanına KAYDET (Commit)
     *   3. HTTP ile inventory-service'den stok rezerve et
     *   4. Eğer stok rezerve edilemezse (409 veya 503) → Sipariş zaten kaydedildi!
     *      Bu bir PARTIAL FAILURE durumudur.
     *   5. Kompansasyon: Siparişi FAILED veya CANCELLED statüsüne çek.
     */
    public OrderDto placeOrder(PlaceOrderRequest req) {
        Customer customer = findCustomer(req.getCustomerId());
        List<PlaceOrderRequest.OrderItemRequest> items = req.getItems();
        List<Product> products = fetchProducts(items);

        // Adım 1: Siparişi önce DB'ye kaydet (PENDING)
        Order order = saveOrderInitial(customer, products, items, req.getShippingAddress());
        log.info("[STEP-1] Order saved to DB with status PENDING. OrderId={}", order.getId());

        // Adım 2: Stok rezervasyonları (HTTP)
        try {
            for (int i = 0; i < items.size(); i++) {
                Product product = products.get(i);
                int quantity = items.get(i).getQuantity();
                
                // HTTP Çağrısı
                inventoryClient.reserve(product.getId(), quantity);
                log.info("[STEP-2] Reserved stock for productId={} qty={}", product.getId(), quantity);
            }
        } catch (Exception e) {
            // PARTIAL FAILURE! Sipariş kaydedildi AMA stok rezerve edilemedi!
            log.error("[PARTIAL-FAILURE] Sipariş ({}) DB'ye kaydedildi AMA stok rezerve edilemedi! Hata: {}", 
                    order.getId(), e.getMessage());
            
            // Kompansasyon: Siparişi iptal et
            log.info("[COMPENSATION] Sipariş {} iptal ediliyor (FAILED)...", order.getId());
            markOrderAsFailed(order.getId(), "Stok yetersiz veya servis ulaşılamaz: " + e.getMessage());
            throw new RuntimeException("Sipariş oluşturuldu ancak stok rezerve edilemediği için iptal edildi: " + e.getMessage(), e);
        }

        auditService.log("ORDER_PLACED", "Order", order.getId(),
                "ref=" + order.getOrderRef() + " total=" + order.getTotalAmount());

        return toDto(order);
    }

    @Transactional
    protected Order saveOrderInitial(Customer customer, List<Product> products,
                                  List<PlaceOrderRequest.OrderItemRequest> items,
                                  String shippingAddress) {
        Order order = Order.builder()
                .orderRef(generateOrderRef())
                .customer(customer)
                .status(OrderStatus.PENDING)
                .shippingAddress(shippingAddress)
                .items(new ArrayList<>())
                .build();

        for (int i = 0; i < products.size(); i++) {
            Product product = products.get(i);
            int quantity = items.get(i).getQuantity();

            OrderItem item = OrderItem.builder()
                    .order(order)
                    .product(product)
                    .quantity(quantity)
                    .unitPrice(product.getPrice())
                    .build();
            order.getItems().add(item);
        }

        order.recalculateTotal();
        return orderRepository.save(order);
    }

    @Transactional
    protected void markOrderAsFailed(Long orderId, String reason) {
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);
        auditService.log("ORDER_FAILED", "Order", orderId, "reason=" + reason);
    }

    @Transactional
    protected Customer findCustomer(Long customerId) {
        return customerRepository.findById(customerId)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + customerId));
    }

    @Transactional
    protected List<Product> fetchProducts(List<PlaceOrderRequest.OrderItemRequest> items) {
        List<Product> products = new ArrayList<>();
        for (PlaceOrderRequest.OrderItemRequest item : items) {
            Product product = productRepository.findById(item.getProductId())
                    .orElseThrow(() -> new NotFoundException("Product not found: " + item.getProductId()));
            if (!product.isActive()) {
                throw new IllegalArgumentException("Product is not active: " + product.getSku());
            }
            products.add(product);
        }
        return products;
    }

    /** Siparişi onayla (ödeme alındı). */
    @Transactional
    public OrderDto confirm(Long id) {
        Order order = getOrderForUpdate(id);
        requireStatus(order, OrderStatus.PENDING);
        order.setStatus(OrderStatus.CONFIRMED);
        orderRepository.save(order);
        auditService.log("ORDER_CONFIRMED", "Order", id, "ref=" + order.getOrderRef());
        return toDto(order);
    }

    /** Siparişi kargoya ver. */
    @Transactional
    public OrderDto ship(Long id) {
        Order order = getOrderForUpdate(id);
        requireStatus(order, OrderStatus.CONFIRMED);
        order.setStatus(OrderStatus.SHIPPED);
        orderRepository.save(order);
        auditService.log("ORDER_SHIPPED", "Order", id, null);
        return toDto(order);
    }

    /** Sipariş teslim — fiziksel stok düş (HTTP). */
    @Transactional
    public OrderDto deliver(Long id) {
        Order order = getOrderForUpdate(id);
        requireStatus(order, OrderStatus.SHIPPED);
        order.setStatus(OrderStatus.DELIVERED);
        orderRepository.save(order);
        for (OrderItem item : order.getItems()) {
            inventoryClient.deduct(item.getProduct().getId(), item.getQuantity());
        }
        auditService.log("ORDER_DELIVERED", "Order", id, null);
        return toDto(order);
    }

    /** Sipariş iptal — rezervasyon geri bırak (HTTP). */
    @Transactional
    public OrderDto cancel(Long id) {
        Order order = getOrderForUpdate(id);
        if (order.getStatus() == OrderStatus.SHIPPED || order.getStatus() == OrderStatus.DELIVERED) {
            throw new InvalidOrderStateException("Cannot cancel order in status: " + order.getStatus());
        }
        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);
        for (OrderItem item : order.getItems()) {
            inventoryClient.release(item.getProduct().getId(), item.getQuantity());
        }
        auditService.log("ORDER_CANCELLED", "Order", id, null);
        log.info("Order cancelled ref={}", order.getOrderRef());
        return toDto(order);
    }

    // ─── Helpers ──────────────────────────────────────────────

    private Order getOrderForUpdate(Long id) {
        return orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new NotFoundException("Order not found: " + id));
    }

    private void requireStatus(Order order, OrderStatus expected) {
        if (order.getStatus() != expected) {
            throw new InvalidOrderStateException(
                "Expected status %s but was %s".formatted(expected, order.getStatus()));
        }
    }

    private String generateOrderRef() {
        return "ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    OrderDto toDto(Order o) {
        List<OrderItemDto> items = o.getItems() == null ? List.of() :
            o.getItems().stream().map(i -> OrderItemDto.builder()
                .productId(i.getProduct().getId())
                .sku(i.getProduct().getSku())
                .productName(i.getProduct().getName())
                .quantity(i.getQuantity())
                .unitPrice(i.getUnitPrice())
                .lineTotal(i.lineTotal())
                .build()).toList();

        return OrderDto.builder()
                .id(o.getId())
                .orderRef(o.getOrderRef())
                .customerId(o.getCustomer().getId())
                .customerName(o.getCustomer().getFullName())
                .status(o.getStatus())
                .totalAmount(o.getTotalAmount())
                .shippingAddress(o.getShippingAddress())
                .items(items)
                .createdAt(o.getCreatedAt())
                .updatedAt(o.getUpdatedAt())
                .build();
    }
}
