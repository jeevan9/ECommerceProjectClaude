package com.ecommerce.paymentservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * PaymentGatewayService — abstraction over external payment gateway.
 *
 * INTERVIEW TALKING POINT:
 * - This is a stub simulating Stripe/Razorpay/PayU
 * - In production: use official SDK with retry configuration
 * - Gateway calls should be wrapped with:
 *   1. Circuit Breaker (prevent cascading failure)
 *   2. Retry with exponential backoff (handle transient failures)
 *   3. Timeout (prevent hanging connections)
 *   4. Idempotency key sent to gateway (prevent double-charge on retry)
 */
@Slf4j
@Service
public class PaymentGatewayService {

    public PaymentResult processPayment(String paymentId, BigDecimal amount, String currency) {
        log.info("Processing payment via gateway: paymentId={} amount={} {}", paymentId, amount, currency);

        // Simulate 90% success rate for demo
        boolean success = Math.random() > 0.1;

        if (success) {
            return PaymentResult.success(UUID.randomUUID().toString());
        } else {
            return PaymentResult.failure("CARD_DECLINED", "Card declined by issuing bank");
        }
    }

    public record PaymentResult(boolean success, String transactionId,
                                 String failureCode, String failureReason) {
        static PaymentResult success(String transactionId) {
            return new PaymentResult(true, transactionId, null, null);
        }
        static PaymentResult failure(String code, String reason) {
            return new PaymentResult(false, null, code, reason);
        }
    }
}
