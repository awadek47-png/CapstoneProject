package com.bookworm.order.service;

import com.bookworm.order.repository.OrderRepository;
import com.bookworm.order.repository.OrderRepository.OrderRow;
import com.bookworm.order.service.OrderStateMachine.OrderStatus;
import org.springframework.stereotype.Component;

/** The single place that changes an order's status: validates the transition and appends the history row. */
@Component
public class OrderLifecycle {

    private final OrderRepository orders;

    public OrderLifecycle(OrderRepository orders) {
        this.orders = orders;
    }

    /** Records the initial {@code null -> PENDING_PAYMENT} history entry of a new order. */
    public void placed(long orderId, Long changedBy) {
        orders.insertHistory(orderId, null, OrderStatus.PENDING_PAYMENT, changedBy, "Order placed");
    }

    public void transition(OrderRow order, OrderStatus to, Long changedBy, String note) {
        OrderStateMachine.requireTransition(order.status(), to);
        orders.updateStatus(order.id(), to);
        orders.insertHistory(order.id(), order.status(), to, changedBy, note);
    }

    /** A return request was refunded: restock the items, close the request and finish the order when all are done. */
    public void returnRefunded(OrderRow order, long returnRequestId, Long changedBy) {
        OrderRepository.ReturnItemRow item = orders.returnRequestItem(returnRequestId).orElseThrow();
        orders.restoreStock(item.productId(), item.orderedQuantity());
        orders.updateReturnRequestStatus(returnRequestId, "REFUNDED");
        orders.updateReturnShipmentStatus(returnRequestId, "RECEIVED");
        if (order.status() == OrderStatus.RETURN_REQUESTED && orders.allReturnsFinished(order.id())) {
            transition(order, OrderStatus.RETURNED, changedBy, "Return received and refunded");
        }
    }

    public void cancel(OrderRow order, Long changedBy, String reason) {
        OrderStateMachine.requireTransition(order.status(), OrderStatus.CANCELLED);
        orders.markCancelled(order.id(), reason);
        orders.insertHistory(order.id(), order.status(), OrderStatus.CANCELLED, changedBy,
                reason == null || reason.isBlank() ? "Order cancelled" : reason);
    }
}
