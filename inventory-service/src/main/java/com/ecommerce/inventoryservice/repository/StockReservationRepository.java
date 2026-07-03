package com.ecommerce.inventoryservice.repository;

import com.ecommerce.inventoryservice.domain.StockReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StockReservationRepository extends JpaRepository<StockReservation, String> {
    boolean existsByOrderId(String orderId);
    List<StockReservation> findByOrderIdAndStatus(String orderId, StockReservation.ReservationStatus status);
}
