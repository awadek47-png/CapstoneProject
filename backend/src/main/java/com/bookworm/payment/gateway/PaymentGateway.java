package com.bookworm.payment.gateway;

import java.math.BigDecimal;

/**
 * Payment gateway abstraction. The only implementation is {@link MockPaymentGateway}; a real provider would
 * implement this interface. Instrument data is passed in memory only and must never be stored or logged.
 */
public interface PaymentGateway {

    /** Result of a charge or refund; {@code failureReason} is set only when {@code success} is false. */
    record GatewayResult(boolean success, String gatewayRef, String failureReason) {
        public static GatewayResult ok(String ref) {
            return new GatewayResult(true, ref, null);
        }

        public static GatewayResult declined(String reason) {
            return new GatewayResult(false, null, reason);
        }
    }

    /** Card or UPI instrument (WALLET payments are handled internally and never reach the gateway). */
    record ChargeRequest(String method, BigDecimal amount, String cardNumber, Integer expiryMonth,
                         Integer expiryYear, String upiId) {
        @Override
        public String toString() {
            return "ChargeRequest[method=" + method + ", amount=" + amount + ", instrument=<redacted>]";
        }
    }

    GatewayResult charge(ChargeRequest request);

    GatewayResult refund(String gatewayRef, BigDecimal amount);
}
