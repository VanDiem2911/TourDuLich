package com.tourdulich.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Tài liệu API (OpenAPI 3 / Swagger UI). Mở {@code /swagger-ui.html}; đặc tả thô ở {@code /v3/api-docs}.
 * Endpoint cần đăng nhập được gắn ổ khóa: gọi {@code POST /api/auth/login}, copy {@code accessToken}, bấm "Authorize" và dán vào.
 */
@Configuration
@OpenAPIDefinition(info = @Info(
        title = "TourDuLich API",
        version = "1.0",
        description = """
                REST API của website giới thiệu tour du lịch và đặt tour trực tuyến (Nhóm 22, DHKTPM19B).

                **Xác thực:** JWT Bearer. Đăng nhập bằng `POST /api/auth/login`, lấy `accessToken` (sống 30 phút), bấm **Authorize** \
                rồi dán token. Làm mới bằng `POST /api/auth/refresh`. Quyền: `ROLE_CUSTOMER`, `ROLE_ADMIN` (`/api/admin/**` chỉ dành cho Admin).

                **Lỗi:** mọi lỗi trả cùng một dạng `{ timestamp, status, error, message, path, fieldErrors? }`. \
                Vượt giới hạn tần suất trả HTTP 429. **Phân trang:** `page` bắt đầu từ 1.

                **Tài khoản thử:** Admin `admin@tourdulich.local` / `Admin@123`; khách demo `khachhang1@example.com` / `Demo@123`.
                """))
@SecurityScheme(name = OpenApiConfig.BEARER, type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
        description = "Dán accessToken lấy từ POST /api/auth/login (không cần gõ chữ Bearer).")
public class OpenApiConfig {

    static final String BEARER = "bearerAuth";

    /**
     * Gắn yêu cầu đăng nhập đúng cho từng endpoint, khớp luật trong {@link SecurityConfig}: nhờ vậy Swagger UI chỉ gửi
     * token cho endpoint thật sự cần, và người đọc biết endpoint nào công khai.
     */
    @Bean
    OpenApiCustomizer requireTokenWhereNeeded() {
        return openApi -> openApi.getPaths().forEach((path, item) -> {
            if (needsToken(path)) {
                item.readOperations().forEach(op -> op.addSecurityItem(new SecurityRequirement().addList(BEARER)));
            }
        });
    }

    /** Endpoint cần JWT. Công khai: xem tour/danh mục, đăng nhập/đăng ký/làm mới, liên hệ, trợ lý AI, tracking, webhook, health. */
    static boolean needsToken(String path) {
        if (path.startsWith("/api/admin/")) {
            return true;
        }
        if (path.equals("/api/auth/me") || path.equals("/api/auth/password")) {
            return true;
        }
        if (path.startsWith("/api/cart") || path.startsWith("/api/bookings")) {
            return true;
        }
        return path.startsWith("/api/payments/") && !path.equals("/api/payments/webhook");
    }
}
