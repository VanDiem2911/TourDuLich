package com.tourdulich.service;

import com.tourdulich.dto.admin.DashboardStats;
import com.tourdulich.dto.admin.MonthRevenue;
import com.tourdulich.entity.enums.BookingStatus;
import com.tourdulich.entity.enums.ContactStatus;
import com.tourdulich.entity.enums.PaymentStatus;
import com.tourdulich.entity.enums.Role;
import com.tourdulich.entity.enums.TourStatus;
import com.tourdulich.repository.*;
import com.tourdulich.util.Money;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;

/** Số liệu tổng quan cho trang Dashboard quản trị (UC-15). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private final TourRepository tourRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final BookingRepository bookingRepository;
    private final BookingItemRepository bookingItemRepository;
    private final ContactRepository contactRepository;
    private final BookingMapper bookingMapper;

    /** Mốc bắt đầu của bộ lọc thời gian (giờ Việt Nam): today, week (từ thứ Hai), month, year; khác thì tất cả. */
    static LocalDateTime periodStart(String period, LocalDate today) {
        String p = period == null ? "all" : period.trim().toLowerCase();
        return switch (p) {
            case "today" -> today.atStartOfDay();
            case "week" -> today.with(java.time.DayOfWeek.MONDAY).atStartOfDay();
            case "month" -> today.withDayOfMonth(1).atStartOfDay();
            case "year" -> today.withDayOfYear(1).atStartOfDay();
            default -> LocalDateTime.of(2000, 1, 1, 0, 0);
        };
    }

    public DashboardStats stats(String period) {
        LocalDateTime from = periodStart(period, LocalDate.now(VN));
        BigDecimal revenue = bookingRepository.sumTotalAmountByPaymentStatusSince(PaymentStatus.PAID, from);

        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (BookingStatus s : BookingStatus.values()) {
            byStatus.put(s.name(), 0L);
        }
        long totalBookings = 0;
        for (Object[] row : bookingRepository.countGroupedByStatusSince(from)) {
            long n = (Long) row[1];
            byStatus.put(((BookingStatus) row[0]).name(), n);
            totalBookings += n;
        }

        return new DashboardStats(
                tourRepository.countByStatus(TourStatus.ACTIVE),
                categoryRepository.count(),
                userRepository.countByRole(Role.ROLE_CUSTOMER),
                totalBookings,
                Money.vnd(revenue),
                byStatus.get(BookingStatus.PENDING.name()),
                contactRepository.countByStatus(ContactStatus.NEW),
                revenueByMonth(),
                byStatus,
                bookingItemRepository.findTopToursSince(from, PageRequest.of(0, 5)),
                bookingMapper.toSummaries(bookingRepository.findTop8ByCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(from), true),
                tourRepository.findLowSeats(5, PageRequest.of(0, 5)).stream().map(TourMapper::toSummary).toList());
    }

    /** 12 tháng gần nhất (đủ tháng kể cả bằng 0): doanh thu = đơn PAID; bookings = số đơn không bị hủy. */
    private List<MonthRevenue> revenueByMonth() {
        YearMonth now = YearMonth.now(VN);
        YearMonth start = now.minusMonths(11);
        Map<YearMonth, MonthRevenue> months = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) {
            YearMonth month = start.plusMonths(i);
            months.put(month, new MonthRevenue(month.toString(), 0, 0));
        }
        LocalDateTime from = start.atDay(1).atStartOfDay();
        LocalDateTime to = now.plusMonths(1).atDay(1).atStartOfDay();
        for (BookingRepository.MonthlyTotals totals : bookingRepository.findMonthlyTotals(from, to)) {
            YearMonth month = YearMonth.of(totals.getBookingYear(), totals.getBookingMonth());
            months.put(month, new MonthRevenue(month.toString(), Money.vnd(totals.getRevenue()), totals.getBookingCount()));
        }
        return new ArrayList<>(months.values());
    }
}
