package com.tourdulich.cache;

import com.tourdulich.ai.TourChangedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PublicCacheEvictorTest {

    private static ConcurrentMapCacheManager filledManager() {
        ConcurrentMapCacheManager manager = new ConcurrentMapCacheManager(CacheNames.ALL.toArray(String[]::new));
        CacheNames.ALL.forEach(name -> manager.getCache(name).put("k", "v"));
        return manager;
    }

    private static void assertAllEmpty(CacheManager manager) {
        CacheNames.ALL.forEach(name -> assertNull(manager.getCache(name).get("k"), name));
    }

    @Test
    void tourChangeClearsEveryPublicCache() {
        ConcurrentMapCacheManager manager = filledManager();
        new PublicCacheEvictor(manager).onTourChanged(new TourChangedEvent(1L));
        assertAllEmpty(manager);
    }

    @Test
    void catalogChangeClearsEveryPublicCache() {
        ConcurrentMapCacheManager manager = filledManager();
        new PublicCacheEvictor(manager).onCatalogChanged(new CatalogChangedEvent());
        assertAllEmpty(manager);
    }

    @Test
    void startupClearsLeftoversFromAPreviousRun() {
        ConcurrentMapCacheManager manager = filledManager();
        new PublicCacheEvictor(manager).onStartup();
        assertAllEmpty(manager);
    }

    @Test
    void aBrokenCacheDoesNotStopTheOthersAndNeverThrows() {
        ConcurrentMapCacheManager real = filledManager();
        Cache broken = mock(Cache.class);
        doThrow(new IllegalStateException("redis down")).when(broken).clear();
        CacheManager manager = mock(CacheManager.class);
        when(manager.getCache(CacheNames.CATEGORIES)).thenReturn(broken);
        for (String name : CacheNames.ALL) {
            if (!name.equals(CacheNames.CATEGORIES)) {
                when(manager.getCache(name)).thenReturn(real.getCache(name));
            }
        }

        assertDoesNotThrow(() -> new PublicCacheEvictor(manager).onCatalogChanged(new CatalogChangedEvent()));

        verify(broken).clear();
        assertNull(real.getCache(CacheNames.TOURS).get("k"));
        assertNull(real.getCache(CacheNames.TOUR_DETAIL).get("k"));
    }

    @Test
    void unknownCacheNameIsSkipped() {
        CacheManager manager = mock(CacheManager.class); // getCache -> null cho mọi tên
        assertDoesNotThrow(() -> new PublicCacheEvictor(manager).onStartup());
    }
}
