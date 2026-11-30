package com.tourdulich.cache;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.TypeFactory;
import com.tourdulich.dto.common.PageResponse;
import com.tourdulich.dto.tour.CategoryResponse;
import com.tourdulich.dto.tour.DestinationResponse;
import com.tourdulich.dto.tour.TourDetail;
import com.tourdulich.dto.tour.TourSummary;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.TimeoutOptions;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.data.redis.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cache Redis cho dữ liệu công khai. Chỉ bật khi có {@code REDIS_URL} (spring.data.redis.url); không có thì dùng
 * CacheManager no-op: {@code @Cacheable} không làm gì và app chạy y như khi chưa có Redis.
 *
 * <p>Giá trị lưu dạng JSON có kiểu cố định cho từng cache (không dùng JDK serialization hay @class động): đọc được bằng
 * redis-cli, không có rủi ro giải tuần tự hóa class tùy ý, và đổi class DTO không làm hỏng app (xem {@link #KEY_PREFIX}).
 */
@Slf4j
@Configuration
public class RedisCacheConfig {

    /** Tăng số phiên bản khi đổi cấu trúc DTO được cache, để bản chạy mới không đọc nhầm dữ liệu cũ trong Redis. */
    static final String KEY_PREFIX = "tourdulich:v1:";

    @Bean
    public CacheManager cacheManager(Environment env, ObjectProvider<RedisConnectionFactory> connectionFactory,
                                     ObjectMapper objectMapper) {
        if (!StringUtils.hasText(env.getProperty("spring.data.redis.url"))) {
            log.info("Chưa đặt REDIS_URL: tắt cache Redis, dữ liệu công khai được đọc thẳng từ CSDL.");
            return new NoOpCacheManager();
        }
        RedisCacheWriter writer = RedisCacheWriter.nonLockingRedisCacheWriter(
                connectionFactory.getObject(), BatchStrategies.scan(200)); // SCAN, không dùng KEYS khi xóa cả cache
        log.info("Bật cache Redis cho dữ liệu công khai (tiền tố khóa '{}').", KEY_PREFIX);
        return RedisCacheManager.builder(writer)
                .cacheDefaults(baseConfig())
                .withInitialCacheConfigurations(cacheConfigurations(objectMapper))
                .disableCreateOnMissingCache() // chỉ các cache đã khai báo; tên lạ trả null thay vì âm thầm tạo cache không kiểu
                .build();
    }

    /**
     * Khi Redis mất kết nối, từ chối lệnh ngay thay vì xếp hàng đợi (mặc định Lettuce xếp hàng nên request bị treo tới hết
     * timeout). Kết hợp {@link LenientCacheErrorHandler}: cache chết thì bỏ qua cache, trang vẫn tải từ CSDL.
     * Lettuce tự nối lại ở nền. Vẫn giữ các thiết lập timeout mà Spring Boot đặt mặc định.
     */
    @Bean
    LettuceClientConfigurationBuilderCustomizer lettuceFailFast(RedisProperties properties) {
        Duration connectTimeout = properties.getConnectTimeout() != null ? properties.getConnectTimeout() : Duration.ofSeconds(1);
        return builder -> builder.clientOptions(ClientOptions.builder()
                .autoReconnect(true)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .socketOptions(SocketOptions.builder().connectTimeout(connectTimeout).build())
                .timeoutOptions(TimeoutOptions.enabled())
                .build());
    }

    private static RedisCacheConfiguration baseConfig() {
        return RedisCacheConfiguration.defaultCacheConfig()
                .disableCachingNullValues()
                .prefixCacheNameWith(KEY_PREFIX);
    }

    /**
     * Mỗi cache một kiểu JSON và một TTL. TTL chỉ là lưới an toàn (dữ liệu đổi thì {@link PublicCacheEvictor} đã xóa);
     * cache phụ thuộc thời gian hiện tại (tour nổi bật lọc theo ngày khởi hành) và danh sách thì để ngắn.
     */
    static Map<String, RedisCacheConfiguration> cacheConfigurations(ObjectMapper mapper) {
        TypeFactory types = mapper.getTypeFactory();
        RedisCacheConfiguration base = baseConfig();
        Map<String, RedisCacheConfiguration> configs = new LinkedHashMap<>();
        configs.put(CacheNames.CATEGORIES,
                entry(base, mapper, types.constructCollectionType(List.class, CategoryResponse.class), Duration.ofMinutes(10)));
        configs.put(CacheNames.DESTINATIONS,
                entry(base, mapper, types.constructCollectionType(List.class, DestinationResponse.class), Duration.ofMinutes(10)));
        configs.put(CacheNames.FEATURED,
                entry(base, mapper, types.constructCollectionType(List.class, TourSummary.class), Duration.ofMinutes(2)));
        configs.put(CacheNames.TOURS,
                entry(base, mapper, types.constructParametricType(PageResponse.class, TourSummary.class), Duration.ofMinutes(2)));
        configs.put(CacheNames.TOUR_DETAIL,
                entry(base, mapper, types.constructType(TourDetail.class), Duration.ofMinutes(5)));
        return configs;
    }

    private static RedisCacheConfiguration entry(RedisCacheConfiguration base, ObjectMapper mapper, JavaType type, Duration ttl) {
        return base.entryTtl(ttl)
                .serializeValuesWith(SerializationPair.fromSerializer(new Jackson2JsonRedisSerializer<Object>(mapper, type)));
    }
}
