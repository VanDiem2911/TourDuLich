package com.tourdulich.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.tourdulich.config.AppProperties;
import com.tourdulich.exception.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.LongSupplier;

/**
 * Tải ảnh lên Cloudinary bằng "signed upload": backend ký yêu cầu bằng API secret nên chỉ Admin (qua backend) mới tải được,
 * khác với unsigned preset ở frontend (ai biết tên cloud + preset cũng tải lên được). Secret không bao giờ ra khỏi server.
 *
 * <p>Chữ ký = SHA-1 của các tham số cần ký (sắp theo tên, dạng {@code a=1&b=2}) nối với API secret, hex thường.
 * Gọi thẳng REST API thay vì dùng SDK vì chỉ cần đúng một lệnh gọi.
 */
@Slf4j
@Component
public class CloudinaryClient {

    private final AppProperties.Cloudinary config;
    private final boolean configured;
    private final RestClient http;
    private final LongSupplier epochSeconds;

    @Autowired // có hai constructor: Spring dùng cái này, cái còn lại (package-private) chỉ để test
    public CloudinaryClient(AppProperties props) {
        this(props.upload().cloudinary(), props.upload().cloudinaryConfigured(), defaultRestClient(),
                () -> System.currentTimeMillis() / 1000);
    }

    /** Dùng cho test: truyền RestClient (giả) và đồng hồ cố định. */
    CloudinaryClient(AppProperties.Cloudinary config, boolean configured, RestClient http, LongSupplier epochSeconds) {
        this.config = config;
        this.configured = configured;
        this.http = http;
        this.epochSeconds = epochSeconds;
    }

    private static RestClient defaultRestClient() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(30)); // ảnh tối đa 5MB, đủ rộng cho mạng chậm
        return RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return configured;
    }

    /** Tải ảnh lên và trả về URL https đã bật tự chọn định dạng/chất lượng (f_auto,q_auto) để tải nhanh. */
    public String upload(byte[] image, String fileName) {
        if (!configured) {
            throw new IllegalStateException("Cloudinary chưa được cấu hình");
        }
        String timestamp = String.valueOf(epochSeconds.getAsLong());
        Map<String, String> signed = new TreeMap<>();
        signed.put("folder", config.folder());
        signed.put("timestamp", timestamp);

        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new NamedResource(image, fileName));
        form.add("api_key", config.apiKey());
        form.add("timestamp", timestamp);
        form.add("folder", config.folder());
        form.add("signature", sign(signed, config.apiSecret()));

        JsonNode response;
        try {
            response = http.post()
                    .uri("https://api.cloudinary.com/v1_1/{cloud}/image/upload", config.cloudName())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            // Cloudinary trả {"error":{"message":"..."}}; thông điệp này (sai khóa, ảnh bị từ chối...) giúp Admin tự sửa
            log.error("Cloudinary từ chối tải ảnh (HTTP {}): {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Cloudinary từ chối ảnh: " + errorMessage(e));
        } catch (RestClientException e) {
            log.error("Không kết nối được Cloudinary: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Không kết nối được Cloudinary, vui lòng thử lại sau!");
        }
        String url = response == null ? null : response.path("secure_url").asText(null);
        if (url == null || url.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Cloudinary không trả về đường dẫn ảnh");
        }
        return url.replace("/upload/", "/upload/f_auto,q_auto/");
    }

    /** Chữ ký theo tài liệu Cloudinary: SHA-1("k1=v1&k2=v2" + apiSecret), các tham số sắp theo tên. */
    static String sign(Map<String, String> params, String apiSecret) {
        StringBuilder toSign = new StringBuilder();
        new TreeMap<>(params).forEach((k, v) -> {
            if (toSign.length() > 0) {
                toSign.append('&');
            }
            toSign.append(k).append('=').append(v);
        });
        toSign.append(apiSecret);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(toSign.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // SHA-1 luôn có trong JDK
        }
    }

    private static String errorMessage(RestClientResponseException e) {
        String body = e.getResponseBodyAsString();
        int i = body.indexOf("\"message\"");
        if (i >= 0) {
            int start = body.indexOf('"', body.indexOf(':', i) + 1);
            int end = start < 0 ? -1 : body.indexOf('"', start + 1);
            if (start >= 0 && end > start) {
                return body.substring(start + 1, end);
            }
        }
        return "HTTP " + e.getStatusCode().value();
    }

    /** Phần file trong multipart cần có tên file thì Cloudinary mới nhận là một tệp. */
    private static final class NamedResource extends ByteArrayResource {
        private final String filename;

        NamedResource(byte[] bytes, String filename) {
            super(bytes);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return filename;
        }
    }
}
