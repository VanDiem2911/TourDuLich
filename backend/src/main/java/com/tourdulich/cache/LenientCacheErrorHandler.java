package com.tourdulich.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Cache hỏng (Redis chết, mạng chập chờn, dữ liệu cũ sai định dạng) KHÔNG được làm hỏng request: coi như cache miss
 * và đọc thẳng CSDL. Chỉ ghi log cảnh báo, tối đa một lần mỗi 30 giây để khi Redis chết log không bị ngập.
 */
@Slf4j
public class LenientCacheErrorHandler implements CacheErrorHandler {

    private static final long LOG_INTERVAL_MS = 30_000;

    private final AtomicLong lastLoggedAt = new AtomicLong(Long.MIN_VALUE);

    @Override
    public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
        report("đọc", cache, e);
    }

    @Override
    public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
        report("ghi", cache, e);
    }

    @Override
    public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
        report("xóa", cache, e);
    }

    @Override
    public void handleCacheClearError(RuntimeException e, Cache cache) {
        report("làm sạch", cache, e);
    }

    private void report(String action, Cache cache, RuntimeException e) {
        long now = System.currentTimeMillis();
        long last = lastLoggedAt.get();
        if ((last == Long.MIN_VALUE || now - last >= LOG_INTERVAL_MS) && lastLoggedAt.compareAndSet(last, now)) {
            log.warn("Lỗi {} cache '{}', bỏ qua cache và đọc thẳng CSDL: {}", action, cache.getName(), e.toString());
        }
    }
}
