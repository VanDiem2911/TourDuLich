package com.tourdulich.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** resetToken: nhận được sau khi xác nhận đúng mã ở /api/auth/verify-reset-code. */
public record ResetPasswordRequest(
        @NotBlank(message = "Vui lòng nhập email")
        @Email(message = "Email không đúng định dạng")
        String email,

        @NotBlank(message = "Vui lòng xác nhận mã trước khi đặt mật khẩu mới") String resetToken,

        @NotBlank(message = "Vui lòng nhập mật khẩu mới")
        @Size(min = 6, max = 72, message = "Mật khẩu phải từ 6 đến 72 ký tự")
        String newPassword,

        @NotBlank(message = "Vui lòng xác nhận mật khẩu") String confirmPassword) {
}
