package com.aaa.myshop.stock;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.*;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {
    List<StockMovement> findByProductIdOrderByIdDesc(Long productId, Limit limit);

    /** How many pieces adjustments have taken out and not yet put back. */
    @Query("select coalesce(-sum(m.quantity), 0) from StockMovement m where m.product.id = :productId and m.type = com.aaa.myshop.stock.MovementType.ADJUSTMENT")
    BigDecimal missing(Long productId);

    @EntityGraph(attributePaths = "product")
    List<StockMovement> findByTypeOrderByIdDesc(MovementType type, Limit limit);
}
