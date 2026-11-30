package com.tourdulich.service;

import com.tourdulich.config.AppProperties;
import com.tourdulich.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CloudinaryClientTest {

    private static final AppProperties.Cloudinary CONFIG = new AppProperties.Cloudinary("democloud", "key123", "abcd", "tourdulich");

    private MockRestServiceServer server;
    private CloudinaryClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CloudinaryClient(CONFIG, true, builder.build(), () -> 1315060510L);
    }

    /** Ví dụ chính thức trong tài liệu Cloudinary "Generating authentication signatures" (api_secret = abcd). */
    @Test
    void signatureMatchesTheExampleInCloudinaryDocs() {
        String signature = CloudinaryClient.sign(Map.of(
                "timestamp", "1315060510",
                "public_id", "sample_image",
                "eager", "w_400,h_300,c_pad|w_260,h_200,c_crop"), "abcd");
        assertEquals("bfd09f95f331f558cbd1320e67aa8d488770583e", signature);
    }

    @Test
    void uploadsSignedMultipartAndReturnsTheOptimizedUrl() {
        String expectedSignature = CloudinaryClient.sign(Map.of("folder", "tourdulich", "timestamp", "1315060510"), "abcd");
        server.expect(requestTo("https://api.cloudinary.com/v1_1/democloud/image/upload"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"api_key\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("key123")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"signature\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(expectedSignature)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"folder\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("filename=\"anh.jpg\"")))
                // API secret không bao giờ được gửi đi (chỉ dùng để ký)
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("abcd"))))
                .andRespond(withSuccess("{\"secure_url\":\"https://res.cloudinary.com/democloud/image/upload/v1/tourdulich/x.jpg\"}",
                        MediaType.APPLICATION_JSON));

        String url = client.upload(new byte[]{1, 2, 3}, "anh.jpg");

        assertEquals("https://res.cloudinary.com/democloud/image/upload/f_auto,q_auto/v1/tourdulich/x.jpg", url);
        server.verify();
    }

    @Test
    void cloudinaryRejectionBecomesBadGatewayWithItsMessage() {
        server.expect(requestTo("https://api.cloudinary.com/v1_1/democloud/image/upload"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Invalid Signature\"}}"));

        ApiException e = assertThrows(ApiException.class, () -> client.upload(new byte[]{1}, "a.jpg"));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
        assertTrue(e.getMessage().contains("Invalid Signature"), e.getMessage());
    }

    @Test
    void responseWithoutUrlIsTreatedAsAFailure() {
        server.expect(requestTo("https://api.cloudinary.com/v1_1/democloud/image/upload"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        ApiException e = assertThrows(ApiException.class, () -> client.upload(new byte[]{1}, "a.jpg"));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
    }

    @Test
    void notConfiguredClientRefusesToUpload() {
        CloudinaryClient off = new CloudinaryClient(null, false, RestClient.create(), () -> 0L);
        assertFalse(off.isConfigured());
        assertThrows(IllegalStateException.class, () -> off.upload(new byte[]{1}, "a.jpg"));
    }
}
