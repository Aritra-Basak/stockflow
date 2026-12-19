package com.aritra.stockflow.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @Schema(example = "customer@stockflow.com")
        @NotBlank @Email String email,

        @Schema(example = "Customer@123")
        @NotBlank String password
) {
}
