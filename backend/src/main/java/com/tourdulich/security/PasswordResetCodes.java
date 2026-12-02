package com.tourdulich.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Mã 6 số đặt lại mật khẩu, giữ trong bộ nhớ (khởi động lại backend thì mã cũ mất, khách xin mã mới).
 * Mã sống 10 phút, dùng một lần, nhập sai 5 lần thì hủy. Mỗi tài khoản xin mã cách nhau ít nhất 60 giây
 * và tối đa 5 mã mỗi giờ, nên tổng số lần đoán một tài khoản không quá 25 lần/giờ trên 1.000.000 khả năng.
 * Nhập đúng mã thì đổi lấy một vé ngẫu nhiên (sống 10 phút, dùng một lần); phải có vé mới đặt được mật khẩu mới.
 */
@Component
public class PasswordResetCodes {

    public static final int TTL_MINUTES = 10;
    static final int MAX_ATTEMPTS = 5;
    static final int MAX_PER_HOUR = 5;
    static final Duration COOLDOWN = Duration.ofSeconds(60);

    private static final class Entry {
        private String code; // null: không có mã nào dùng được
        private Instant expiresAt;
        private int attempts;
        private String ticket; // null: chưa xác nhận mã hoặc vé đã dùng
        private Instant ticketExpiresAt;
        private final Deque<Instant> issued = new ArrayDeque<>();
    }

    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<Long, Entry> entries = new HashMap<>();

    @Autowired
    public PasswordResetCodes() {
        this(Clock.systemUTC());
    }

    PasswordResetCodes(Clock clock) {
        this.clock = clock;
    }

    /** Cấp mã mới (mã cũ hết hiệu lực); rỗng nếu xin quá nhanh hoặc quá nhiều. */
    public synchronized Optional<String> issue(Long userId) {
        Instant now = clock.instant();
        Instant hourAgo = now.minus(Duration.ofHours(1));
        entries.values().removeIf(e -> e.issued.peekLast().isBefore(hourAgo)); // dọn mục cũ
        Entry e = entries.computeIfAbsent(userId, k -> new Entry());
        e.issued.removeIf(t -> t.isBefore(hourAgo));
        boolean tooSoon = !e.issued.isEmpty() && now.isBefore(e.issued.peekLast().plus(COOLDOWN));
        if (tooSoon || e.issued.size() >= MAX_PER_HOUR) {
            return Optional.empty();
        }
        e.code = String.format("%06d", random.nextInt(1_000_000));
        e.expiresAt = now.plus(Duration.ofMinutes(TTL_MINUTES));
        e.attempts = 0;
        e.issued.addLast(now);
        return Optional.of(e.code);
    }

    /** Đúng mã thì hủy mã (dùng một lần) và trả vé đặt mật khẩu mới; sai thì tính một lần thử. */
    public synchronized Optional<String> verify(Long userId, String code) {
        Entry e = entries.get(userId);
        if (e == null || e.code == null || !clock.instant().isBefore(e.expiresAt)) {
            return Optional.empty();
        }
        boolean ok = same(e.code, code);
        if (ok || ++e.attempts >= MAX_ATTEMPTS) {
            e.code = null;
        }
        if (!ok) {
            return Optional.empty();
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        e.ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        e.ticketExpiresAt = clock.instant().plus(Duration.ofMinutes(TTL_MINUTES));
        return Optional.of(e.ticket);
    }

    /** Dùng vé (một lần) để đặt mật khẩu mới. */
    public synchronized boolean redeem(Long userId, String ticket) {
        Entry e = entries.get(userId);
        if (e == null || e.ticket == null || !clock.instant().isBefore(e.ticketExpiresAt) || !same(e.ticket, ticket)) {
            return false;
        }
        e.ticket = null;
        e.code = null; // mã xin thêm trong lúc chờ cũng hết hiệu lực
        return true;
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
