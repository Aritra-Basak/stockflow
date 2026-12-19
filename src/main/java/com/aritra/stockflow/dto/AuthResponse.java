package com.aritra.stockflow.dto;

/** Returned after login/register. Send the token as {@code Authorization: Bearer <token>} on later calls. */
public record AuthResponse(String token, String tokenType, long expiresInMinutes, UserResponse user) {
}
