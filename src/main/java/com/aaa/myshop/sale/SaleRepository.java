package com.aaa.myshop.sale;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

public interface SaleRepository extends JpaRepository<Sale, Long> {
    Page<Sale> findAllByOrderByIdDesc(Pageable page);

    Page<Sale> findByChannelOrderByIdDesc(Channel channel, Pageable page);

    @Query("select distinct s from Sale s left join fetch s.items i left join fetch i.product where s.status in (NEW, PACKED, SENT, DELIVERED) and not s.voided order by s.id")
    List<Sale> findOpenOrders();

    @Query("select p from Sale p left join fetch p.items i left join fetch i.product left join fetch p.customer where p.id = :id")
    Optional<Sale> findWithItems(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Sale p where p.id = :id")
    Optional<Sale> lockById(Long id);
}
