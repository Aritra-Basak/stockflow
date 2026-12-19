package com.aritra.stockflow.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI setup. The "bearerAuth" scheme adds the Authorize button:
 * log in via /api/auth/login, paste the token there, and every request will include it.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "StockFlow API",
                version = "1.0.0",
                description = "Inventory and order management. Log in with a demo account, "
                        + "click Authorize, paste the token, then call any endpoint."),
        security = @SecurityRequirement(name = "bearerAuth"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class OpenApiConfig {
}
