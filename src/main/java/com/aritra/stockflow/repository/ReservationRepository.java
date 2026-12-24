package com.aritra.stockflow.repository;

import com.aritra.stockflow.entity.Reservation;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    Optional<Reservation> findByCustomerIdAndProductId(Long customerId, Long productId);

    @EntityGraph(attributePaths = "product")
    List<Reservation> findByCustomerIdOrderByIdAsc(Long customerId);

    @Query("select r.product.id from Reservation r where r.customer.id = :customerId")
    List<Long> findProductIdsByCustomerId(@Param("customerId") Long customerId);

    @Query("select distinct r.product.id from Reservation r where r.expiresAt <= :now")
    List<Long> findProductIdsWithHoldsExpiredBy(@Param("now") Instant now);

    List<Reservation> findByProductIdInAndExpiresAtLessThanEqual(Collection<Long> productIds, Instant now);

    /** Units on hold per product, across all customers. Products without holds are not listed. */
    @Query("select new com.aritra.stockflow.repository.HeldQuantity(r.product.id, sum(r.quantity)) "
            + "from Reservation r group by r.product.id")
    List<HeldQuantity> sumQuantityByProduct();

    @Query("select coalesce(sum(r.quantity), 0L) from Reservation r where r.product.id = :productId")
    long sumQuantityByProductId(@Param("productId") Long productId);

    boolean existsByProductId(Long productId);
}
