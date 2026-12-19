package com.aritra.stockflow.api;

import com.aritra.stockflow.dto.AuthResponse;
import com.aritra.stockflow.dto.LoginRequest;
import com.aritra.stockflow.dto.RegisterRequest;
import com.aritra.stockflow.dto.UserResponse;
import com.aritra.stockflow.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "1. Authentication", description = "Register, log in and get the JWT used by every other endpoint")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements // public endpoint: no token needed
    @Operation(summary = "Create a customer account", description = "Returns a JWT so the user is logged in immediately.")
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Log in", description = "Demo accounts: admin@stockflow.com / Admin@123 and customer@stockflow.com / Customer@123")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/me")
    @Operation(summary = "Get the logged-in user's profile")
    public UserResponse me(Principal principal) {
        return authService.getProfile(principal.getName());
    }
}
