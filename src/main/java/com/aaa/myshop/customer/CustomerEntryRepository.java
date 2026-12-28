package com.aaa.myshop.customer;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerEntryRepository extends JpaRepository<CustomerEntry, Long> {
}
