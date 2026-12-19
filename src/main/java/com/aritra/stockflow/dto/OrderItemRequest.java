package com.aritra.stockflow.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record OrderItemRequest(
        @Schema(example = "1")
        @NotNull Long productId,

        @Schema(example = "2")
        @NotNull @Min(1) @Max(100) Integer quantity
) {
}
