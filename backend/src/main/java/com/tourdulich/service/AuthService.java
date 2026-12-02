package com.tourdulich.service;

import com.tourdulich.dto.auth.*;
import com.tourdulich.dto.common.MessageResponse;
import com.tourdulich.entity.User;
import com.tourdulich.entity.enums.Role;
import com.tourdulich.entity.enums.UserStatus;
import com.tourdulich.exception.ApiException;
import com.tourdulich.repository.UserRepository;
import com.tourdulich.security.GoogleTokenVerifier;
import com.tourdulich.security.JwtService;
import com.tourdulich.security.PasswordResetCodes;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String BAD_CREDENTIALS = "Email hoặc mật khẩu không đúng!";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final MailService mailService;
    private final GoogleTokenVerifier googleTokenVerifier;
    private final PasswordResetCodes resetCodes;

    @Transactional
    public UserResponse register(RegisterRequest req) {
        if (!req.password().equals(req.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ",
                    Map.of("confirmPassword", "Xác nhận mật khẩu không khớp"));
        }
        String email = normalizeEmail(req.email());
        if (userRepository.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email này đã được đăng ký tài khoản!",
                    Map.of("email", "Email này đã được đăng ký tài khoản!"));
        }

        User user = new User();
        user.setFullName(req.fullName().trim());
        user.setEmail(email);
        user.setPhone(blankToNull(req.phone()));
        user.setAddress(blankToNull(req.address()));
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(Role.ROLE_CUSTOMER);
        user.setStatus(UserStatus.ACTIVE);
        userRepository.save(user);

        mailService.sendRegistrationSuccess(user);
        return UserResponse.from(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        User user = userRepository.findByEmail(normalizeEmail(req.email()))
                .orElseThrow(() -> ApiException.unauthorized(BAD_CREDENTIALS));
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized(BAD_CREDENTIALS);
        }
        // Chỉ báo "bị khóa" sau khi đã đúng mật khẩu để không lộ email nào tồn tại
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw ApiException.forbidden("Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên!");
        }
        return issueTokens(user, jwtService.newSessionExpiresAt());
    }

    /**
     * Đăng nhập bằng Google. Email đã có tài khoản thì đăng nhập vào tài khoản đó (Google đã xác minh email),
     * chưa có thì tự tạo tài khoản khách hàng. Tài khoản tạo qua Google có mật khẩu ngẫu nhiên không ai biết,
     * nên chỉ đăng nhập được bằng Google, trừ khi đặt mật khẩu riêng qua chức năng quên mật khẩu.
     */
    @Transactional
    public AuthResponse loginWithGoogle(GoogleLoginRequest req) {
        if (!googleTokenVerifier.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Chức năng đăng nhập bằng Google chưa được bật!");
        }
        GoogleTokenVerifier.GoogleUser google = googleTokenVerifier.verify(req.credential())
                .orElseThrow(() -> ApiException.unauthorized("Đăng nhập Google không hợp lệ hoặc đã hết hạn, vui lòng thử lại!"));
        String email = normalizeEmail(google.email());

        User user = userRepository.findByEmail(email).orElseGet(() -> {
            User u = new User();
            String name = google.name() == null || google.name().isBlank() ? email.substring(0, email.indexOf('@')) : google.name().trim();
            u.setFullName(name.length() > 100 ? name.substring(0, 100) : name);
            u.setEmail(email);
            u.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
            u.setRole(Role.ROLE_CUSTOMER);
            u.setStatus(UserStatus.ACTIVE);
            userRepository.save(u);
            mailService.sendRegistrationSuccess(u);
            return u;
        });
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw ApiException.forbidden("Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên!");
        }
        return issueTokens(user, jwtService.newSessionExpiresAt());
    }

    /** Client ID cho nút Google ở frontend; rỗng nghĩa là chưa cấu hình (frontend ẩn nút). */
    public Map<String, Object> googleConfig() {
        return Map.of("enabled", googleTokenVerifier.isEnabled(), "clientId", googleTokenVerifier.clientId());
    }

    @Transactional(readOnly = true)
    public AuthResponse refresh(RefreshRequest req) {
        // Làm mới giữ nguyên mốc hết hạn phiên: quá 24h kể từ lúc đăng nhập thì bắt buộc đăng nhập lại
        JwtService.RefreshClaims claims = jwtService.parseRefresh(req.refreshToken())
                .orElseThrow(() -> ApiException.unauthorized("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"));
        User user = userRepository.findById(claims.userId())
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> ApiException.unauthorized("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"));
        return issueTokens(user, claims.sessionExpiresAt());
    }

    @Transactional(readOnly = true)
    public UserResponse me(Long userId) {
        return userRepository.findById(userId)
                .map(UserResponse::from)
                .orElseThrow(() -> ApiException.unauthorized("Vui lòng đăng nhập để tiếp tục"));
    }

    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Vui lòng đăng nhập để tiếp tục"));
        user.setFullName(req.fullName().trim());
        user.setPhone(blankToNull(req.phone()));
        user.setAddress(blankToNull(req.address()));
        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Vui lòng đăng nhập để tiếp tục"));
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ",
                    Map.of("currentPassword", "Mật khẩu hiện tại không đúng"));
        }
        if (req.currentPassword().equals(req.newPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ",
                    Map.of("newPassword", "Mật khẩu mới phải khác mật khẩu hiện tại"));
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);
    }

    /**
     * Gửi mã 6 số đặt lại mật khẩu qua email. Luôn trả cùng một thông báo dù email có tồn tại hay không, hay xin mã
     * quá nhanh, để không lộ email nào đã đăng ký (mail gửi bất đồng bộ nên thời gian phản hồi không lệch theo SMTP).
     */
    @Transactional(readOnly = true)
    public MessageResponse forgotPassword(ForgotPasswordRequest req) {
        userRepository.findByEmail(normalizeEmail(req.email()))
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .ifPresent(u -> resetCodes.issue(u.getId()).ifPresent(code ->
                        mailService.sendPasswordResetCode(u.getEmail(), u.getFullName(), code,
                                PasswordResetCodes.TTL_MINUTES)));
        return new MessageResponse("Nếu email đã đăng ký, mã xác nhận đã được gửi. "
                + "Vui lòng kiểm tra hộp thư (kể cả mục Spam).");
    }

    /** Bước 2: xác nhận mã 6 số, đúng thì cấp vé để đặt mật khẩu mới. */
    @Transactional(readOnly = true)
    public VerifyResetCodeResponse verifyResetCode(VerifyResetCodeRequest req) {
        return userRepository.findByEmail(normalizeEmail(req.email()))
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .flatMap(u -> resetCodes.verify(u.getId(), req.code()))
                .map(VerifyResetCodeResponse::new)
                .orElseThrow(() -> ApiException.badRequest(
                        "Mã xác nhận không đúng hoặc đã hết hạn. Nhập sai nhiều lần thì cần gửi lại mã mới!"));
    }

    /** Bước 3: đặt mật khẩu mới bằng vé nhận được ở bước 2. */
    @Transactional
    public MessageResponse resetPassword(ResetPasswordRequest req) {
        // Kiểm tra trước khi dùng vé để gõ nhầm ô xác nhận không làm mất vé
        if (!req.newPassword().equals(req.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ",
                    Map.of("confirmPassword", "Xác nhận mật khẩu không khớp"));
        }
        User user = userRepository.findByEmail(normalizeEmail(req.email()))
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .filter(u -> resetCodes.redeem(u.getId(), req.resetToken()))
                .orElseThrow(() -> ApiException.badRequest(
                        "Phiên đặt lại mật khẩu không hợp lệ hoặc đã hết hạn, vui lòng xin mã mới!"));
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);
        return new MessageResponse("Đặt lại mật khẩu thành công! Vui lòng đăng nhập bằng mật khẩu mới.");
    }

    private AuthResponse issueTokens(User user, long sessionExpiresAt) {
        return new AuthResponse(
                jwtService.generateAccessToken(user, sessionExpiresAt),
                jwtService.generateRefreshToken(user, sessionExpiresAt),
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                sessionExpiresAt,
                UserResponse.from(user));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
