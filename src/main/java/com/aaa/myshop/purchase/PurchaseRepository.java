package com.aaa.myshop.purchase;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

public interface PurchaseRepository extends JpaRepository<Purchase, Long> {
    Page<Purchase> findAllByOrderByIdDesc(Pageable page);

    @Query("select p from Purchase p left join fetch p.items i left join fetch i.product left join fetch i.batch where p.id = :id")
    Optional<Purchase> findWithItems(Long id);

    /** Product id and buying price of the latest purchase of each product. */
    @Query("""
            select i.product.id, i.unitCost from PurchaseItem i where i.id in
              (select max(j.id) from PurchaseItem j where j.purchase.voided = false group by j.product.id)""")
    List<Object[]> latestPrices();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Purchase p where p.id = :id")
    Optional<Purchase> lockById(Long id);
}
