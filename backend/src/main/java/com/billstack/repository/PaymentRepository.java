package com.billstack.repository;

import com.billstack.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {
    List<Payment> findByUserIdOrderByCreatedAtDesc(String userId);
    Optional<Payment> findByProviderOrderId(String providerOrderId);
    boolean existsByProviderPaymentId(String providerPaymentId);
    long countByStatus(String status);
}
