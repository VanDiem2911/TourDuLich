package com.tourdulich.controller;

import com.tourdulich.dto.booking.*;
import com.tourdulich.dto.common.PageResponse;
import com.tourdulich.entity.enums.BookingStatus;
import com.tourdulich.security.UserPrincipal;
import com.tourdulich.service.BookingService;
import com.tourdulich.service.CartService;
import com.tourdulich.service.PaymentService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Đặt tour, đơn của tôi, hủy đơn, thông tin thanh toán (Customer hoặc Admin đã đăng nhập). */
@Tag(name = "Đặt tour", description = "Tạo đơn từ giỏ, xem đơn của tôi, hủy đơn, thông tin thanh toán QR")
@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;
    private final CartService cartService;
    private final PaymentService paymentService;

    @PostMapping
    public ResponseEntity<BookingDetail> create(@AuthenticationPrincipal UserPrincipal principal,
                                                @Valid @RequestBody CreateBookingRequest req,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        // Cùng Idempotency-Key trong 15 phút thì trả lại đơn cũ, không tạo đơn trùng
        BookingDetail detail = bookingService.create(principal.id(), cartService.lines(principal.id()), req, idempotencyKey);
        // Chỉ chạy khi tạo đơn thành công: bỏ khỏi giỏ (CSDL) đúng các tour vừa đặt
        cartService.removeTours(principal.id(), detail.items().stream().map(BookingItemResponse::tourId).toList());
        return ResponseEntity.status(HttpStatus.CREATED).body(detail);
    }

    @GetMapping("/my-bookings")
    public PageResponse<BookingSummary> myBookings(@AuthenticationPrincipal UserPrincipal principal,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "10") int size,
                                                   @RequestParam(required = false) BookingStatus status) {
        return bookingService.myBookings(principal.id(), page, size, status);
    }

    @GetMapping("/my-bookings/{id}")
    public BookingDetail myBooking(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return bookingService.myBooking(principal.id(), id);
    }

    @PutMapping("/{id}/cancel")
    public BookingDetail cancel(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id,
                                @Valid @RequestBody CancelBookingRequest req) {
        return bookingService.cancelMine(principal.id(), id, req.reason());
    }

    @GetMapping("/{id}/payment-info")
    public PaymentInfo paymentInfo(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return paymentService.paymentInfo(principal.id(), id);
    }
}
