package com.tourdulich.dto.auth;

import jakarta.validation.constraints.NotBlank;

/** credential: ID token (JWT) mà Google Identity Services trả về cho frontend. */
public record GoogleLoginRequest(@NotBlank(message = "Thiếu thông tin đăng nhập Google") String credential) {
}
