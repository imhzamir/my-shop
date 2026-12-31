package com.aaa.myshop.stock;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface BatchRepository extends JpaRepository<Batch, Long> {
    /** What is left of a product, oldest first: the order in which it is sold. */
    @Query("select b from Batch b join fetch b.product where b.product.id = :productId and b.stockQty > 0 order by b.receivedDate, b.batchNo")
    List<Batch> findOpen(Long productId);

    @Query("""
            select b from Batch b join fetch b.product p where p.active = true and b.stockQty > 0
            order by p.name, p.id, b.receivedDate, b.batchNo""")
    List<Batch> findAllOpen();

    @Query("select b from Batch b join fetch b.product p where p.id in :productIds and b.stockQty > 0 order by p.id, b.receivedDate, b.batchNo")
    List<Batch> findOpenOf(Collection<Long> productIds);

    @Query("select b from Batch b join fetch b.product p where p.code = :productCode and b.batchNo = :batchNo and b.voided = false")
    Optional<Batch> find(String productCode, int batchNo);

    Optional<Batch> findFirstByProductIdAndVoidedFalseOrderByBatchNoDesc(Long productId);

    @Query("select b.product.id from Batch b where b.id = :id")
    Optional<Long> productId(Long id);

    /** Whether a bill that was not cancelled has goods from this batch. */
    @Query("select count(u) > 0 from SaleItemBatch u where u.batch.id = :id and u.item.sale.voided = false")
    boolean isSold(Long id);
}
