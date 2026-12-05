package com.bookworm.payment.gateway;

import java.time.Clock;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Deterministic mock gateway (no network). Rules:
 * <ul>
 *   <li>card number ending {@code 0000} is declined ("Card declined by issuer");</li>
 *   <li>a card whose expiry month/year is before the current month is declined ("Card expired");</li>
 *   <li>a UPI id starting with {@code fail@} is declined ("UPI payment declined");</li>
 *   <li>everything else succeeds with gateway reference {@code MOCK-XXXXXX}; refunds always succeed.</li>
 * </ul>
 */
@Component
public class MockPaymentGateway implements PaymentGateway {

    private final Clock clock;

    public MockPaymentGateway(Clock clock) {
        this.clock = clock;
    }

    @Override
    public GatewayResult charge(ChargeRequest r) {
        if ("UPI".equals(r.method())) {
            return r.upiId().toLowerCase().startsWith("fail@")
                    ? GatewayResult.declined("UPI payment declined") : GatewayResult.ok(newRef());
        }
        if (r.cardNumber().endsWith("0000")) {
            return GatewayResult.declined("Card declined by issuer");
        }
        if (YearMonth.of(r.expiryYear(), r.expiryMonth()).isBefore(YearMonth.now(clock))) {
            return GatewayResult.declined("Card expired");
        }
        return GatewayResult.ok(newRef());
    }

    @Override
    public GatewayResult refund(String gatewayRef, java.math.BigDecimal amount) {
        return GatewayResult.ok("MOCK-RF-" + newRef().substring(5));
    }

    private static String newRef() {
        return "MOCK-" + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
    }
}
