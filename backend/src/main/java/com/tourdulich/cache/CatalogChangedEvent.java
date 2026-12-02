package com.tourdulich.cache;

/**
 * Phát ra (trong transaction) khi dữ liệu mà trang công khai đang hiển thị đã đổi: số chỗ trống sau khi đặt/hủy tour,
 * thêm/sửa/xóa danh mục. Cache Redis được xóa SAU KHI transaction commit, nên request đọc kế tiếp không nạp lại dữ liệu cũ.
 * (Thay đổi chính tour thì dùng {@link com.tourdulich.ai.TourChangedEvent}, cũng được lắng nghe ở đây.)
 */
public record CatalogChangedEvent() {
}
