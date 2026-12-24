package com.aritra.stockflow.dto;

import com.aritra.stockflow.entity.Product;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

public record ProductResponse(
        Long id,
        String sku,
        String name,
        String category,
        BigDecimal price,

        @Schema(description = "Units anyone can buy or hold right now (units on hold are not included)")
        int stockQuantity,

        @Schema(description = "Units held in customers' carts; they return to stock if those holds expire")
        long heldQuantity,

        boolean lowStock,

        @Schema(description = "Changes on every update; send it back when editing so stale edits are refused")
        Long version
) {

    public static ProductResponse from(Product product, long heldQuantity) {
        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getCategory(),
                product.getPrice(),
                product.getStockQuantity(),
                heldQuantity,
                product.isLowStock(),
                product.getVersion());
    }
}
