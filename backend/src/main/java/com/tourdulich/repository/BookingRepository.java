package com.tourdulich.repository;

import com.tourdulich.entity.Booking;
import com.tourdulich.entity.enums.BookingStatus;
import com.tourdulich.entity.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long>, JpaSpecificationExecutor<Booking> {

    boolean existsByUserId(Long userId);

    boolean existsByBookingCode(String bookingCode);

    boolean existsByPaymentCode(String paymentCode);

    long countByBookingCodeStartingWith(String prefix);

    long countByBookingStatus(BookingStatus status);

    @EntityGraph(attributePaths = "user")
    Optional<Booking> findWithUserByPaymentCode(String paymentCode);

    @EntityGraph(attributePaths = "user")
    Optional<Booking> findWithUserById(Long id);

    @EntityGraph(attributePaths = "user")
    Optional<Booking> findWithUserByIdAndUserId(Long id, Long userId);

    /** Đơn đã tạo bằng khoá chống trùng này (để trả lại đơn cũ khi khách bấm đặt lại). */
    @EntityGraph(attributePaths = "user")
    Optional<Booking> findWithUserByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    /** Id các đơn chờ xác nhận, chưa thanh toán và đã quá hạn giữ chỗ (đơn cũ không có hạn thì bỏ qua). */
    @Query("select b.id from Booking b where b.bookingStatus = :pending and b.paymentStatus = :unpaid "
            + "and b.paymentExpiresAt is not null and b.paymentExpiresAt < :before")
    List<Long> findOverdueUnpaidIds(@Param("pending") BookingStatus pending, @Param("unpaid") PaymentStatus unpaid,
                                    @Param("before") LocalDateTime before);

    @Override
    @EntityGraph(attributePaths = "user")
    Page<Booking> findAll(Specification<Booking> spec, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    List<Booking> findTop8ByOrderByCreatedAtDescIdDesc();

    /** Khóa ghi dòng booking khi hủy / đổi trạng thái / ghi nhận thanh toán. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b join fetch b.user where b.id = :id")
    Optional<Booking> lockById(@Param("id") Long id);

    /** Doanh thu / số đơn trong khoảng thời gian (theo ngày đặt) cho bộ lọc Dashboard. */
    @Query("select sum(b.totalAmount) from Booking b where b.paymentStatus = :status and b.createdAt >= :from")
    BigDecimal sumTotalAmountByPaymentStatusSince(@Param("status") PaymentStatus status, @Param("from") LocalDateTime from);

    @Query("select b.bookingStatus, count(b) from Booking b where b.createdAt >= :from group by b.bookingStatus")
    List<Object[]> countGroupedByStatusSince(@Param("from") LocalDateTime from);

    @EntityGraph(attributePaths = "user")
    List<Booking> findTop8ByCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(LocalDateTime from);

    @Query("select sum(b.totalAmount) from Booking b where b.paymentStatus = :status")
    BigDecimal sumTotalAmountByPaymentStatus(@Param("status") PaymentStatus status);

    /** [bookingStatus, count]. */
    @Query("select b.bookingStatus, count(b) from Booking b group by b.bookingStatus")
    List<Object[]> countGroupedByStatus();

    interface MonthlyTotals {
        int getBookingYear();

        int getBookingMonth();

        BigDecimal getRevenue();

        long getBookingCount();
    }

    @Query("""
            select year(b.createdAt) as bookingYear, month(b.createdAt) as bookingMonth,
                   sum(case when b.paymentStatus = com.tourdulich.entity.enums.PaymentStatus.PAID
                            then round(b.totalAmount, 0) else 0 end) as revenue,
                   count(case when b.bookingStatus <> com.tourdulich.entity.enums.BookingStatus.CANCELLED
                              then 1 end) as bookingCount
            from Booking b
            where b.createdAt >= :from and b.createdAt < :to
            group by year(b.createdAt), month(b.createdAt)
            """)
    List<MonthlyTotals> findMonthlyTotals(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** [userId, count]. */
    @Query("select b.user.id, count(b) from Booking b where b.user.id in :ids group by b.user.id")
    List<Object[]> countGroupedByUserIds(@Param("ids") Collection<Long> ids);
}
