package com.tourdulich.service;

import com.tourdulich.cache.CatalogChangedEvent;
import com.tourdulich.dto.booking.BookingDetail;
import com.tourdulich.dto.booking.BookingSummary;
import com.tourdulich.dto.booking.CreateBookingRequest;
import com.tourdulich.dto.common.PageResponse;
import com.tourdulich.entity.Booking;
import com.tourdulich.entity.BookingItem;
import com.tourdulich.entity.Tour;
import com.tourdulich.entity.enums.BookingStatus;
import com.tourdulich.entity.enums.PaymentStatus;
import com.tourdulich.entity.enums.TourStatus;
import com.tourdulich.exception.ApiException;
import com.tourdulich.repository.BookingRepository;
import com.tourdulich.repository.TourRepository;
import com.tourdulich.repository.UserRepository;
import com.tourdulich.util.Money;
import com.tourdulich.util.Pages;
import com.tourdulich.util.Texts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/** Đặt tour từ giỏ, xem đơn của tôi, hủy đơn; kèm các hàm dùng chung cho admin (hoàn chỗ khi hủy). */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingService {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String CODE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final String ERR_NOT_FOUND = "Không tìm thấy đơn đặt tour";
    static final String ERR_SEATS = "Rất tiếc, số chỗ trống của tour không còn đủ đáp ứng. Vui lòng kiểm tra lại số vé!";

    /** Đơn chưa thanh toán giữ chỗ (và khoá chống trùng còn hiệu lực) trong 15 phút kể từ lúc đặt. */
    public static final Duration PAYMENT_HOLD = Duration.ofMinutes(15);
    /** Lý do ghi vào đơn khi hệ thống tự hủy vì quá hạn. */
    static final String EXPIRED_REASON = "Quá hạn thanh toán 15 phút, hệ thống tự hủy và trả lại chỗ";
    /** Khoá chống trùng: UUID hoặc chuỗi chữ/số, gạch ngang, gạch dưới (8-64 ký tự). */
    private static final java.util.regex.Pattern IDEM_KEY = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{8,64}");

    private final BookingRepository bookingRepository;
    private final TourRepository tourRepository;
    private final UserRepository userRepository;
    private final BookingMapper mapper;
    private final MailService mailService;
    private final PlatformTransactionManager txManager;
    private final ApplicationEventPublisher events;

    /** Tuần tự hóa việc sinh mã đơn trong 1 instance; khóa dòng tour (PESSIMISTIC_WRITE) lo phần tranh chấp chỗ. */
    private final ReentrantLock createLock = new ReentrantLock();

    // ------------------------------------------------------------------ Tạo đơn

    /** Tạo đơn từ giỏ (không có khoá chống trùng). */
    public BookingDetail create(Long userId, Map<Long, CartService.CartLine> lines, CreateBookingRequest req) {
        return create(userId, lines, req, null);
    }

    /**
     * Tạo đơn từ giỏ trong 1 transaction. Giỏ (Session) do controller xóa sau khi thành công.
     * <p>Chống tạo trùng: nếu {@code idempotencyKey} đã được dùng để tạo đơn trong 15 phút qua (khách bấm lại,
     * mạng chập chờn gửi lại request...) thì trả về đúng đơn cũ, không tạo đơn mới, không trừ chỗ lần nữa.
     */
    public BookingDetail create(Long userId, Map<Long, CartService.CartLine> lines, CreateBookingRequest req,
                                String idempotencyKey) {
        String key = normalizeKey(idempotencyKey);
        BookingDetail detail;
        createLock.lock();
        try {
            // Kiểm tra trong khoá để 2 request cùng khoá đến đồng thời cũng chỉ tạo 1 đơn
            if (key != null) {
                Optional<Booking> existing = bookingRepository.findWithUserByUserIdAndIdempotencyKey(userId, key);
                if (existing.isPresent()) {
                    return replay(existing.get());
                }
            }
            if (lines == null || lines.isEmpty()) {
                throw ApiException.badRequest("Phiếu đặt tạm đang trống, vui lòng chọn tour trước khi đặt!");
            }
            detail = new TransactionTemplate(txManager).execute(status -> doCreate(userId, lines, req, key));
        } finally {
            createLock.unlock();
        }
        mailService.sendBookingCreated(detail.contactEmail(), detail.contactName(), detail.bookingCode(),
                detail.totalAmount());
        return detail;
    }

    /** Khoá đã dùng: còn trong 15 phút thì trả lại đơn cũ, quá hạn thì báo tải lại trang để lấy khoá mới. */
    private BookingDetail replay(Booking b) {
        LocalDateTime createdAt = b.getCreatedAt() == null ? LocalDateTime.now(VN) : b.getCreatedAt();
        if (LocalDateTime.now(VN).isAfter(createdAt.plus(PAYMENT_HOLD))) {
            throw ApiException.conflict("Phiên đặt tour này đã hết hạn. Vui lòng tải lại trang và đặt lại!");
        }
        log.info("Idempotency-Key trùng: trả lại đơn {} thay vì tạo đơn mới", b.getBookingCode());
        return mapper.toDetail(b, false);
    }

    private static String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String k = key.trim();
        if (!IDEM_KEY.matcher(k).matches()) {
            throw ApiException.badRequest("Idempotency-Key không hợp lệ");
        }
        return k;
    }

    // ------------------------------------------------------------------ Tự hủy đơn quá hạn thanh toán

    /** Id các đơn chưa thanh toán đã quá hạn giữ chỗ hơn {@code grace} (thời gian chờ webhook ngân hàng đến muộn). */
    @Transactional(readOnly = true)
    public List<Long> overdueBookingIds(Duration grace) {
        return bookingRepository.findOverdueUnpaidIds(BookingStatus.PENDING, PaymentStatus.UNPAID,
                LocalDateTime.now(VN).minus(grace));
    }

    /** Hủy 1 đơn quá hạn và trả chỗ; kiểm tra lại sau khi khóa vì tiền có thể vừa về đúng lúc. */
    @Transactional
    public boolean expireIfOverdue(Long id, Duration grace) {
        Booking b = bookingRepository.lockById(id).orElse(null);
        if (b == null || b.getBookingStatus() != BookingStatus.PENDING || b.getPaymentStatus() != PaymentStatus.UNPAID
                || b.getPaymentExpiresAt() == null
                || !b.getPaymentExpiresAt().isBefore(LocalDateTime.now(VN).minus(grace))) {
            return false;
        }
        applyCancellation(b, EXPIRED_REASON);
        mailService.sendBookingCancelled(b.getContactEmail(), b.getContactName(), b.getBookingCode(), EXPIRED_REASON);
        log.info("Đã tự hủy đơn {} vì quá hạn thanh toán", b.getBookingCode());
        return true;
    }

    private BookingDetail doCreate(Long userId, Map<Long, CartService.CartLine> lines, CreateBookingRequest req,
                                   String idempotencyKey) {
        // Khóa ghi các tour theo thứ tự id để tránh deadlock, rồi kiểm tra lại chỗ trống
        List<Long> ids = lines.keySet().stream().sorted().toList();
        Map<Long, Tour> tours = new HashMap<>();
        tourRepository.lockAllByIdIn(ids).forEach(t -> tours.put(t.getId(), t));

        Booking booking = new Booking();
        booking.setUser(userRepository.getReferenceById(userId));
        booking.setContactName(req.contactName().trim());
        booking.setContactPhone(req.contactPhone().trim());
        booking.setContactEmail(req.contactEmail().trim());
        booking.setSpecialRequest(Texts.blankToNull(req.specialRequest()));
        booking.setBookingStatus(BookingStatus.PENDING);
        booking.setPaymentStatus(PaymentStatus.UNPAID);
        booking.setIdempotencyKey(idempotencyKey);
        booking.setPaymentExpiresAt(LocalDateTime.now(VN).plus(PAYMENT_HOLD));

        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Long, CartService.CartLine> e : lines.entrySet()) {
            Tour tour = tours.get(e.getKey());
            if (tour == null || tour.getStatus() != TourStatus.ACTIVE) {
                throw new ApiException(HttpStatus.CONFLICT, TourService.TOUR_NOT_FOUND
                        + " Vui lòng xóa tour đó khỏi phiếu đặt tạm.");
            }
            CartService.CartLine line = e.getValue();
            int tickets = line.adult() + line.child();
            if (line.adult() < 1 || line.child() < 0 || tickets > tour.getAvailableSeats()) {
                throw new ApiException(HttpStatus.CONFLICT, ERR_SEATS);
            }
            // Giá luôn lấy từ DB tại thời điểm đặt, không tin client
            BigDecimal childPrice = TourMapper.effectiveChildPrice(tour);
            BigDecimal subtotal = tour.effectiveAdultPrice().multiply(BigDecimal.valueOf(line.adult()))
                    .add(childPrice.multiply(BigDecimal.valueOf(line.child())));
            total = total.add(subtotal);

            BookingItem item = new BookingItem();
            item.setTour(tour);
            item.setTourName(tour.getName());
            item.setDepartureDate(tour.getDepartureDate());
            item.setAdultPrice(tour.effectiveAdultPrice());
            item.setChildPrice(childPrice);
            item.setAdultQuantity(line.adult());
            item.setChildQuantity(line.child());
            item.setSubtotal(subtotal);
            booking.addItem(item);

            tour.setAvailableSeats(tour.getAvailableSeats() - tickets);
        }
        booking.setTotalAmount(total);
        booking.setBookingCode(nextBookingCode());
        booking.setPaymentCode(nextPaymentCode());
        bookingRepository.saveAndFlush(booking);
        events.publishEvent(new CatalogChangedEvent()); // số chỗ trống đổi: xóa cache trang công khai sau khi commit
        log.info("Tạo đơn {} cho user {} - tổng {}", booking.getBookingCode(), userId, Money.vnd(total));
        return mapper.toDetail(booking, booking.getItems(), false);
    }

    private String nextBookingCode() {
        String prefix = "BK-" + LocalDate.now(VN).format(DateTimeFormatter.BASIC_ISO_DATE) + "-";
        long n = bookingRepository.countByBookingCodeStartingWith(prefix) + 1;
        String code = prefix + String.format("%03d", n);
        while (bookingRepository.existsByBookingCode(code)) {
            n++;
            code = prefix + String.format("%03d", n);
        }
        return code;
    }

    private String nextPaymentCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder("TOUR");
            for (int i = 0; i < 6; i++) {
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            String code = sb.toString();
            if (!bookingRepository.existsByPaymentCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Không sinh được mã thanh toán duy nhất");
    }

    // ------------------------------------------------------------------ Đơn của tôi

    @Transactional(readOnly = true)
    public PageResponse<BookingSummary> myBookings(Long userId, int page, int size, BookingStatus status) {
        Page<Booking> result = bookingRepository.findAll(
                BookingSpecs.filter(userId, null, status, null, null, null),
                Pages.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return PageResponse.of(result, mapper.toSummaries(result.getContent(), false));
    }

    @Transactional(readOnly = true)
    public BookingDetail myBooking(Long userId, Long id) {
        Booking b = bookingRepository.findWithUserByIdAndUserId(id, userId)
                .orElseThrow(() -> ApiException.notFound(ERR_NOT_FOUND));
        return mapper.toDetail(b, false);
    }

    @Transactional
    public BookingDetail cancelMine(Long userId, Long id, String reason) {
        Booking b = bookingRepository.lockById(id)
                .filter(x -> x.getUser().getId().equals(userId))
                .orElseThrow(() -> ApiException.notFound(ERR_NOT_FOUND));
        if (b.getBookingStatus() != BookingStatus.PENDING) {
            throw ApiException.conflict(
                    "Đơn đặt tour đã được xác nhận, không thể tự hủy trực tuyến. Quý khách vui lòng liên hệ bộ phận hỗ trợ!");
        }
        applyCancellation(b, reason);
        BookingDetail detail = mapper.toDetail(b, false);
        mailService.sendBookingCancelled(b.getContactEmail(), b.getContactName(), b.getBookingCode(), reason);
        return detail;
    }

    // ------------------------------------------------------------------ Dùng chung (khách + admin)

    /**
     * Hủy đơn: hoàn chỗ cho các tour (khóa ghi tour trước), đổi trạng thái CANCELLED, đã PAID thì REFUNDED.
     * Phải gọi trong transaction và booking đã được khóa (lockById).
     */
    public void applyCancellation(Booking b, String reason) {
        Map<Long, Integer> seats = new LinkedHashMap<>();
        for (BookingItem item : b.getItems()) {
            seats.merge(item.getTour().getId(), item.getAdultQuantity() + item.getChildQuantity(), Integer::sum);
        }
        if (!seats.isEmpty()) {
            for (Tour t : tourRepository.lockAllByIdIn(seats.keySet())) {
                int restored = t.getAvailableSeats() + seats.getOrDefault(t.getId(), 0);
                t.setAvailableSeats(Math.min(restored, t.getTotalSeats()));
            }
        }
        b.setBookingStatus(BookingStatus.CANCELLED);
        b.setCancelReason(reason == null || reason.isBlank() ? null : reason.trim());
        if (b.getPaymentStatus() == PaymentStatus.PAID) {
            b.setPaymentStatus(PaymentStatus.REFUNDED);
        }
        bookingRepository.save(b);
        if (!seats.isEmpty()) {
            events.publishEvent(new CatalogChangedEvent()); // đã hoàn chỗ: xóa cache trang công khai sau khi commit
        }
    }

    /** Ghi nhận đã thanh toán: PAID + thời điểm; đơn PENDING tự chuyển CONFIRMED. */
    public void markPaid(Booking b, com.tourdulich.entity.enums.PaymentMethod method, String note) {
        b.setPaymentStatus(PaymentStatus.PAID);
        b.setPaymentMethod(method);
        b.setPaidAt(LocalDateTime.now(VN));
        b.setPaymentNote(note);
        if (b.getBookingStatus() == BookingStatus.PENDING) {
            b.setBookingStatus(BookingStatus.CONFIRMED);
        }
        bookingRepository.save(b);
    }
}
