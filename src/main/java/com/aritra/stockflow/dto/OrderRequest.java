package com.aritra.stockflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record OrderRequest(
        // @Valid makes the validator also check every item in the list
        @NotEmpty(message = "must contain at least one item") List<@Valid OrderItemRequest> items
) {
}
