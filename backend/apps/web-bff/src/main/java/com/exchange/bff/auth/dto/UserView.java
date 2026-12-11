package com.exchange.bff.auth.dto;

import com.exchange.user.identity.User;

public record UserView(Long id, String email, String name, boolean emailVerified,
                       String status) {

    public static UserView of(User user) {
        return new UserView(user.getId(), user.getEmail(), user.getName(),
                user.isEmailVerified(), user.getStatus().name());
    }
}
