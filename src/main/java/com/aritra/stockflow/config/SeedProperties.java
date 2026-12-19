package com.aritra.stockflow.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Extra accounts created at startup, read from the "app.seed" properties.
 * The test customers make it easy to place orders from several users at once (e.g. race-condition tests).
 */
@Validated
@ConfigurationProperties(prefix = "app.seed")
public record SeedProperties(List<@Valid Account> testCustomers) {

    public SeedProperties {
        testCustomers = testCustomers == null ? List.of() : List.copyOf(testCustomers);
    }

    public record Account(@NotBlank String name, @NotBlank @Email String email, @NotBlank String password) {
    }
}
