package com.tourdulich.cache;

import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.interceptor.CacheErrorHandler;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class LenientCacheErrorHandlerTest {

    @Test
    void neverPropagatesCacheFailures() {
        CacheErrorHandler handler = new LenientCacheErrorHandler();
        Cache cache = new ConcurrentMapCache("tours");
        RuntimeException boom = new IllegalStateException("redis down");
        assertDoesNotThrow(() -> {
            // gọi nhiều lần để cả nhánh "đã log gần đây" cũng được chạy
            for (int i = 0; i < 3; i++) {
                handler.handleCacheGetError(boom, cache, "k");
                handler.handleCachePutError(boom, cache, "k", "v");
                handler.handleCacheEvictError(boom, cache, "k");
                handler.handleCacheClearError(boom, cache);
            }
        });
    }
}
