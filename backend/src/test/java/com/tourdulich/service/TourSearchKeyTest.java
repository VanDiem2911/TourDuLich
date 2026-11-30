package com.tourdulich.service;

import com.tourdulich.entity.enums.TourRegion;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class TourSearchKeyTest {

    private static String key(String destination, TourRegion region, BigDecimal min, BigDecimal max, String sort) {
        return TourService.searchKey(1, 9, null, destination, region, min, max, null, null, sort);
    }

    @Test
    void numericallyEqualPricesGiveTheSameKey() {
        assertEquals(key(null, null, new BigDecimal("1000000"), null, null),
                key(null, null, new BigDecimal("1000000.00"), null, null));
    }

    @Test
    void differentFiltersGiveDifferentKeys() {
        String base = key(null, null, null, null, "newest");
        assertNotEquals(base, key("Đà Nẵng", null, null, null, "newest"));
        assertNotEquals(base, key(null, TourRegion.DOMESTIC, null, null, "newest"));
        assertNotEquals(base, key(null, null, BigDecimal.ONE, null, "newest"));
        assertNotEquals(base, key(null, null, null, BigDecimal.ONE, "newest"));
        assertNotEquals(base, key(null, null, null, null, "priceAsc"));
        assertNotEquals(TourService.searchKey(1, 9, 1L, null, null, null, null, null, null, null),
                TourService.searchKey(1, 9, 2L, null, null, null, null, null, null, null));
        assertNotEquals(TourService.searchKey(1, 9, null, null, null, null, null, LocalDate.of(2026, 12, 1), null, null),
                TourService.searchKey(1, 9, null, null, null, null, null, null, LocalDate.of(2026, 12, 1), null));
    }

    @Test
    void minAndMaxCannotBeSwapped() {
        assertNotEquals(key(null, null, BigDecimal.ONE, BigDecimal.TEN, null),
                key(null, null, BigDecimal.TEN, BigDecimal.ONE, null));
    }

    /** Điểm đến là văn bản tự do: không được dựng chuỗi để trùng khóa với một bộ lọc khác (đầu độc cache). */
    @Test
    void craftedDestinationCannotCollideWithAnotherFilter() {
        String legit = key(null, TourRegion.INTERNATIONAL, null, null, "newest");
        String[] attacks = {
                "&r=INTERNATIONAL", "x&r=INTERNATIONAL&d=", "&min=&max=&from=&to=&o=newest&r=INTERNATIONAL", "|", "&", "="
        };
        for (String attack : attacks) {
            assertNotEquals(legit, key(attack, null, null, null, "newest"), attack);
            assertNotEquals(key(null, null, null, null, "newest"), key(attack, null, null, null, "newest"), attack);
        }
        // '&' và '=' của điểm đến được mã hóa, không lọt vào khóa ở dạng thô
        assertFalse(key("a&b=c", null, null, null, "newest").contains("a&b=c"));
    }

    @Test
    void unknownSortFallsBackToNewest() {
        assertEquals("newest", TourService.sortName(null));
        assertEquals("newest", TourService.sortName("drop table"));
        assertEquals("priceDesc", TourService.sortName("priceDesc"));
    }
}
