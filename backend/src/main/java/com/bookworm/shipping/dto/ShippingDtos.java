package com.bookworm.shipping.dto;

import java.time.Instant;
import java.time.LocalDate;

public final class ShippingDtos {

    private ShippingDtos() {
    }

    /** {@code deliveryCharge} is always 0 (free delivery). */
    public record ShippingEstimate(String state, int etaDays, LocalDate estimatedDeliveryDate, int deliveryCharge,
                                   String currency) {
    }

    /** {@code shippingCharge} is always 0. */
    public record Shipment(long id, long orderId, String status, String carrier, String trackingNo,
                           int shippingCharge, LocalDate estimatedDeliveryDate, Instant shippedAt,
                           Instant deliveredAt) {
    }

    public record ReturnShipment(long id, long returnRequestId, long shipmentId, String status, String carrier,
                                 String trackingNo) {
    }
}
