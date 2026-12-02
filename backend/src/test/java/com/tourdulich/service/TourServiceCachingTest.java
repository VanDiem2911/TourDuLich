package com.tourdulich.service;

import com.tourdulich.cache.CacheNames;
import com.tourdulich.cache.CachingConfig;
import com.tourdulich.cache.PublicCacheEvictor;
import com.tourdulich.dto.tour.TourDetail;
import com.tourdulich.entity.Category;
import com.tourdulich.entity.Tour;
import com.tourdulich.entity.enums.TourRegion;
import com.tourdulich.exception.ApiException;
import com.tourdulich.repository.CategoryRepository;
import com.tourdulich.repository.TourRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiểm tra @Cacheable thật trên TourService (qua proxy Spring, dùng cache trong bộ nhớ thay Redis): biểu thức SpEL của khóa
 * chỉ sai khi chạy nên cần test; đồng thời khẳng định cái gì được và không được cache.
 */
class TourServiceCachingTest {

    @Configuration
    @Import(CachingConfig.class)
    static class Ctx {
        @Bean
        TourRepository tourRepository() {
            return mock(TourRepository.class);
        }

        @Bean
        CategoryRepository categoryRepository() {
            return mock(CategoryRepository.class);
        }

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager(CacheNames.ALL.toArray(String[]::new));
        }

        @Bean
        TourService tourService(TourRepository tours, CategoryRepository categories) {
            return new TourService(tours, categories);
        }

        @Bean
        PublicCacheEvictor evictor(CacheManager cacheManager) {
            return new PublicCacheEvictor(cacheManager);
        }
    }

    private AnnotationConfigApplicationContext context;
    private TourService service;
    private TourRepository tours;
    private CategoryRepository categories;
    private PublicCacheEvictor evictor;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext(Ctx.class);
        service = context.getBean(TourService.class);
        tours = context.getBean(TourRepository.class);
        categories = context.getBean(CategoryRepository.class);
        evictor = context.getBean(PublicCacheEvictor.class);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private static Tour tour(long id) {
        Category c = new Category();
        c.setId(7L);
        c.setName("Biển đảo");
        Tour t = new Tour();
        t.setId(id);
        t.setCategory(c);
        t.setTourCode("T-" + id);
        t.setName("Tour " + id);
        t.setDestination("Phú Quốc");
        t.setDepartureDate(LocalDateTime.of(2026, 12, 1, 7, 0));
        t.setAdultPrice(new BigDecimal("1000000"));
        t.setTotalSeats(30);
        t.setAvailableSeats(12);
        t.setRegion(TourRegion.DOMESTIC);
        return t;
    }

    @SuppressWarnings("unchecked")
    private void searchReturns(List<Tour> found) {
        when(tours.findAll(ArgumentMatchers.<Specification<Tour>>any(), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(found, inv.getArgument(1), found.size()));
    }

    @SuppressWarnings("unchecked")
    private void verifySearchQueries(int times) {
        verify(tours, times(times)).findAll(ArgumentMatchers.<Specification<Tour>>any(), any(Pageable.class));
    }

    private Object search(int page, int size, String keyword, String destination, String sort) {
        return service.search(page, size, keyword, null, destination, null, null, null, null, null, sort);
    }

    @Test
    void detailIsCachedPerTourAndReflectsTheDatabaseAfterEviction() {
        when(tours.findWithCategoryById(1L)).thenReturn(Optional.of(tour(1)));
        when(tours.findWithCategoryById(2L)).thenReturn(Optional.of(tour(2)));

        TourDetail first = service.detail(1L);
        assertEquals(first, service.detail(1L));
        assertEquals(2L, service.detail(2L).id());
        verify(tours, times(1)).findWithCategoryById(1L);
        verify(tours, times(1)).findWithCategoryById(2L);

        evictor.onCatalogChanged(new com.tourdulich.cache.CatalogChangedEvent());
        service.detail(1L);
        verify(tours, times(2)).findWithCategoryById(1L);
    }

    @Test
    void missingTourIsNotCachedSoItAppearsAsSoonAsItExists() {
        when(tours.findWithCategoryById(anyLong())).thenReturn(Optional.empty());
        assertThrows(ApiException.class, () -> service.detail(9L));
        assertThrows(ApiException.class, () -> service.detail(9L));
        verify(tours, times(2)).findWithCategoryById(9L);

        when(tours.findWithCategoryById(9L)).thenReturn(Optional.of(tour(9)));
        assertEquals(9L, service.detail(9L).id());
    }

    @Test
    void searchWithoutKeywordIsCachedAndEquivalentRequestsShareOneEntry() {
        searchReturns(List.of(tour(1)));

        search(1, 9, null, null, "newest");
        search(1, 9, "  ", null, "newest");       // từ khóa trắng = không có từ khóa
        search(0, 9, "", null, "khong-ton-tai");   // page < 1 -> 1, sort lạ -> newest
        verifySearchQueries(1);

        search(2, 9, null, null, "newest");        // trang khác -> khóa khác
        verifySearchQueries(2);
    }

    @Test
    void sizesAboveTheLimitShareTheClampedEntry() {
        searchReturns(List.of(tour(1)));
        search(1, 1000, null, null, "newest");
        search(1, 100, null, null, "newest");
        verifySearchQueries(1);
    }

    @Test
    void keywordSearchesAreNeverCached() {
        searchReturns(List.of(tour(1)));
        search(1, 9, "phú quốc", null, "newest");
        search(1, 9, "phú quốc", null, "newest");
        verifySearchQueries(2);
    }

    @Test
    void emptyResultsAreNotCached() {
        searchReturns(List.of());
        search(1, 9, null, "diem-den-ngau-nhien", "newest");
        search(1, 9, null, "diem-den-ngau-nhien", "newest");
        verifySearchQueries(2);
    }

    @Test
    void destinationFilterIsCaseInsensitiveInTheKey() {
        searchReturns(List.of(tour(1)));
        search(1, 9, null, "Phú Quốc", "newest");
        search(1, 9, null, " phú quốc ", "newest");
        verifySearchQueries(1);
    }

    @Test
    void featuredIsCachedAndLimitIsClamped() {
        when(tours.findFeatured(any(LocalDateTime.class), any(Pageable.class))).thenReturn(List.of(tour(1)));
        service.featured(0);
        service.featured(1);                       // 0 và 1 cùng quy về 1
        verify(tours, times(1)).findFeatured(any(LocalDateTime.class), any(Pageable.class));

        service.featured(6);
        service.featured(500);
        service.featured(24);                      // 500 và 24 cùng quy về 24
        verify(tours, times(3)).findFeatured(any(LocalDateTime.class), any(Pageable.class));
    }

    @Test
    void categoriesAreCachedPerRegion() {
        Category c = new Category();
        c.setId(7L);
        c.setName("Biển đảo");
        when(categories.findByStatusOrderByNameAsc(any())).thenReturn(List.of(c));

        service.listCategories(null);
        service.listCategories(null);
        service.listCategories(TourRegion.DOMESTIC);
        service.listCategories(TourRegion.DOMESTIC);
        service.listCategories(TourRegion.INTERNATIONAL);
        verify(categories, times(3)).findByStatusOrderByNameAsc(any());
    }

    @Test
    void destinationsAreCached() {
        TourRepository.DestinationImage row = new TourRepository.DestinationImage() {
            @Override
            public String getDestination() {
                return "Phú Quốc";
            }

            @Override
            public String getImageUrl() {
                return "https://example.com/phu-quoc.jpg";
            }
        };
        when(tours.findActiveDestinationImages()).thenReturn(List.of(row));
        service.destinations();
        service.destinations();
        verify(tours, times(1)).findActiveDestinationImages();

        evictor.onCatalogChanged(new com.tourdulich.cache.CatalogChangedEvent());
        service.destinations();
        verify(tours, times(2)).findActiveDestinationImages();
    }
}
