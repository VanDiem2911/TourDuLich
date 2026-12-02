package com.tourdulich.dto.auth;

/** resetToken: vé dùng một lần để gọi /api/auth/reset-password. */
public record VerifyResetCodeResponse(String resetToken) {
}
