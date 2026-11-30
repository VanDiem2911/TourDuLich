package com.tourdulich.controller;

import com.tourdulich.dto.cart.CartItemRequest;
import com.tourdulich.dto.cart.CartQuantityRequest;
import com.tourdulich.dto.cart.CartResponse;
import com.tourdulich.security.UserPrincipal;
import com.tourdulich.service.CartService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Giỏ tour lưu trong CSDL theo tài khoản: bắt buộc đăng nhập (xem SecurityConfig). Mọi API trả về toàn bộ giỏ. */
@Tag(name = "Giỏ tour", description = "Giỏ tour lưu trong CSDL theo tài khoản (cần đăng nhập)")
@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @GetMapping
    public CartResponse get(@AuthenticationPrincipal UserPrincipal principal) {
        return cartService.get(principal.id());
    }

    @PostMapping("/items")
    public CartResponse add(@AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody CartItemRequest req) {
        int child = req.childQuantity() == null ? 0 : req.childQuantity();
        return cartService.add(principal.id(), req.tourId(), req.adultQuantity(), child);
    }

    @PutMapping("/items/{tourId}")
    public CartResponse update(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long tourId,
                               @Valid @RequestBody CartQuantityRequest req) {
        int child = req.childQuantity() == null ? 0 : req.childQuantity();
        return cartService.update(principal.id(), tourId, req.adultQuantity(), child);
    }

    @DeleteMapping("/items/{tourId}")
    public CartResponse remove(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long tourId) {
        return cartService.remove(principal.id(), tourId);
    }

    @DeleteMapping
    public CartResponse clear(@AuthenticationPrincipal UserPrincipal principal) {
        return cartService.clear(principal.id());
    }
}
