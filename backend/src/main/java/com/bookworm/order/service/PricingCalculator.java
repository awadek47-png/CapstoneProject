package com.bookworm.order.service;

import com.bookworm.common.ApiException;
import com.bookworm.common.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Pure pricing rules (no I/O, unit tested):
 * {@code discount = min(couponDiscount, subtotal)}, {@code tax = round((subtotal - discount) x taxRatePct / 100, 2)},
 * {@code delivery = 0} (always free), {@code total = subtotal + tax + delivery - discount}.
 */
public final class PricingCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PricingCalculator() {
    }

    public record Pricing(BigDecimal subtotal, BigDecimal couponDiscount, BigDecimal taxRatePct,
                          BigDecimal taxAmount, BigDecimal deliveryCharge, BigDecimal totalAmount) {
    }

    /** Coupon terms as stored in the {@code coupon} table. */
    public record CouponTerms(long id, String code, String type, BigDecimal value, BigDecimal maxDiscount,
                              BigDecimal minOrderAmount, Instant validFrom, Instant validTo, Integer usageLimit,
                              int usedCount, boolean active) {
    }

    public static Pricing price(BigDecimal subtotal, BigDecimal couponDiscount, BigDecimal taxRatePct) {
        BigDecimal sub = Money.round(subtotal);
        BigDecimal discount = Money.round(couponDiscount.min(sub).max(BigDecimal.ZERO));
        BigDecimal tax = sub.subtract(discount).multiply(taxRatePct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal delivery = Money.zero();
        BigDecimal total = sub.add(tax).add(delivery).subtract(discount);
        return new Pricing(sub, discount, taxRatePct, tax, delivery, total);
    }

    /**
     * Validates a coupon against the subtotal and returns its (capped) discount.
     *
     * @throws ApiException 422 COUPON_INVALID when inactive, outside its validity window, used up, or the
     *                      subtotal is below the minimum order amount
     */
    public static BigDecimal couponDiscount(CouponTerms c, BigDecimal subtotal, Instant now) {
        if (!c.active()) {
            throw invalid(c.code(), "coupon is not active");
        }
        if (c.validFrom() != null && now.isBefore(c.validFrom())) {
            throw invalid(c.code(), "coupon is not valid yet");
        }
        if (c.validTo() != null && now.isAfter(c.validTo())) {
            throw invalid(c.code(), "coupon has expired");
        }
        if (c.usageLimit() != null && c.usedCount() >= c.usageLimit()) {
            throw invalid(c.code(), "coupon usage limit reached");
        }
        if (subtotal.compareTo(c.minOrderAmount()) < 0) {
            throw invalid(c.code(), "minimum order amount is " + c.minOrderAmount().toPlainString());
        }
        BigDecimal discount = "PERCENT".equals(c.type())
                ? subtotal.multiply(c.value()).divide(HUNDRED, 2, RoundingMode.HALF_UP)
                : c.value();
        if (c.maxDiscount() != null) {
            discount = discount.min(c.maxDiscount());
        }
        return Money.round(discount.min(subtotal));
    }

    public static ApiException invalid(String code, String reason) {
        return new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "COUPON_INVALID",
                "Coupon " + code + " is not valid",
                java.util.List.of(new com.bookworm.common.ErrorDetail("code", reason)));
    }
}
