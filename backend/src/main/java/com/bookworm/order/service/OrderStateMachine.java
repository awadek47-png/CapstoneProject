package com.bookworm.order.service;

import com.bookworm.common.ApiException;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Order lifecycle (docs/data-model.md section 3.4). */
public final class OrderStateMachine {

    public enum OrderStatus {
        PENDING_PAYMENT, CONFIRMED, SHIPPED, DELIVERED, CANCELLED, RETURN_REQUESTED, RETURNED
    }

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
            OrderStatus.PENDING_PAYMENT, EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED),
            OrderStatus.CONFIRMED, EnumSet.of(OrderStatus.SHIPPED, OrderStatus.CANCELLED),
            OrderStatus.SHIPPED, EnumSet.of(OrderStatus.DELIVERED),
            OrderStatus.DELIVERED, EnumSet.of(OrderStatus.RETURN_REQUESTED),
            OrderStatus.RETURN_REQUESTED, EnumSet.of(OrderStatus.RETURNED, OrderStatus.DELIVERED),
            OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class),
            OrderStatus.RETURNED, EnumSet.noneOf(OrderStatus.class));

    private OrderStateMachine() {
    }

    public static boolean canTransition(OrderStatus from, OrderStatus to) {
        return ALLOWED.get(from).contains(to);
    }

    public static void requireTransition(OrderStatus from, OrderStatus to) {
        if (!canTransition(from, to)) {
            throw ApiException.conflict("INVALID_STATE_TRANSITION",
                    "Order cannot move from " + from + " to " + to);
        }
    }

    /** Cancel is allowed before the order ships. */
    public static boolean isCancellable(OrderStatus status) {
        return canTransition(status, OrderStatus.CANCELLED);
    }

    /** Statuses whose items count as purchases (recommendations, Buy It Again). */
    public static boolean isPurchase(OrderStatus status) {
        return status == OrderStatus.CONFIRMED || status == OrderStatus.SHIPPED || status == OrderStatus.DELIVERED;
    }
}
