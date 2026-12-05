package com.bookworm.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookworm.common.ApiException;
import com.bookworm.order.service.OrderStateMachine.OrderStatus;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OrderStateMachineTest {

    @Test
    void allowedTransitionsFollowTheDataModel() {
        assertThat(OrderStateMachine.canTransition(OrderStatus.PENDING_PAYMENT, OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStateMachine.canTransition(OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStateMachine.canTransition(OrderStatus.CONFIRMED, OrderStatus.SHIPPED)).isTrue();
        assertThat(OrderStateMachine.canTransition(OrderStatus.CONFIRMED, OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStateMachine.canTransition(OrderStatus.SHIPPED, OrderStatus.DELIVERED)).isTrue();
        assertThat(OrderStateMachine.canTransition(OrderStatus.DELIVERED, OrderStatus.RETURN_REQUESTED)).isTrue();
        assertThat(OrderStateMachine.canTransition(OrderStatus.RETURN_REQUESTED, OrderStatus.RETURNED)).isTrue();
        assertThat(OrderStateMachine.canTransition(OrderStatus.RETURN_REQUESTED, OrderStatus.DELIVERED)).isTrue();
    }

    @Test
    void forbiddenTransitionsAreRejected() {
        assertThat(OrderStateMachine.canTransition(OrderStatus.PENDING_PAYMENT, OrderStatus.SHIPPED)).isFalse();
        assertThat(OrderStateMachine.canTransition(OrderStatus.SHIPPED, OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStateMachine.canTransition(OrderStatus.DELIVERED, OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStateMachine.canTransition(OrderStatus.CONFIRMED, OrderStatus.PENDING_PAYMENT)).isFalse();
        assertThatThrownBy(() -> OrderStateMachine.requireTransition(OrderStatus.CANCELLED, OrderStatus.CONFIRMED))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_STATE_TRANSITION"));
    }

    @Test
    void terminalStatesHaveNoOutgoingTransitions() {
        for (OrderStatus terminal : Set.of(OrderStatus.CANCELLED, OrderStatus.RETURNED)) {
            for (OrderStatus to : OrderStatus.values()) {
                assertThat(OrderStateMachine.canTransition(terminal, to)).isFalse();
            }
        }
    }

    @Test
    void onlyOrdersThatHaveNotShippedAreCancellable() {
        assertThat(OrderStateMachine.isCancellable(OrderStatus.PENDING_PAYMENT)).isTrue();
        assertThat(OrderStateMachine.isCancellable(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStateMachine.isCancellable(OrderStatus.SHIPPED)).isFalse();
        assertThat(OrderStateMachine.isCancellable(OrderStatus.DELIVERED)).isFalse();
        assertThat(OrderStateMachine.isCancellable(OrderStatus.RETURNED)).isFalse();
    }

    @Test
    void purchaseStatusesAreConfirmedShippedDelivered() {
        assertThat(OrderStateMachine.isPurchase(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStateMachine.isPurchase(OrderStatus.SHIPPED)).isTrue();
        assertThat(OrderStateMachine.isPurchase(OrderStatus.DELIVERED)).isTrue();
        assertThat(OrderStateMachine.isPurchase(OrderStatus.PENDING_PAYMENT)).isFalse();
        assertThat(OrderStateMachine.isPurchase(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStateMachine.isPurchase(OrderStatus.RETURNED)).isFalse();
    }
}
