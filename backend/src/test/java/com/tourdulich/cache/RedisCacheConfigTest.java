package com.tourdulich.cache;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.tourdulich.dto.common.PageResponse;
import com.tourdulich.dto.tour.CategoryResponse;
import com.tourdulich.dto.tour.DestinationResponse;
import com.tourdulich.dto.tour.TourDetail;
import com.tourdulich.dto.tour.TourSummary;
import com.tourdulich.entity.enums.TourRegion;
import com.tourdulich.entity.enums.TourStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.env.MockEnvironment;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RedisCacheConfigTest {

    /** Giống ObjectMapper mà Spring Boot dựng từ application.yml (ngày dạng chuỗi ISO, bỏ trường null). */
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .serializationInclusion(JsonInclude.Include.NON_NULL)
            .build();

    private static TourSummary summary(long id) {
        return new TourSummary(id, "T-" + id, "Phú Quốc 3N2Đ", 7L, "Biển đảo", "TP.HCM", "Phú Quốc", "3N2Đ", "Máy bay",
                LocalDateTime.of(2026, 12, 1, 7, 30), 1_000_000L, 800_000L, 30, 12, "/img/a.jpg", null,
                TourStatus.ACTIVE, TourRegion.DOMESTIC, 1_200_000L);
    }

    @SuppressWarnings("unchecked")
    private <T> T roundTrip(String cacheName, T value) {
        RedisCacheConfiguration config = RedisCacheConfig.cacheConfigurations(mapper).get(cacheName);
        assertNotNull(config, cacheName);
        ByteBuffer bytes = config.getValueSerializationPair().write(value);
        return (T) config.getValueSerializationPair().read(bytes);
    }

    @Test
    void everyPublicCacheHasAConfiguration() {
        assertEquals(CacheNames.ALL.size(), RedisCacheConfig.cacheConfigurations(mapper).size());
        assertTrue(RedisCacheConfig.cacheConfigurations(mapper).keySet().containsAll(CacheNames.ALL));
    }

    @Test
    void tourPageSurvivesRedisRoundTripWithItsTypes() {
        PageResponse<TourSummary> page = new PageResponse<>(List.of(summary(1), summary(2)), 1, 9, 2, 1);
        PageResponse<TourSummary> back = roundTrip(CacheNames.TOURS, page);
        assertEquals(page, back);
        assertInstanceOf(TourSummary.class, back.content().get(0)); // không phải LinkedHashMap
        assertEquals(LocalDateTime.of(2026, 12, 1, 7, 30), back.content().get(0).departureDate());
    }

    @Test
    void tourDetailSurvivesRedisRoundTrip() {
        TourDetail detail = TourDetail.of(summary(1), "Ngày 1: ...\nNgày 2: ...", "Lưu ý", List.of("/a.jpg", "/b.jpg"),
                List.of(summary(2), summary(3)));
        assertEquals(detail, roundTrip(CacheNames.TOUR_DETAIL, detail));
    }

    @Test
    void listCachesSurviveRedisRoundTrip() {
        List<CategoryResponse> cats = List.of(new CategoryResponse(1L, "Biển đảo", null, 5), new CategoryResponse(2L, "Quốc tế", "Mô tả", 0));
        assertEquals(cats, roundTrip(CacheNames.CATEGORIES, cats));

        List<DestinationResponse> dests = List.of(new DestinationResponse("Phú Quốc", 3, "/p.jpg"), new DestinationResponse("Huế", 1, null));
        assertEquals(dests, roundTrip(CacheNames.DESTINATIONS, dests));

        List<TourSummary> featured = List.of(summary(1), summary(2));
        assertEquals(featured, roundTrip(CacheNames.FEATURED, featured));
    }

    @Test
    void storedValueIsPlainJsonWithoutClassNames() {
        RedisCacheConfiguration config = RedisCacheConfig.cacheConfigurations(mapper).get(CacheNames.CATEGORIES);
        ByteBuffer bytes = config.getValueSerializationPair().write(List.of(new CategoryResponse(1L, "Biển đảo", null, 5)));
        byte[] raw = new byte[bytes.remaining()];
        bytes.get(raw);
        String json = new String(raw, StandardCharsets.UTF_8);
        assertEquals("[{\"id\":1,\"name\":\"Biển đảo\",\"tourCount\":5}]", json);
    }

    @Test
    void keysArePrefixedWithTheSchemaVersion() {
        RedisCacheConfiguration config = RedisCacheConfig.cacheConfigurations(mapper).get(CacheNames.TOURS);
        assertEquals("tourdulich:v1:tours::p=1", config.getKeyPrefixFor(CacheNames.TOURS) + "p=1");
    }

    @Test
    void searchAndFeaturedCachesAreShortLived() {
        Map<String, RedisCacheConfiguration> configs = RedisCacheConfig.cacheConfigurations(mapper);
        assertEquals(Duration.ofMinutes(2), configs.get(CacheNames.TOURS).getTtlFunction().getTimeToLive(null, null));
        assertEquals(Duration.ofMinutes(2), configs.get(CacheNames.FEATURED).getTtlFunction().getTimeToLive(null, null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void withoutRedisUrlCachingIsDisabledAndRedisIsNeverTouched() {
        ObjectProvider<RedisConnectionFactory> provider = mock(ObjectProvider.class);
        CacheManager manager = new RedisCacheConfig().cacheManager(new MockEnvironment().withProperty("spring.data.redis.url", "  "),
                provider, mapper);
        assertInstanceOf(NoOpCacheManager.class, manager);
        verifyNoInteractions(provider);
    }

    @Test
    @SuppressWarnings("unchecked")
    void withRedisUrlARedisCacheManagerIsBuilt() {
        ObjectProvider<RedisConnectionFactory> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(mock(RedisConnectionFactory.class));
        CacheManager manager = new RedisCacheConfig().cacheManager(
                new MockEnvironment().withProperty("spring.data.redis.url", "redis://localhost:6379"), provider, mapper);
        assertInstanceOf(RedisCacheManager.class, manager);
    }
}
