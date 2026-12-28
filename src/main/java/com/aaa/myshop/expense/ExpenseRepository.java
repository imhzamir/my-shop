package com.aaa.myshop.expense;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {
    Page<Expense> findAllByOrderByExpenseDateDescIdDesc(Pageable page);
}
