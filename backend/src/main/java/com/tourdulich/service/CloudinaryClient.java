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
import java.time.Duration;

/**
 * Tải ảnh lên Cloudinary bằng "unsigned upload preset": chỉ cần tên cloud và tên preset (preset phải ở chế độ Unsigned
 * trong Cloudinary > Settings > Upload), không cần API key hay secret. Preset quyết định thư mục lưu và các quy tắc ảnh.
 *
 * <p>Việc tải đi qua backend nên chỉ Admin gọi được (POST /api/admin/uploads), ảnh được kiểm tra theo nội dung thật trước
 * khi gửi, và tên cloud/preset nằm trong cấu hình server thay vì lộ trong mã frontend. Lưu ý đặc tính của unsigned preset:
 * ai biết cả hai giá trị này vẫn có thể tự tải ảnh lên cloud đó; muốn chặt hơn thì chuyển sang signed upload (API secret).
 * Gọi thẳng REST API thay vì dùng SDK vì chỉ cần đúng một lệnh gọi.
 */
@Slf4j
@Component
public class CloudinaryClient {

    private final AppProperties.Cloudinary config;
    private final boolean configured;
    private final RestClient http;

    @Autowired // có hai constructor: Spring dùng cái này, cái còn lại (package-private) chỉ để test
    public CloudinaryClient(AppProperties props) {
        this(props.upload().cloudinary(), props.upload().cloudinaryConfigured(), defaultRestClient());
    }

    /** Dùng cho test: truyền RestClient (giả). */
    CloudinaryClient(AppProperties.Cloudinary config, boolean configured, RestClient http) {
        this.config = config;
        this.configured = configured;
        this.http = http;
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
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new NamedResource(image, fileName));
        form.add("upload_preset", config.uploadPreset());

        JsonNode response;
        try {
            response = http.post()
                    .uri("https://api.cloudinary.com/v1_1/{cloud}/image/upload", config.cloudName())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            // Cloudinary trả {"error":{"message":"..."}}; thông điệp này (sai tên preset, preset không phải Unsigned...) giúp Admin tự sửa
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
