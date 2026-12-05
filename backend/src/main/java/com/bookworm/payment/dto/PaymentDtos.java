package com.bookworm.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    /**
     * Method-specific payment request (flat form of the spec's oneOf; {@code method} is the discriminator).
     * Card number, CVV, expiry and UPI id are write-only: {@link #toString()} never prints them and nothing
     * here is persisted or logged.
     */
    public record PaymentRequest(
            @NotBlank String method,
            String cardNumber, String nameOnCard, String cvv, Integer expiryMonth, Integer expiryYear,
            String upiId) {

        @Override
        public String toString() {
            return "PaymentRequest[method=" + method + ", instrument=<redacted>]";
        }
    }

    public record Payment(long id, long orderId, String method, String status, BigDecimal amount, String currency,
                          String instrumentHint, String gatewayRef, String failureReason, String orderStatus,
                          Instant createdAt) {
    }

    public record RefundRequest(BigDecimal amount, @NotBlank @Size(max = 255) String reason, Long returnRequestId) {
    }

    public record Refund(long id, long paymentId, Long returnRequestId, BigDecimal amount, String status,
                         String reason, String gatewayRef, Instant createdAt) {
    }

    public record Wallet(BigDecimal balance, String currency) {
    }

    public record WalletTransaction(long id, String txnType, BigDecimal amount, BigDecimal balanceAfter,
                                    Long paymentId, Long refundId, Instant createdAt) {
    }
}
