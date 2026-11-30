package com.tourdulich.cache;

import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Configuration;

/**
 * Bật {@code @Cacheable}. CacheManager do {@link RedisCacheConfig} cung cấp (Redis, hoặc no-op khi chưa cấu hình Redis).
 * Tách riêng khỏi RedisCacheConfig để lớp này (được khởi tạo rất sớm) không kéo theo các bean khác.
 */
@Configuration
@EnableCaching
public class CachingConfig implements CachingConfigurer {

    @Override
    public CacheErrorHandler errorHandler() {
        return new LenientCacheErrorHandler();
    }
}
