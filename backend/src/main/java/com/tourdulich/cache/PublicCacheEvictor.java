package com.tourdulich.cache;

import com.tourdulich.ai.TourChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Xóa cache dữ liệu công khai khi dữ liệu gốc đổi. Ghi (admin sửa tour, đặt/hủy tour) hiếm hơn đọc rất nhiều nên xóa cả
 * nhóm cho đơn giản và luôn đúng: một tour đổi có thể làm đổi danh sách, số lượng theo danh mục, điểm đến và phần "tour liên quan".
 * Chạy sau khi commit; nếu Redis lỗi thì chỉ ghi log, dữ liệu cũ sẽ tự hết hạn theo TTL của từng cache.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PublicCacheEvictor {

    private final CacheManager cacheManager;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTourChanged(TourChangedEvent event) {
        evictAll();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCatalogChanged(CatalogChangedEvent event) {
        evictAll();
    }

    /** Khởi động lại thường đi kèm nạp lại/đổi CSDL; Redis có thể còn dữ liệu của lần chạy trước nên làm sạch từ đầu. */
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        evictAll();
    }

    void evictAll() {
        for (String name : CacheNames.ALL) {
            try {
                Cache cache = cacheManager.getCache(name);
                if (cache != null) {
                    cache.clear();
                }
            } catch (RuntimeException e) {
                log.warn("Không xóa được cache '{}' (dữ liệu cũ sẽ tự hết hạn): {}", name, e.getMessage());
            }
        }
    }
}
