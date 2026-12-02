package com.tourdulich.service;

import com.tourdulich.dto.cart.CartItemResponse;
import com.tourdulich.dto.cart.CartResponse;
import com.tourdulich.entity.CartItem;
import com.tourdulich.entity.Tour;
import com.tourdulich.entity.enums.TourStatus;
import com.tourdulich.exception.ApiException;
import com.tourdulich.repository.CartItemRepository;
import com.tourdulich.repository.TourRepository;
import com.tourdulich.repository.UserRepository;
import com.tourdulich.util.Money;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Giỏ tour lưu trong CSDL theo tài khoản (bảng cart_items): phải đăng nhập mới thêm được, đăng nhập lại
 * (kể cả máy khác) vẫn thấy giỏ. Mỗi dòng chỉ giữ tour + số vé; tên, giá, số chỗ luôn đọc lại từ bảng tours
 * nên không tin dữ liệu từ client.
 */
@Service
@RequiredArgsConstructor
public class CartService {

    static final String ERR_OVER_SEATS = "Số lượng vé yêu cầu vượt quá số chỗ còn trống của tour!";

    /** Số vé của một tour trong giỏ (dùng khi tạo đơn). */
    public record CartLine(int adult, int child) {
        public int total() {
            return adult + child;
        }
    }

    private final CartItemRepository cartItemRepository;
    private final TourRepository tourRepository;
    private final UserRepository userRepository;

    @Transactional
    public CartResponse get(Long userId) {
        return build(userId);
    }

    /** Thêm tour vào giỏ; tour đã có thì cộng dồn số vé. */
    @Transactional
    public CartResponse add(Long userId, Long tourId, int adult, int child) {
        Tour tour = requireActiveTour(tourId);
        CartItem item = cartItemRepository.findByUserIdAndTourId(userId, tourId).orElse(null);
        int newAdult = adult + (item == null ? 0 : item.getAdultQuantity());
        int newChild = child + (item == null ? 0 : item.getChildQuantity());
        checkSeats(tour, newAdult, newChild);
        if (item == null) {
            item = new CartItem();
            item.setUser(userRepository.getReferenceById(userId));
            item.setTour(tour);
        }
        item.setAdultQuantity(newAdult);
        item.setChildQuantity(newChild);
        cartItemRepository.save(item);
        return build(userId);
    }

    /** Đổi số vé của một tour trong giỏ (thay hẳn, không cộng dồn). */
    @Transactional
    public CartResponse update(Long userId, Long tourId, int adult, int child) {
        Tour tour = requireActiveTour(tourId);
        CartItem item = cartItemRepository.findByUserIdAndTourId(userId, tourId)
                .orElseThrow(() -> ApiException.notFound("Tour này không có trong giỏ hàng"));
        checkSeats(tour, adult, child);
        item.setAdultQuantity(adult);
        item.setChildQuantity(child);
        cartItemRepository.save(item);
        return build(userId);
    }

    @Transactional
    public CartResponse remove(Long userId, Long tourId) {
        cartItemRepository.deleteOne(userId, tourId);
        return build(userId);
    }

    @Transactional
    public CartResponse clear(Long userId) {
        cartItemRepository.deleteAllOfUser(userId);
        return new CartResponse(List.of(), 0, 0);
    }

    /** Bỏ khỏi giỏ các tour vừa được đặt thành đơn (tour khách thêm sau đó vẫn giữ nguyên). */
    @Transactional
    public void removeTours(Long userId, java.util.Collection<Long> tourIds) {
        if (!tourIds.isEmpty()) {
            cartItemRepository.deleteTours(userId, tourIds);
        }
    }

    /** Các dòng trong giỏ (tourId -> số vé), dùng khi tạo đơn. */
    @Transactional(readOnly = true)
    public Map<Long, CartLine> lines(Long userId) {
        Map<Long, CartLine> out = new LinkedHashMap<>();
        for (CartItem c : cartItemRepository.findByUserIdOrderByCreatedAtAscIdAsc(userId)) {
            out.put(c.getTour().getId(), new CartLine(c.getAdultQuantity(), c.getChildQuantity()));
        }
        return out;
    }

    // ------------------------------------------------------------------

    private Tour requireActiveTour(Long tourId) {
        return tourRepository.findById(tourId)
                .filter(t -> t.getStatus() == TourStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound(TourService.TOUR_NOT_FOUND));
    }

    private static void checkSeats(Tour tour, int adult, int child) {
        if (adult < 1) {
            throw ApiException.badRequest("Số vé người lớn phải từ 1 trở lên");
        }
        if (child < 0) {
            throw ApiException.badRequest("Số vé trẻ em không được âm");
        }
        if ((long) adult + child > tour.getAvailableSeats()) {
            throw ApiException.badRequest(ERR_OVER_SEATS);
        }
    }

    /** Dựng giỏ từ CSDL với giá mới nhất; tour đã ngừng bán tự bị loại khỏi giỏ. */
    private CartResponse build(Long userId) {
        List<CartItemResponse> items = new ArrayList<>();
        long total = 0;
        for (CartItem c : cartItemRepository.findByUserIdOrderByCreatedAtAscIdAsc(userId)) {
            Tour t = c.getTour();
            if (t.getStatus() != TourStatus.ACTIVE) {
                cartItemRepository.delete(c);
                continue;
            }
            long adultPrice = Money.vnd(t.effectiveAdultPrice());
            long childPrice = Money.vnd(TourMapper.effectiveChildPrice(t));
            long subtotal = adultPrice * c.getAdultQuantity() + childPrice * c.getChildQuantity();
            total += subtotal;
            items.add(new CartItemResponse(t.getId(), t.getTourCode(), t.getName(), t.getImageUrl(),
                    t.getDepartureDate(), t.getDuration(), adultPrice, childPrice,
                    c.getAdultQuantity(), c.getChildQuantity(), subtotal, t.getAvailableSeats()));
        }
        return new CartResponse(items, items.size(), total);
    }
}
