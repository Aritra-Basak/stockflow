package com.aritra.stockflow.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ProductRequest(
        @Schema(example = "SHO-RUN-099")
        @NotBlank @Size(max = 30) String sku,

        @Schema(example = "Trail Runner Pro")
        @NotBlank @Size(max = 120) String name,

        @Schema(example = "Footwear")
        @NotBlank @Size(max = 50) String category,

        @Schema(example = "6499.00")
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2) BigDecimal price,

        @Schema(example = "40", description = "Units available to buy (units on hold in carts are counted separately)")
        @NotNull @Min(0) Integer stockQuantity,

        @Schema(example = "0", description = "Optional when updating: the version you read. If the product has "
                + "changed since (an order or a hold moved its stock), the update is refused with 409.")
        Long version
) {
}
