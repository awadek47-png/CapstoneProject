package com.bookworm.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookworm.common.ApiException;
import com.bookworm.order.service.PricingCalculator.CouponTerms;
import com.bookworm.order.service.PricingCalculator.Pricing;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class PricingCalculatorTest {

    private static final BigDecimal TAX = new BigDecimal("18.00");
    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");

    private static CouponTerms flat100() {
        return new CouponTerms(1, "FLAT100", "FLAT", new BigDecimal("100.00"), null, BigDecimal.ZERO, null, null,
                null, 0, true);
    }

    @Test
    void taxIsEighteenPercentOfSubtotalMinusDiscount() {
        Pricing p = PricingCalculator.price(new BigDecimal("470.00"), new BigDecimal("100.00"), TAX);
        assertThat(p.subtotal()).isEqualByComparingTo("470.00");
        assertThat(p.couponDiscount()).isEqualByComparingTo("100.00");
        assertThat(p.taxAmount()).isEqualByComparingTo("66.60");
        assertThat(p.deliveryCharge()).isEqualByComparingTo("0.00");
        assertThat(p.totalAmount()).isEqualByComparingTo("436.60");
    }

    @Test
    void withoutCouponTaxAppliesToTheWholeSubtotal() {
        Pricing p = PricingCalculator.price(new BigDecimal("349.00"), BigDecimal.ZERO, TAX);
        assertThat(p.taxAmount()).isEqualByComparingTo("62.82");
        assertThat(p.totalAmount()).isEqualByComparingTo("411.82");
    }

    @Test
    void discountIsNeverMoreThanTheSubtotal() {
        Pricing p = PricingCalculator.price(new BigDecimal("80.00"), new BigDecimal("100.00"), TAX);
        assertThat(p.couponDiscount()).isEqualByComparingTo("80.00");
        assertThat(p.taxAmount()).isEqualByComparingTo("0.00");
        assertThat(p.totalAmount()).isEqualByComparingTo("0.00");
    }

    @Test
    void taxRoundsHalfUpToTwoDecimals() {
        // 0.05 * 18% = 0.009 -> 0.01
        Pricing p = PricingCalculator.price(new BigDecimal("0.05"), BigDecimal.ZERO, TAX);
        assertThat(p.taxAmount()).isEqualByComparingTo("0.01");
    }

    @Test
    void totalMatchesTheDatabaseCheckConstraint() {
        Pricing p = PricingCalculator.price(new BigDecimal("1097.00"), new BigDecimal("100.00"), TAX);
        assertThat(p.totalAmount()).isEqualByComparingTo(
                p.subtotal().add(p.taxAmount()).add(p.deliveryCharge()).subtract(p.couponDiscount()));
    }

    @Test
    void flatCouponGivesItsValueCappedAtTheSubtotal() {
        assertThat(PricingCalculator.couponDiscount(flat100(), new BigDecimal("470.00"), NOW))
                .isEqualByComparingTo("100.00");
        assertThat(PricingCalculator.couponDiscount(flat100(), new BigDecimal("60.00"), NOW))
                .isEqualByComparingTo("60.00");
    }

    @Test
    void percentCouponHonoursMaxDiscount() {
        CouponTerms c = new CouponTerms(2, "P10", "PERCENT", new BigDecimal("10"), new BigDecimal("50.00"),
                BigDecimal.ZERO, null, null, null, 0, true);
        assertThat(PricingCalculator.couponDiscount(c, new BigDecimal("1000.00"), NOW)).isEqualByComparingTo("50.00");
        assertThat(PricingCalculator.couponDiscount(c, new BigDecimal("200.00"), NOW)).isEqualByComparingTo("20.00");
    }

    @Test
    void invalidCouponsAreRejectedWith422() {
        CouponTerms inactive = new CouponTerms(1, "X", "FLAT", BigDecimal.TEN, null, BigDecimal.ZERO, null, null,
                null, 0, false);
        CouponTerms expired = new CouponTerms(1, "X", "FLAT", BigDecimal.TEN, null, BigDecimal.ZERO, null,
                NOW.minusSeconds(1), null, 0, true);
        CouponTerms used = new CouponTerms(1, "X", "FLAT", BigDecimal.TEN, null, BigDecimal.ZERO, null, null, 5, 5,
                true);
        CouponTerms minimum = new CouponTerms(1, "X", "FLAT", BigDecimal.TEN, null, new BigDecimal("500"), null,
                null, null, 0, true);
        for (CouponTerms c : new CouponTerms[] {inactive, expired, used, minimum}) {
            assertThatThrownBy(() -> PricingCalculator.couponDiscount(c, new BigDecimal("100.00"), NOW))
                    .isInstanceOfSatisfying(ApiException.class, e -> {
                        assertThat(e.getCode()).isEqualTo("COUPON_INVALID");
                        assertThat(e.getStatus().value()).isEqualTo(422);
                    });
        }
    }
}
