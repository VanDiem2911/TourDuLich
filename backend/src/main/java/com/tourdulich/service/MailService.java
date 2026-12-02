package com.tourdulich.service;

import com.tourdulich.config.AppProperties;
import com.tourdulich.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Gửi email bất đồng bộ. Lỗi gửi mail chỉ được ghi log, không làm hỏng nghiệp vụ chính
 * (đăng ký, đặt tour...). Khi app.mail.enabled=false thì chỉ ghi log để dev không cần SMTP.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MailService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AppProperties props;

    @Async
    public void send(String to, String subject, String body) {
        doSend(to, null, subject, body);
    }

    /** replyTo: địa chỉ nhận khi người đọc bấm "Trả lời" (null = trả lời về địa chỉ gửi). */
    private void doSend(String to, String replyTo, String subject, String body) {
        if (!props.mail().enabled()) {
            log.info("[MAIL tắt] To={} | Subject={}\n{}", to, subject, body);
            return;
        }
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("Chưa cấu hình SMTP (spring.mail.host) nên không gửi được mail tới {}", to);
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(props.mail().from());
            msg.setTo(to);
            if (replyTo != null && !replyTo.isBlank()) {
                msg.setReplyTo(replyTo);
            }
            msg.setSubject(subject);
            msg.setText(body);
            sender.send(msg);
        } catch (Exception ex) {
            log.warn("Gửi mail tới {} thất bại: {}", to, ex.getMessage());
        }
    }

    public void sendBookingCreated(String to, String contactName, String bookingCode, long totalAmount) {
        send(to,
                "Xác nhận đặt tour " + bookingCode,
                "Xin chào " + contactName + ",\n\n"
                        + "Đơn đặt tour " + bookingCode + " của bạn đã được ghi nhận với tổng tiền "
                        + String.format("%,d", totalAmount) + " VND. "
                        + "Vui lòng thanh toán để chúng tôi xác nhận chỗ cho bạn.\n\n"
                        + "Trân trọng,\nWebsite Tour Du Lịch");
    }

    public void sendPaymentSuccess(String to, String contactName, String bookingCode) {
        send(to,
                "Thanh toán thành công đơn " + bookingCode,
                "Xin chào " + contactName + ",\n\n"
                        + "Chúng tôi đã nhận được thanh toán cho đơn đặt tour " + bookingCode + ". "
                        + "Cảm ơn bạn đã tin tưởng chúng tôi!\n\n"
                        + "Trân trọng,\nWebsite Tour Du Lịch");
    }

    public void sendBookingCancelled(String to, String contactName, String bookingCode, String reason) {
        send(to,
                "Đơn đặt tour " + bookingCode + " đã được hủy",
                "Xin chào " + contactName + ",\n\n"
                        + "Đơn đặt tour " + bookingCode + " đã được hủy."
                        + (reason == null || reason.isBlank() ? "" : "\nLý do: " + reason) + "\n\n"
                        + "Trân trọng,\nWebsite Tour Du Lịch");
    }

    /**
     * Báo Admin có liên hệ mới. Reply-To = email khách nên Admin bấm "Trả lời" trong hộp thư là gửi thẳng cho khách.
     * Gọi trực tiếp từ bên ngoài nên @Async có hiệu lực: khách không phải chờ SMTP.
     */
    @Async
    public void sendNewContactToAdmin(String adminEmail, String fromName, String fromEmail, String phone,
                                      String subject, String message) {
        doSend(adminEmail, fromEmail,
                "[Liên hệ mới] " + subject,
                "Có liên hệ mới gửi từ website Tour Du Lịch.\n\n"
                        + "Họ tên: " + fromName + "\n"
                        + "Email: " + fromEmail + "\n"
                        + "Số điện thoại: " + (phone == null ? "(không có)" : phone) + "\n"
                        + "Thời gian: " + LocalDateTime.now().format(TIME_FORMAT) + "\n"
                        + "Tiêu đề: " + subject + "\n\n"
                        + "Nội dung:\n" + message + "\n\n"
                        + "---\nBấm \"Trả lời\" để phản hồi trực tiếp cho khách, hoặc vào trang Quản trị > Liên hệ.");
    }

    public void sendContactReply(String to, String fullName, String subject, String replyContent) {
        send(to,
                "Phản hồi: " + subject,
                "Xin chào " + fullName + ",\n\n" + replyContent + "\n\nTrân trọng,\nWebsite Tour Du Lịch");
    }

    /** Gọi từ AuthService nên @Async có hiệu lực: phản hồi không chậm đi khi email có tồn tại. */
    @Async
    public void sendPasswordResetCode(String to, String fullName, String code, int minutes) {
        doSend(to, null,
                "Mã đặt lại mật khẩu",
                "Xin chào " + fullName + ",\n\n"
                        + "Mã xác nhận để đặt lại mật khẩu của bạn là:\n\n"
                        + "    " + code + "\n\n"
                        + "Mã có hiệu lực " + minutes + " phút và chỉ dùng được một lần. "
                        + "Không chia sẻ mã này cho bất kỳ ai.\n\n"
                        + "Nếu bạn không yêu cầu, hãy bỏ qua email này; mật khẩu của bạn không thay đổi.\n\n"
                        + "Trân trọng,\nWebsite Tour Du Lịch");
    }

    public void sendRegistrationSuccess(User user) {
        send(user.getEmail(),
                "Đăng ký tài khoản thành công",
                "Xin chào " + user.getFullName() + ",\n\n"
                        + "Tài khoản của bạn đã được tạo thành công. Bạn có thể đăng nhập và đặt tour ngay bây giờ.\n\n"
                        + "Trân trọng,\nWebsite Tour Du Lịch");
    }
}
