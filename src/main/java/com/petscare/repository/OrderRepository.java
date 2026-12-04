package com.petscare.repository;

import com.petscare.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Integer> {
    List<Order> findAllByOrderByIdDesc();

    List<Order> findTop5ByOrderByIdDesc();

    Optional<Order> findByTransactionId(String transactionId);
}
