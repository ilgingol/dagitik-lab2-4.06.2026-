package com.shopwave.inventory.dto;

import lombok.Data;

@Data
public class ReserveRequest {
    private Long productId;
    private int quantity;
}
