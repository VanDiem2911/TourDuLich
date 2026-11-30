package com.tourdulich.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/**
 * Một dòng trong giỏ hàng của một tài khoản: chỉ giữ tour + số vé.
 * Giá, tên tour, số chỗ còn trống luôn đọc lại từ bảng tours nên không tin dữ liệu cũ.
 */
@Getter
@Setter
@Entity
@Table(name = "cart_items",
        uniqueConstraints = @UniqueConstraint(name = "uk_cart_user_tour", columnNames = {"user_id", "tour_id"}))
public class CartItem extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tour_id", nullable = false)
    private Tour tour;

    @Column(name = "adult_quantity", nullable = false)
    private int adultQuantity;

    @Column(name = "child_quantity", nullable = false)
    private int childQuantity;
}
