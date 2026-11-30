package com.tourdulich.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Mỗi phút quét các đơn chưa thanh toán đã quá hạn giữ chỗ (15 phút) để tự hủy và trả chỗ cho tour.
 * <p>Chờ thêm {@link #GRACE} sau hạn rồi mới hủy, để giao dịch chuyển khoản sát giờ mà webhook ngân hàng
 * báo về muộn vẫn được ghi nhận. Mỗi đơn hủy trong một transaction riêng: một đơn lỗi không ảnh hưởng đơn khác.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingExpiryJob {

    static final Duration GRACE = Duration.ofMinutes(2);

    private final BookingService bookingService;

    @Scheduled(initialDelay = 30_000, fixedDelay = 60_000)
    public void expireOverdueBookings() {
        List<Long> ids = bookingService.overdueBookingIds(GRACE);
        for (Long id : ids) {
            try {
                bookingService.expireIfOverdue(id, GRACE);
            } catch (Exception e) {
                log.warn("Không tự hủy được đơn quá hạn {}: {}", id, e.getMessage());
            }
        }
    }
}
