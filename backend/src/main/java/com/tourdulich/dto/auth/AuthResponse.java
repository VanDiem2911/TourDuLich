package com.tourdulich.dto.auth;

public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        long sessionExpiresAt, // thời điểm (epoch ms) phiên đăng nhập hết hạn hẳn: 24h sau khi đăng nhập
        UserResponse user) {
}
