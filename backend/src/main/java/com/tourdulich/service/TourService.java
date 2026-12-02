package com.tourdulich.service;

import com.tourdulich.cache.CacheNames;
import com.tourdulich.dto.common.PageResponse;
import com.tourdulich.dto.tour.CategoryResponse;
import com.tourdulich.dto.tour.DestinationResponse;
import com.tourdulich.dto.tour.TourDetail;
import com.tourdulich.dto.tour.TourSummary;
import com.tourdulich.entity.Category;
import com.tourdulich.entity.Tour;
import com.tourdulich.entity.enums.CategoryStatus;
import com.tourdulich.entity.enums.TourRegion;
import com.tourdulich.entity.enums.TourStatus;
import com.tourdulich.exception.ApiException;
import com.tourdulich.repository.CategoryRepository;
import com.tourdulich.repository.TourRepository;
import com.tourdulich.util.Pages;
import com.tourdulich.util.Texts;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Xem danh sách / chi tiết tour và danh mục phía công khai (chỉ dữ liệu ACTIVE). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TourService {

    public static final String TOUR_NOT_FOUND = "Tour du lịch không tồn tại hoặc đã ngừng mở bán!";

    /** Số tour nổi bật tối đa một lần lấy. */
    private static final int FEATURED_MAX = 24;

    private final TourRepository tourRepository;
    private final CategoryRepository categoryRepository;

    // Các hàm công khai dưới đây được cache Redis (xem com.tourdulich.cache). Dữ liệu đổi thì PublicCacheEvictor xóa cache.

    @Cacheable(cacheNames = CacheNames.CATEGORIES, key = "#region == null ? 'ALL' : #region.name()")
    public List<CategoryResponse> listCategories(TourRegion region) {
        Map<Long, Long> counts = new HashMap<>();
        List<Object[]> rows = region == null
                ? tourRepository.countActiveGroupedByCategory()
                : tourRepository.countActiveGroupedByCategoryAndRegion(region);
        for (Object[] row : rows) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return categoryRepository.findByStatusOrderByNameAsc(CategoryStatus.ACTIVE).stream()
                .map(c -> new CategoryResponse(c.getId(), c.getName(), c.getDescription(),
                        counts.getOrDefault(c.getId(), 0L)))
                .toList();
    }

    /**
     * Chỉ cache khi không tìm theo từ khóa (từ khóa là văn bản tự do nên số khóa cache không giới hạn), và không cache
     * kết quả rỗng (bộ lọc vô nghĩa, tránh bị lấp đầy Redis bằng các URL ngẫu nhiên).
     */
    @Cacheable(cacheNames = CacheNames.TOURS,
            key = "T(com.tourdulich.service.TourService).searchKey(#page, #size, #categoryId, #destination, #region,"
                    + " #minPrice, #maxPrice, #departureFrom, #departureTo, #sort)",
            condition = "#keyword == null || #keyword.isBlank()",
            unless = "#result.totalElements() == 0")
    public PageResponse<TourSummary> search(int page, int size, String keyword, Long categoryId, String destination,
                                            TourRegion region, BigDecimal minPrice, BigDecimal maxPrice,
                                            LocalDate departureFrom, LocalDate departureTo, String sort) {
        Specification<Tour> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("status"), TourStatus.ACTIVE));
            if (categoryId != null) {
                ps.add(cb.equal(root.get("category").get("id"), categoryId));
            }
            if (region != null) {
                ps.add(cb.equal(root.get("region"), region));
            }
            if (destination != null && !destination.isBlank()) {
                ps.add(cb.equal(cb.lower(root.get("destination")), destination.trim().toLowerCase()));
            }
            if (minPrice != null) {
                ps.add(cb.greaterThanOrEqualTo(root.get("adultPrice"), minPrice));
            }
            if (maxPrice != null) {
                ps.add(cb.lessThanOrEqualTo(root.get("adultPrice"), maxPrice));
            }
            if (departureFrom != null) {
                ps.add(cb.greaterThanOrEqualTo(root.get("departureDate"), departureFrom.atStartOfDay()));
            }
            if (departureTo != null) {
                ps.add(cb.lessThan(root.get("departureDate"), departureTo.plusDays(1).atStartOfDay()));
            }
            addKeyword(ps, root, cb, keyword);
            return cb.and(ps.toArray(new Predicate[0]));
        };
        Pageable pageable = Pages.of(page, size, toSort(sort));
        Page<Tour> result = tourRepository.findAll(spec, pageable);
        return PageResponse.of(result, result.getContent().stream().map(TourMapper::toSummary).toList());
    }

    /** Tìm theo tên, điểm đến, mã tour. Ký tự đặc biệt của LIKE được thoát; tham số luôn được bind (không nối chuỗi SQL). */
    static void addKeyword(List<Predicate> ps, jakarta.persistence.criteria.Root<Tour> root,
                           jakarta.persistence.criteria.CriteriaBuilder cb, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return;
        }
        String pattern = Texts.likePattern(keyword);
        ps.add(cb.or(
                cb.like(cb.lower(root.get("name")), pattern, '\\'),
                cb.like(cb.lower(root.get("destination")), pattern, '\\'),
                cb.like(cb.lower(root.get("tourCode")), pattern, '\\')));
    }

    /**
     * Khóa cache của {@link #search}. Chuẩn hóa tham số đúng như search() xử lý (page/size bị chặn biên, sort lạ về "newest",
     * điểm đến không phân biệt hoa thường) để các URL cho cùng kết quả dùng chung một khóa. Điểm đến là văn bản tự do nên
     * được mã hóa URL: không cho phép dựng chuỗi khiến hai bộ tham số khác nhau trùng khóa (đầu độc cache).
     * Phải public vì được gọi từ SpEL của @Cacheable.
     */
    public static String searchKey(int page, int size, Long categoryId, String destination, TourRegion region,
                                   BigDecimal minPrice, BigDecimal maxPrice, LocalDate departureFrom,
                                   LocalDate departureTo, String sort) {
        String dest = destination == null || destination.isBlank() ? ""
                : URLEncoder.encode(destination.trim().toLowerCase(), StandardCharsets.UTF_8);
        return "p=" + Math.max(page, 1)
                + "&s=" + Math.min(Math.max(size, 1), Pages.MAX_SIZE)
                + "&c=" + (categoryId == null ? "" : categoryId)
                + "&r=" + (region == null ? "" : region.name())
                + "&d=" + dest
                + "&min=" + (minPrice == null ? "" : minPrice.stripTrailingZeros().toPlainString())
                + "&max=" + (maxPrice == null ? "" : maxPrice.stripTrailingZeros().toPlainString())
                + "&from=" + (departureFrom == null ? "" : departureFrom)
                + "&to=" + (departureTo == null ? "" : departureTo)
                + "&o=" + sortName(sort);
    }

    /** Tên sắp xếp hợp lệ; giá trị lạ hoặc thiếu thì là "newest". */
    static String sortName(String sort) {
        return switch (sort == null ? "" : sort) {
            case "priceAsc", "priceDesc", "departureAsc" -> sort;
            default -> "newest";
        };
    }

    private static Sort toSort(String sort) {
        return switch (sortName(sort)) {
            case "priceAsc" -> Sort.by(Sort.Order.asc("adultPrice"), Sort.Order.desc("id"));
            case "priceDesc" -> Sort.by(Sort.Order.desc("adultPrice"), Sort.Order.desc("id"));
            case "departureAsc" -> Sort.by(Sort.Order.asc("departureDate"), Sort.Order.asc("id"));
            default -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        };
    }

    /** Số tour nổi bật thực sự được lấy; cũng là khóa cache để limit=0 và limit=1 không tạo hai bản. */
    public static int featuredLimit(int limit) {
        return Math.min(Math.max(limit, 1), FEATURED_MAX);
    }

    @Cacheable(cacheNames = CacheNames.FEATURED, key = "T(com.tourdulich.service.TourService).featuredLimit(#limit)")
    public List<TourSummary> featured(int limit) {
        int n = featuredLimit(limit);
        return tourRepository.findFeatured(LocalDateTime.now(), PageRequest.of(0, n)).stream()
                .map(TourMapper::toSummary).toList();
    }

    @Cacheable(cacheNames = CacheNames.DESTINATIONS, key = "'ALL'")
    public List<DestinationResponse> destinations() {
        Map<String, DestinationAcc> acc = new LinkedHashMap<>();
        for (TourRepository.DestinationImage row : tourRepository.findActiveDestinationImages()) {
            DestinationAcc a = acc.computeIfAbsent(row.getDestination().trim(), k -> new DestinationAcc());
            a.count++;
            String imageUrl = row.getImageUrl();
            if (a.imageUrl == null && imageUrl != null && !imageUrl.isBlank()) {
                a.imageUrl = imageUrl;
            }
        }
        return acc.entrySet().stream()
                .map(e -> new DestinationResponse(e.getKey(), e.getValue().count, e.getValue().imageUrl))
                .sorted(Comparator.comparingLong(DestinationResponse::tourCount).reversed()
                        .thenComparing(DestinationResponse::destination))
                .toList();
    }

    private static final class DestinationAcc {
        long count;
        String imageUrl;
    }

    @Cacheable(cacheNames = CacheNames.TOUR_DETAIL, key = "#id")
    public TourDetail detail(Long id) {
        Tour tour = tourRepository.findWithCategoryById(id)
                .filter(t -> t.getStatus() == TourStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound(TOUR_NOT_FOUND));
        return toDetailWithRelated(tour);
    }

    /** Dùng chung cho cả trang admin (không cần ACTIVE). */
    public TourDetail toDetailWithRelated(Tour tour) {
        Category category = tour.getCategory();
        List<TourSummary> related = tourRepository
                .findRelated(category.getId(), tour.getId(), PageRequest.of(0, 3)).stream()
                .map(TourMapper::toSummary).toList();
        return TourMapper.toDetail(tour, related);
    }
}
