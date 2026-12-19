package com.aritra.stockflow.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @Schema(example = "Priya Sharma")
        @NotBlank @Size(max = 100) String fullName,

        @Schema(example = "priya@example.com")
        @NotBlank @Email String email,

        @Schema(example = "Secret@123")
        @NotBlank @Size(min = 8, max = 64, message = "must be between 8 and 64 characters") String password
) {
}
