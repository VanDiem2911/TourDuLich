package com.tourdulich.security;

import com.tourdulich.config.AppProperties;
import com.tourdulich.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Optional;

/**
 * Sinh và kiểm tra JWT (chữ ký HS256 + thời hạn). Có 2 loại token: access và refresh.
 * Mỗi token mang claim "sexp" = mốc hết hạn của cả phiên đăng nhập (đăng nhập + refreshExpirationMs, mặc định 24h).
 * Làm mới token giữ nguyên mốc này nên phiên không thể kéo dài quá 24h; không token nào sống quá mốc đó.
 */
@Service
public class JwtService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";
    private static final String SESSION_EXP = "sexp";

    /** Token refresh hợp lệ: chủ sở hữu và mốc hết hạn phiên (epoch ms). */
    public record RefreshClaims(Long userId, long sessionExpiresAt) {
    }

    private final SecretKey key;
    private final long accessExpirationMs;
    private final long refreshExpirationMs;

    public JwtService(AppProperties props) {
        byte[] secret = props.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("app.jwt.secret phải dài tối thiểu 32 ký tự");
        }
        this.key = Keys.hmacShaKeyFor(secret);
        this.accessExpirationMs = props.jwt().accessExpirationMs();
        this.refreshExpirationMs = props.jwt().refreshExpirationMs();
    }

    /** Mốc hết hạn cho một phiên đăng nhập mới bắt đầu từ bây giờ. */
    public long newSessionExpiresAt() {
        return System.currentTimeMillis() + refreshExpirationMs;
    }

    public String generateAccessToken(User user, long sessionExpiresAt) {
        return build(user, TYPE_ACCESS, accessExpirationMs, sessionExpiresAt);
    }

    public String generateRefreshToken(User user, long sessionExpiresAt) {
        return build(user, TYPE_REFRESH, refreshExpirationMs, sessionExpiresAt);
    }

    public long getAccessExpirationSeconds() {
        return accessExpirationMs / 1000;
    }

    /** Trả về userId nếu token hợp lệ (đúng chữ ký, còn hạn, đúng loại), ngược lại trả rỗng. */
    public Optional<Long> parseUserId(String token, String expectedType) {
        return parse(token, expectedType).map(c -> Long.parseLong(c.getSubject()));
    }

    /** Đọc refresh token; token cũ (trước khi có "sexp") được tính mốc phiên từ lúc cấp token. */
    public Optional<RefreshClaims> parseRefresh(String token) {
        return parse(token, TYPE_REFRESH).map(c -> {
            Long sexp = c.get(SESSION_EXP, Long.class);
            long sessionEnd = sexp != null ? sexp : c.getIssuedAt().getTime() + refreshExpirationMs;
            return new RefreshClaims(Long.parseLong(c.getSubject()), sessionEnd);
        }).filter(r -> r.sessionExpiresAt() > System.currentTimeMillis());
    }

    private Optional<Claims> parse(String token, String expectedType) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            return expectedType.equals(claims.get("type", String.class)) ? Optional.of(claims) : Optional.empty();
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private String build(User user, String type, long ttlMs, long sessionExpiresAt) {
        Date now = new Date();
        long exp = Math.min(now.getTime() + ttlMs, sessionExpiresAt); // không sống quá mốc hết hạn phiên
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("email", user.getEmail())
                .claim("role", user.getRole().name())
                .claim("type", type)
                .claim(SESSION_EXP, sessionExpiresAt)
                .issuedAt(now)
                .expiration(new Date(exp))
                .signWith(key)
                .compact();
    }
}
