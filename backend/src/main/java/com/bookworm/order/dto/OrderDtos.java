package com.bookworm.order.dto;

import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import com.bookworm.member.dto.MemberDtos.Address;
import com.bookworm.payment.dto.PaymentDtos.Payment;
import com.bookworm.shipping.dto.ShippingDtos.Shipment;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {
    }

    // ------------------------------------------------------------------ cart

    public record CartItem(long id, ProductSummary product, int quantity, BigDecimal unitPrice,
                           BigDecimal lineTotal) {
    }

    public record Cart(List<CartItem> items, int itemCount, String couponCode) {
    }

    public record CartItemAddRequest(@NotNull Long productId, @Min(1) @Max(99) Integer quantity) {
    }

    public record CartItemUpdateRequest(@NotNull @Min(1) @Max(99) Integer quantity) {
    }

    public record ApplyCouponRequest(@NotBlank @Size(max = 30) String code) {
    }

    /** {@code deliveryCharge} is always 0 (free delivery). */
    public record CartSummary(int itemCount, BigDecimal subtotal, String couponCode, BigDecimal couponDiscount,
                              BigDecimal taxRatePct, BigDecimal taxAmount, int deliveryCharge,
                              BigDecimal totalAmount, String currency, LocalDate deliveryBy) {
    }

    public record SkippedItem(long productId, String productTitle, String reason) {
    }

    public record AddFromOrderResult(Cart cart, List<SkippedItem> skippedItems) {
    }

    // ----------------------------------------------------------------- orders

    public record CreateOrderRequest(@NotNull Long addressId) {
    }

    public record CancelOrderRequest(@Size(max = 255) String reason) {
    }

    public record OrderItem(long id, long productId, String productTitle, int quantity, BigDecimal unitPrice,
                            BigDecimal lineTotal) {
    }

    public record OrderSummary(long id, String orderNo, String status, Instant placedAt, String currency,
                               int itemCount, BigDecimal totalAmount, LocalDate deliveryBy, List<OrderItem> items) {
    }

    /** {@link OrderSummary} fields plus the detail fields (flat JSON, as in the spec's allOf). */
    public record Order(long id, String orderNo, String status, Instant placedAt, String currency, int itemCount,
                        BigDecimal totalAmount, LocalDate deliveryBy, List<OrderItem> items,
                        BigDecimal subtotal, String couponCode, BigDecimal couponDiscount, BigDecimal taxAmount,
                        int deliveryCharge, Address shippingAddress, Payment payment, Shipment shipment,
                        Instant cancelledAt, String cancelReason) {
    }

    public record OrderStatusHistoryEntry(String fromStatus, String toStatus, String note, Instant createdAt) {
    }

    public record BuyAgainItem(ProductSummary product, Instant lastPurchasedAt, int purchaseCount) {
    }

    public record ReturnItemRequest(@NotNull Long orderItemId, @NotNull @Min(1) Integer quantity) {
    }

    public record ReturnRequestCreate(
            @NotBlank @Size(max = 255) String reason,
            @NotEmpty @Valid List<ReturnItemRequest> items) {
    }

    public record ReturnRequest(long id, long orderId, long orderItemId, int quantity, String reason, String status,
                                Instant createdAt) {
    }
}
