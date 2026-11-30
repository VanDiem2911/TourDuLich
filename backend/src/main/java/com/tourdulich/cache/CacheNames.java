package com.tourdulich.cache;

import java.util.List;

/** Tên các cache dữ liệu công khai (trang chủ, danh sách và chi tiết tour). */
public final class CacheNames {

    public static final String CATEGORIES = "categories";
    public static final String DESTINATIONS = "destinations";
    public static final String FEATURED = "featured";
    public static final String TOURS = "tours";
    public static final String TOUR_DETAIL = "tour-detail";

    /** Tất cả cache trên: dữ liệu tour, danh mục và số chỗ trống liên quan với nhau nên khi đổi thì xóa cả nhóm. */
    public static final List<String> ALL = List.of(CATEGORIES, DESTINATIONS, FEATURED, TOURS, TOUR_DETAIL);

    private CacheNames() {
    }
}
