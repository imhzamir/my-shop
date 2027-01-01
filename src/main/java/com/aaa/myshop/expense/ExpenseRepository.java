package com.aaa.myshop.expense;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {
    Page<Expense> findAllByOrderByExpenseDateDescIdDesc(Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Expense e where e.id = :id")
    Optional<Expense> lockById(Long id);
}
