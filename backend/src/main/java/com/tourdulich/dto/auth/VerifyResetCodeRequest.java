package com.tourdulich.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** code: mã 6 số trong email đặt lại mật khẩu. */
public record VerifyResetCodeRequest(
        @NotBlank(message = "Vui lòng nhập email")
        @Email(message = "Email không đúng định dạng")
        String email,

        @NotBlank(message = "Vui lòng nhập mã xác nhận")
        @Pattern(regexp = "^$|^\\d{6}$", message = "Mã xác nhận gồm 6 chữ số")
        String code) {
}
