package com.tourdulich.repository;

import com.tourdulich.entity.CartItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    /** Giỏ của người dùng kèm thông tin tour, theo thứ tự thêm vào. */
    @EntityGraph(attributePaths = "tour")
    List<CartItem> findByUserIdOrderByCreatedAtAscIdAsc(Long userId);

    Optional<CartItem> findByUserIdAndTourId(Long userId, Long tourId);

    @Modifying
    @Query("delete from CartItem c where c.user.id = :userId and c.tour.id = :tourId")
    int deleteOne(@Param("userId") Long userId, @Param("tourId") Long tourId);

    @Modifying
    @Query("delete from CartItem c where c.user.id = :userId")
    int deleteAllOfUser(@Param("userId") Long userId);

    @Modifying
    @Query("delete from CartItem c where c.user.id = :userId and c.tour.id in :tourIds")
    int deleteTours(@Param("userId") Long userId, @Param("tourIds") java.util.Collection<Long> tourIds);
}
