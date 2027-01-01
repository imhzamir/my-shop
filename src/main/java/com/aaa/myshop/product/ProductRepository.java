package com.aaa.myshop.product;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.*;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /** Blank filters match everything. */
    @Query("""
            select p from Product p join fetch p.category c
            where (:categoryId is null or c.id = :categoryId) and (:type = '' or p.productType = :type)
              and (:supplierId is null or p.supplierId = :supplierId) and (:size = '' or p.size = :size)
              and (:color = '' or p.color = :color) and (:brand = '' or p.brand = :brand)
              and (:origin is null or p.origin = :origin)
            order by p.active desc, p.design, p.brand, p.color, p.id""")
    List<Product> filter(Long categoryId, String type, Long supplierId, String size, String color, String brand, Origin origin);

    record TypeOption(Long categoryId, String name) {
    }

    /** Every type with the category it is used in. */
    @Query("""
            select distinct new com.aaa.myshop.product.ProductRepository$TypeOption(p.category.id, p.productType) from Product p
            where p.productType is not null order by p.productType, p.category.id""")
    List<TypeOption> types();

    /** How other products of the category already write this type. */
    @Query("""
            select p.productType from Product p
            where p.category.id = :categoryId and p.id <> :exceptId and lower(p.productType) = lower(:type) order by p.id""")
    List<String> spellings(Long categoryId, String type, Long exceptId, Limit limit);

    @Query("select distinct p.size from Product p where p.size is not null order by p.size")
    List<String> sizes();

    @Query("select distinct p.color from Product p where p.color is not null order by p.color")
    List<String> colors();

    @Query("select distinct p.brand from Product p where p.brand is not null order by p.brand")
    List<String> brands();

    List<Product> findByCategoryIdOrderById(Long categoryId);

    @Query("select p from Product p join fetch p.category where p.active = true order by p.name, p.id")
    List<Product> findActive();

    @Query("select p from Product p join fetch p.category where p.active = true and p.code in :codes")
    List<Product> findActiveByCodes(Collection<String> codes);

    /** word must be in lower case. */
    @Query("""
            select p from Product p join fetch p.category
            where p.active = true and locate(:word, lower(concat(p.name, ' ', coalesce(p.productType, ''), ' ', p.code))) > 0 order by p.name, p.id""")
    List<Product> findActiveContaining(String word);

    @Query("select p from Product p join fetch p.category where p.code = :code")
    Optional<Product> findByCode(String code);

    boolean existsByCategoryId(Long categoryId);

    // Locks are taken in id order so two sales with the same products cannot deadlock.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.code in :codes order by p.id")
    List<Product> lockByCodes(Collection<String> codes);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id in :ids order by p.id")
    List<Product> lockByIds(Collection<Long> ids);
}
