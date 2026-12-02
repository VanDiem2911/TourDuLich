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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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

    private static final AppProperties.Cloudinary CONFIG = new AppProperties.Cloudinary("democloud", "TourDuLich");
    private static final String ENDPOINT = "https://api.cloudinary.com/v1_1/democloud/image/upload";

    private MockRestServiceServer server;
    private CloudinaryClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CloudinaryClient(CONFIG, true, builder.build());
    }

    @Test
    void uploadsTheFileWithThePresetAndReturnsTheOptimizedUrl() {
        server.expect(requestTo(ENDPOINT))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(containsString("name=\"upload_preset\"")))
                .andExpect(content().string(containsString("TourDuLich")))
                .andExpect(content().string(containsString("name=\"file\"; filename=\"anh.jpg\"")))
                // Unsigned preset: không có khóa hay chữ ký nào được gửi đi
                .andExpect(content().string(not(containsString("api_key"))))
                .andExpect(content().string(not(containsString("signature"))))
                .andRespond(withSuccess("{\"secure_url\":\"https://res.cloudinary.com/democloud/image/upload/v1/tours/x.jpg\"}",
                        MediaType.APPLICATION_JSON));

        String url = client.upload(new byte[]{1, 2, 3}, "anh.jpg");

        assertEquals("https://res.cloudinary.com/democloud/image/upload/f_auto,q_auto/v1/tours/x.jpg", url);
        server.verify();
    }

    @Test
    void cloudinaryRejectionBecomesBadGatewayWithItsMessage() {
        server.expect(requestTo(ENDPOINT))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Upload preset not found\"}}"));

        ApiException e = assertThrows(ApiException.class, () -> client.upload(new byte[]{1}, "a.jpg"));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
        assertTrue(e.getMessage().contains("Upload preset not found"), e.getMessage());
    }

    @Test
    void responseWithoutUrlIsTreatedAsAFailure() {
        server.expect(requestTo(ENDPOINT)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        ApiException e = assertThrows(ApiException.class, () -> client.upload(new byte[]{1}, "a.jpg"));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
    }

    @Test
    void notConfiguredClientRefusesToUpload() {
        CloudinaryClient off = new CloudinaryClient(null, false, RestClient.create());
        assertFalse(off.isConfigured());
        assertThrows(IllegalStateException.class, () -> off.upload(new byte[]{1}, "a.jpg"));
    }
}
