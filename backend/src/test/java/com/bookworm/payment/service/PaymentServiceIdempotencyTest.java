package com.bookworm.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.bookworm.common.ApiException;
import com.bookworm.order.repository.CartRepository;
import com.bookworm.order.repository.OrderRepository;
import com.bookworm.order.repository.OrderRepository.OrderRow;
import com.bookworm.order.service.OrderLifecycle;
import com.bookworm.order.service.OrderStateMachine.OrderStatus;
import com.bookworm.payment.dto.PaymentDtos.PaymentRequest;
import com.bookworm.payment.gateway.PaymentGateway;
import com.bookworm.payment.gateway.PaymentGateway.GatewayResult;
import com.bookworm.payment.repository.PaymentRepository;
import com.bookworm.payment.repository.PaymentRepository.PaymentRow;
import com.bookworm.payment.service.PaymentService.PayResult;
import com.bookworm.member.repository.AddressRepository;
import com.bookworm.security.AuthUser;
import com.bookworm.shipping.service.ShippingService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Payment idempotency, failure handling and instrument masking, with all collaborators mocked. */
class PaymentServiceIdempotencyTest {

    private static final long MEMBER = 7;
    private static final long ORDER = 40;
    private static final String KEY = "idem-key-0001";

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderLifecycle lifecycle = mock(OrderLifecycle.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final ShippingService shipping = mock(ShippingService.class);
    private final CartRepository carts = mock(CartRepository.class);
    private final AddressRepository addresses = mock(AddressRepository.class);
    private final PaymentService service =
            new PaymentService(payments, orders, lifecycle, gateway, shipping, carts, addresses);

    private static PaymentRequest card(String number) {
        return new PaymentRequest("CREDIT_CARD", number, "Asha Rao", "123", 12, 2030, null);
    }

    private static OrderRow order(OrderStatus status) {
        return new OrderRow(ORDER, "BW-20260101-000040", MEMBER, 1, 5, null, null, status, "INR",
                new BigDecimal("470.00"), new BigDecimal("66.60"), new BigDecimal("100.00"),
                new BigDecimal("436.60"), Instant.now(), null, null, Instant.now(), null);
    }

    private static PaymentRow payment(long id, long orderId, String method, String hint, String status) {
        return new PaymentRow(id, orderId, method, status, new BigDecimal("436.60"), "INR", hint, "MOCK-AAAAAA", KEY,
                null, Instant.now());
    }

    @BeforeEach
    void authenticate() {
        AuthUser user = new AuthUser(MEMBER, false, Set.of("MEMBER"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
        when(orders.findOwned(ORDER, MEMBER)).thenReturn(Optional.of(order(OrderStatus.CONFIRMED)));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void replayWithSameKeyAndBodyReturnsTheOriginalPaymentWithoutNewSideEffects() {
        when(payments.findByIdempotencyKey(KEY))
                .thenReturn(Optional.of(payment(12, ORDER, "CREDIT_CARD", "VISA ****1111", "SUCCESS")));

        PayResult result = service.pay(ORDER, KEY, card("4111111111111111"));

        assertThat(result.replay()).isTrue();
        assertThat(result.payment().id()).isEqualTo(12);
        assertThat(result.payment().status()).isEqualTo("SUCCESS");
        verifyNoInteractions(gateway, shipping);
        verify(payments, never()).insert(anyLong(), anyString(), anyString(), any(), anyString(), any(), any(),
                anyString(), any());
        verify(orders, never()).takeStock(anyLong(), anyInt());
    }

    @Test
    void sameKeyWithDifferentInstrumentIsRejected() {
        when(payments.findByIdempotencyKey(KEY))
                .thenReturn(Optional.of(payment(12, ORDER, "CREDIT_CARD", "VISA ****1111", "SUCCESS")));

        assertThatThrownBy(() -> service.pay(ORDER, KEY, card("4111111111112222")))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
                    assertThat(e.getStatus().value()).isEqualTo(409);
                });
        verifyNoInteractions(gateway);
    }

    @Test
    void sameKeyWithDifferentMethodIsRejected() {
        when(payments.findByIdempotencyKey(KEY))
                .thenReturn(Optional.of(payment(12, ORDER, "CREDIT_CARD", "VISA ****1111", "SUCCESS")));

        assertThatThrownBy(() -> service.pay(ORDER, KEY, new PaymentRequest("UPI", null, null, null, null, null,
                "asha@okbank")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void sameKeyForAnotherOrderIsRejected() {
        when(payments.findByIdempotencyKey(KEY))
                .thenReturn(Optional.of(payment(12, 999, "CREDIT_CARD", "VISA ****1111", "SUCCESS")));

        assertThatThrownBy(() -> service.pay(ORDER, KEY, card("4111111111111111")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void replayOfADeclinedPaymentReturnsTheFailureWithoutChargingAgain() {
        when(payments.findByIdempotencyKey(KEY))
                .thenReturn(Optional.of(payment(13, ORDER, "CREDIT_CARD", "VISA ****0000", "FAILED")));

        PayResult result = service.pay(ORDER, KEY, card("4111111111110000"));

        assertThat(result.replay()).isTrue();
        assertThat(result.payment().status()).isEqualTo("FAILED");
        verifyNoInteractions(gateway);
    }

    @Test
    void payingAnOrderThatIsNotPendingIsRejectedForANewKey() {
        when(payments.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.pay(ORDER, KEY, card("4111111111111111")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ORDER_NOT_PAYABLE"));
        verifyNoInteractions(gateway);
    }

    @Test
    void gatewayDeclineStoresAFailedPaymentAndLeavesTheOrderPending() {
        when(orders.findOwned(ORDER, MEMBER)).thenReturn(Optional.of(order(OrderStatus.PENDING_PAYMENT)));
        when(payments.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(orders.items(ORDER)).thenReturn(List.of());
        when(gateway.charge(any())).thenReturn(GatewayResult.declined("Card declined by issuer"));
        when(payments.insert(eq(ORDER), eq("CREDIT_CARD"), eq("FAILED"), eq(new BigDecimal("436.60")), eq("INR"),
                eq("VISA ****0000"), any(), eq(KEY), eq("Card declined by issuer"))).thenReturn(13L);
        when(payments.findById(13L)).thenReturn(
                Optional.of(payment(13, ORDER, "CREDIT_CARD", "VISA ****0000", "FAILED")));

        PayResult result = service.pay(ORDER, KEY, card("4111111111110000"));

        assertThat(result.replay()).isFalse();
        assertThat(result.payment().status()).isEqualTo("FAILED");
        assertThat(result.payment().orderStatus()).isEqualTo("PENDING_PAYMENT");
        verify(lifecycle, never()).transition(any(), any(), any(), any());
        verifyNoInteractions(shipping);
    }

    @Test
    void shortIdempotencyKeyIsRejected() {
        assertThatThrownBy(() -> service.pay(ORDER, "short", card("4111111111111111")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("VALIDATION_FAILED"));
    }

    @Test
    void instrumentHintsAreMasked() {
        assertThat(PaymentService.instrumentHint(card("4111111111111111"))).isEqualTo("VISA ****1111");
        assertThat(PaymentService.instrumentHint(card("5500000000000004"))).isEqualTo("MASTERCARD ****0004");
        assertThat(PaymentService.instrumentHint(new PaymentRequest("UPI", null, null, null, null, null,
                "asha@okbank"))).isEqualTo("as***@okbank");
        assertThat(PaymentService.instrumentHint(new PaymentRequest("WALLET", null, null, null, null, null, null)))
                .isNull();
        assertThat(card("4111111111111111").toString()).doesNotContain("4111").doesNotContain("123");
    }
}
