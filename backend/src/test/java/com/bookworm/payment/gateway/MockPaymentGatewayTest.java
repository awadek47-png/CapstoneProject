package com.bookworm.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MockPaymentGatewayTest {

    private final MockPaymentGateway gateway =
            new MockPaymentGateway(Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC));

    private static PaymentGateway.ChargeRequest card(String number, int month, int year) {
        return new PaymentGateway.ChargeRequest("CREDIT_CARD", BigDecimal.TEN, number, month, year, null);
    }

    @Test
    void cardEndingInFourZerosIsDeclined() {
        var r = gateway.charge(card("4111111111110000", 12, 2030));
        assertThat(r.success()).isFalse();
        assertThat(r.failureReason()).isEqualTo("Card declined by issuer");
        assertThat(r.gatewayRef()).isNull();
    }

    @Test
    void expiredCardIsDeclined() {
        var r = gateway.charge(card("4111111111111111", 5, 2026));
        assertThat(r.success()).isFalse();
        assertThat(r.failureReason()).isEqualTo("Card expired");
    }

    @Test
    void cardExpiringThisMonthIsAccepted() {
        assertThat(gateway.charge(card("4111111111111111", 6, 2026)).success()).isTrue();
    }

    @Test
    void validCardSucceedsWithMockReference() {
        var r = gateway.charge(card("4111111111111111", 12, 2030));
        assertThat(r.success()).isTrue();
        assertThat(r.gatewayRef()).matches("MOCK-[0-9A-F]{6}");
    }

    @Test
    void upiFailPrefixIsDeclinedOthersSucceed() {
        var bad = gateway.charge(new PaymentGateway.ChargeRequest("UPI", BigDecimal.TEN, null, null, null, "fail@bank"));
        var ok = gateway.charge(new PaymentGateway.ChargeRequest("UPI", BigDecimal.TEN, null, null, null, "asha@okbank"));
        assertThat(bad.success()).isFalse();
        assertThat(ok.success()).isTrue();
    }

    @Test
    void refundsAlwaysSucceed() {
        assertThat(gateway.refund("MOCK-ABC123", BigDecimal.ONE).success()).isTrue();
    }

    @Test
    void toStringNeverPrintsTheInstrument() {
        String text = card("4111111111111111", 12, 2030).toString();
        assertThat(text).doesNotContain("4111").contains("redacted");
    }
}
