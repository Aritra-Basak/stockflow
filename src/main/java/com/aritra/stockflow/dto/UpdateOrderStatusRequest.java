package com.aritra.stockflow.dto;

import com.aritra.stockflow.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusRequest(
        @Schema(example = "SHIPPED")
        @NotNull OrderStatus status
) {
}
