package com.tourdulich.dto.booking;

import com.tourdulich.entity.enums.BookingStatus;
import com.tourdulich.entity.enums.PaymentStatus;

import java.time.LocalDateTime;

public record PaymentInfo(
        Long bookingId,
        String bookingCode,
        long amount,
        String paymentCode,
        String bankName,
        String accountNumber,
        String accountName,
        String transferContent,
        String qrUrl,
        PaymentStatus paymentStatus,
        BookingStatus bookingStatus,
        LocalDateTime paidAt,
        boolean simulateEnabled,
        /* Hạn thanh toán (giữ chỗ 15 phút); null với đơn cũ không có hạn. */
        LocalDateTime paymentExpiresAt,
        /* Số giây còn lại để thanh toán, tính theo đồng hồ máy chủ; -1 nếu không áp dụng (đã trả, đã hủy, không có hạn). */
        long secondsLeft) {
}
