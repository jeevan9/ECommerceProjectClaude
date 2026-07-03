package com.ecommerce.paymentservice.repository;

import com.ecommerce.paymentservice.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {
    boolean existsByOrderId(String orderId);
    Optional<Payment> findByOrderId(String orderId);
    boolean existsByIdempotencyKey(String idempotencyKey);
}
