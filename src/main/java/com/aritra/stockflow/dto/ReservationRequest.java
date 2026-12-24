package com.aritra.stockflow.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReservationRequest(
        @Schema(example = "1")
        @NotNull Long productId,

        @Schema(example = "2", description = "Units to add to your hold for this product")
        @NotNull @Min(1) @Max(100) Integer quantity
) {
}
