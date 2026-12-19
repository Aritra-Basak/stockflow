package com.aritra.stockflow.dto;

import com.aritra.stockflow.entity.Role;
import com.aritra.stockflow.entity.User;

public record UserResponse(Long id, String fullName, String email, Role role) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getRole());
    }
}
