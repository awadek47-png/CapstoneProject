package com.bookworm.payment.service;

import com.bookworm.common.ApiException;
import com.bookworm.common.ErrorDetail;
import com.bookworm.common.Money;
import com.bookworm.common.PageResponse;
import com.bookworm.common.Paging;
import com.bookworm.member.dto.MemberDtos.Address;
import com.bookworm.member.repository.AddressRepository;
import com.bookworm.order.dto.OrderDtos.OrderItem;
import com.bookworm.order.dto.OrderDtos.ReturnRequest;
import com.bookworm.order.repository.CartRepository;
import com.bookworm.order.repository.OrderRepository;
import com.bookworm.order.repository.OrderRepository.OrderRow;
import com.bookworm.order.service.OrderLifecycle;
import com.bookworm.order.service.OrderStateMachine.OrderStatus;
import com.bookworm.payment.dto.PaymentDtos.Payment;
import com.bookworm.payment.dto.PaymentDtos.PaymentRequest;
import com.bookworm.payment.dto.PaymentDtos.Refund;
import com.bookworm.payment.dto.PaymentDtos.RefundRequest;
import com.bookworm.payment.dto.PaymentDtos.Wallet;
import com.bookworm.payment.dto.PaymentDtos.WalletTransaction;
import com.bookworm.payment.gateway.PaymentGateway;
import com.bookworm.payment.gateway.PaymentGateway.ChargeRequest;
import com.bookworm.payment.gateway.PaymentGateway.GatewayResult;
import com.bookworm.payment.repository.PaymentRepository;
import com.bookworm.payment.repository.PaymentRepository.PaymentRow;
import com.bookworm.payment.repository.PaymentRepository.WalletRow;
import com.bookworm.security.AuthUser;
import com.bookworm.security.CurrentUser;
import com.bookworm.shipping.service.ShippingService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payments (mock gateway / wallet), idempotency, refunds and the wallet. Card number, CVV, expiry and UPI id only
 * pass through memory to the gateway; the database keeps a masked {@code instrument_hint} and nothing else.
 */
@Service
public class PaymentService {

    private static final Set<String> METHODS = Set.of("CREDIT_CARD", "DEBIT_CARD", "UPI", "WALLET");
    private static final Set<String> REFUNDABLE = Set.of("SUCCESS", "PARTIALLY_REFUNDED");
    private static final Pattern CARD_NUMBER = Pattern.compile("^[0-9]{12,19}$");
    private static final Pattern CVV = Pattern.compile("^[0-9]{3,4}$");
    private static final Pattern UPI = Pattern.compile("^[a-zA-Z0-9._-]{2,64}@[a-zA-Z]{2,32}$");

    /** {@code replay} is true when an existing result was returned for a repeated Idempotency-Key (HTTP 200). */
    public record PayResult(Payment payment, boolean replay) {
    }

    private final PaymentRepository payments;
    private final OrderRepository orders;
    private final OrderLifecycle lifecycle;
    private final PaymentGateway gateway;
    private final ShippingService shipping;
    private final CartRepository carts;
    private final AddressRepository addresses;

    public PaymentService(PaymentRepository payments, OrderRepository orders, OrderLifecycle lifecycle,
                          PaymentGateway gateway, ShippingService shipping, CartRepository carts,
                          AddressRepository addresses) {
        this.payments = payments;
        this.orders = orders;
        this.lifecycle = lifecycle;
        this.gateway = gateway;
        this.shipping = shipping;
        this.carts = carts;
        this.addresses = addresses;
    }

    // ---------------------------------------------------------------------- pay

    /**
     * Pays the order's total. One transaction: a gateway decline still commits the FAILED payment row and returns
     * normally; every other error rolls everything back (stock, wallet, payment).
     */
    @Transactional
    public PayResult pay(long orderId, String idempotencyKey, PaymentRequest r) {
        AuthUser user = CurrentUser.session();
        if (idempotencyKey == null || idempotencyKey.length() < 8 || idempotencyKey.length() > 64) {
            throw ApiException.badRequest("Idempotency-Key", "must be 8 to 64 characters");
        }
        validate(r);
        if ("WALLET".equals(r.method()) && user.guest()) {
            throw ApiException.forbidden("GUEST_NOT_ALLOWED", "Guests cannot pay from the wallet");
        }
        orders.findOwned(orderId, user.memberId()).orElseThrow(() -> ApiException.notFound("Order", orderId));
        orders.lock(orderId);
        OrderRow order = orders.findOwned(orderId, user.memberId()).orElseThrow();

        String hint = instrumentHint(r);
        Optional<PaymentRow> existing = payments.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            PaymentRow p = existing.get();
            if (p.orderId() != orderId || !p.method().equals(r.method())
                    || !Objects.equals(p.instrumentHint(), hint)) {
                throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED",
                        "Idempotency-Key was already used with a different request");
            }
            return new PayResult(toDto(p, order.status()), true);
        }
        if (order.status() != OrderStatus.PENDING_PAYMENT) {
            throw ApiException.conflict("ORDER_NOT_PAYABLE", "Order is " + order.status() + ", not payable");
        }

        BigDecimal amount = order.totalAmount();
        List<OrderItem> items = orders.items(orderId);
        for (OrderItem i : items) {
            if (!orders.takeStock(i.productId(), i.quantity())) {
                throw ApiException.conflict("OUT_OF_STOCK", "'" + i.productTitle() + "' is out of stock");
            }
        }

        if (!"WALLET".equals(r.method())) {
            GatewayResult result = gateway.charge(new ChargeRequest(r.method(), amount, r.cardNumber(),
                    r.expiryMonth(), r.expiryYear(), r.upiId()));
            if (!result.success()) {
                items.forEach(i -> orders.restoreStock(i.productId(), i.quantity()));
                long failedId = payments.insert(orderId, r.method(), "FAILED", amount, order.currency(), hint, null,
                        idempotencyKey, result.failureReason());
                return new PayResult(toDto(payments.findById(failedId).orElseThrow(), order.status()), false);
            }
            long id = payments.insert(orderId, r.method(), "SUCCESS", amount, order.currency(), hint,
                    result.gatewayRef(), idempotencyKey, null);
            return new PayResult(confirm(order, id), false);
        }

        WalletRow wallet = payments.findWallet(user.memberId()).orElseThrow(
                () -> ApiException.unprocessable("INSUFFICIENT_WALLET_BALANCE", "Wallet balance is insufficient"));
        long id = payments.insert(orderId, "WALLET", "SUCCESS", amount, order.currency(), null, null,
                idempotencyKey, null);
        BigDecimal balance = payments.debit(wallet.id(), amount).orElseThrow(
                () -> ApiException.unprocessable("INSUFFICIENT_WALLET_BALANCE", "Wallet balance is insufficient"));
        payments.insertWalletTxn(wallet.id(), "DEBIT", amount, balance, id, null);
        return new PayResult(confirm(order, id), false);
    }

    /** Success side effects: coupon use, order CONFIRMED + history, shipment with ETA, cart emptied. */
    private Payment confirm(OrderRow order, long paymentId) {
        if (order.couponId() != null) {
            orders.incrementCouponUse(order.couponId());
        }
        lifecycle.transition(order, OrderStatus.CONFIRMED, order.memberId(), "Payment received");
        Address address = addresses.findById(order.addressId()).orElseThrow();
        shipping.createShipment(order.id(), order.storeId(), address.state());
        carts.clear(carts.cartId(order.memberId()));
        return toDto(payments.findById(paymentId).orElseThrow(), OrderStatus.CONFIRMED);
    }

    private static void validate(PaymentRequest r) {
        List<ErrorDetail> errors = new ArrayList<>();
        if (r.method() == null || !METHODS.contains(r.method())) {
            errors.add(new ErrorDetail("method", "must be one of CREDIT_CARD, DEBIT_CARD, UPI, WALLET"));
        } else if ("UPI".equals(r.method())) {
            if (r.upiId() == null || !UPI.matcher(r.upiId()).matches()) {
                errors.add(new ErrorDetail("upiId", "must be a valid UPI id, e.g. name@bank"));
            }
        } else if (!"WALLET".equals(r.method())) {
            if (r.cardNumber() == null || !CARD_NUMBER.matcher(r.cardNumber()).matches()) {
                errors.add(new ErrorDetail("cardNumber", "must be 12 to 19 digits"));
            }
            if (r.nameOnCard() == null || r.nameOnCard().isBlank() || r.nameOnCard().length() > 80) {
                errors.add(new ErrorDetail("nameOnCard", "is required (max 80 characters)"));
            }
            if (r.cvv() == null || !CVV.matcher(r.cvv()).matches()) {
                errors.add(new ErrorDetail("cvv", "must be 3 or 4 digits"));
            }
            if (r.expiryMonth() == null || r.expiryMonth() < 1 || r.expiryMonth() > 12) {
                errors.add(new ErrorDetail("expiryMonth", "must be between 1 and 12"));
            }
            if (r.expiryYear() == null || r.expiryYear() < 2000 || r.expiryYear() > 2100) {
                errors.add(new ErrorDetail("expiryYear", "must be a four-digit year"));
            }
        }
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Request validation failed", errors);
        }
    }

    /** Masked instrument only: {@code VISA ****1111}, {@code ab***@upi}, null for the wallet. */
    static String instrumentHint(PaymentRequest r) {
        if ("WALLET".equals(r.method())) {
            return null;
        }
        if ("UPI".equals(r.method())) {
            int at = r.upiId().indexOf('@');
            return r.upiId().substring(0, Math.min(2, at)) + "***" + r.upiId().substring(at);
        }
        String n = r.cardNumber();
        String brand = switch (n.charAt(0)) {
            case '4' -> "VISA";
            case '5' -> "MASTERCARD";
            case '3' -> "AMEX";
            case '6' -> "RUPAY";
            default -> "CARD";
        };
        return brand + " ****" + n.substring(n.length() - 4);
    }

    public Payment toDto(PaymentRow p, OrderStatus orderStatus) {
        return new Payment(p.id(), p.orderId(), p.method(), p.status(), p.amount(), p.currency(),
                p.instrumentHint(), p.gatewayRef(), p.failureReason(), orderStatus.name(), p.createdAt());
    }

    /** The payment shown on an order: the successful one, else the latest attempt. */
    public Optional<Payment> displayPayment(OrderRow order) {
        return payments.findDisplayPayment(order.id()).map(p -> toDto(p, order.status()));
    }

    @Transactional(readOnly = true)
    public Payment get(long paymentId) {
        AuthUser user = CurrentUser.session();
        PaymentRow p = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment", paymentId));
        OrderRow order = orders.findById(p.orderId()).orElseThrow();
        if (!user.isAdmin() && order.memberId() != user.memberId()) {
            throw ApiException.notFound("Payment", paymentId);
        }
        return toDto(p, order.status());
    }

    // ------------------------------------------------------------------ refunds

    /** {@code POST /payments/{id}/refunds} (ADMIN). A refund tied to a return request completes that return. */
    @Transactional
    public Refund refund(long paymentId, RefundRequest r) {
        AuthUser user = CurrentUser.session();
        if (!user.isAdmin()) {
            throw ApiException.forbidden("ADMIN_REQUIRED", "Administrator access is required");
        }
        PaymentRow first = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment", paymentId));
        orders.lock(first.orderId());
        PaymentRow p = payments.findById(paymentId).orElseThrow();
        OrderRow order = orders.findById(p.orderId()).orElseThrow();
        if (!REFUNDABLE.contains(p.status())) {
            throw ApiException.conflict("PAYMENT_NOT_REFUNDABLE", "Payment is " + p.status() + ", not refundable");
        }
        BigDecimal remaining = p.amount().subtract(payments.refundedTotal(p.id()));
        BigDecimal amount = r.amount() == null ? remaining : Money.round(r.amount());
        if (amount.signum() <= 0) {
            throw ApiException.badRequest("amount", "must be greater than 0");
        }
        if (amount.compareTo(remaining) > 0) {
            throw ApiException.conflict("REFUND_EXCEEDS_PAYMENT",
                    "Refund of " + amount + " exceeds the refundable amount " + remaining);
        }
        Long returnRequestId = r.returnRequestId();
        if (returnRequestId != null) {
            Optional<ReturnRequest> rr = orders.findReturnRequest(returnRequestId)
                    .filter(x -> x.orderId() == order.id());
            if (rr.isEmpty()) {
                throw ApiException.notFound("Return request", returnRequestId);
            }
            if (payments.returnRequestRefunded(returnRequestId)) {
                throw ApiException.conflict("RETURN_ALREADY_REFUNDED", "Return request is already refunded");
            }
        }
        Refund refund = execute(p, order, amount, r.reason(), returnRequestId);
        if (returnRequestId != null && "SUCCESS".equals(refund.status())) {
            lifecycle.returnRefunded(order, returnRequestId, user.memberId());
        }
        return refund;
    }

    /** Cancellation: refunds whatever is still refundable of the order's paid payment (no-op when unpaid). */
    @Transactional
    public void refundForOrder(OrderRow order, String reason) {
        payments.findPaid(order.id()).ifPresent(p -> {
            BigDecimal remaining = p.amount().subtract(payments.refundedTotal(p.id()));
            if (remaining.signum() > 0) {
                execute(p, order, remaining, reason, null);
            }
        });
    }

    /** Wallet payments are credited back to the wallet, everything else goes through the gateway. */
    private Refund execute(PaymentRow p, OrderRow order, BigDecimal amount, String reason, Long returnRequestId) {
        long id;
        boolean success;
        if ("WALLET".equals(p.method())) {
            WalletRow wallet = payments.findWallet(order.memberId()).orElseThrow();
            BigDecimal balance = payments.credit(wallet.id(), amount);
            id = payments.insertRefund(p.id(), returnRequestId, amount, "SUCCESS", reason, null);
            payments.insertWalletTxn(wallet.id(), "REFUND", amount, balance, p.id(), id);
            success = true;
        } else {
            GatewayResult result = gateway.refund(p.gatewayRef(), amount);
            success = result.success();
            id = payments.insertRefund(p.id(), returnRequestId, amount, success ? "SUCCESS" : "FAILED", reason,
                    result.gatewayRef());
        }
        if (success) {
            BigDecimal refunded = payments.refundedTotal(p.id());
            payments.updateStatus(p.id(), refunded.compareTo(p.amount()) >= 0 ? "REFUNDED" : "PARTIALLY_REFUNDED");
        }
        return payments.findRefund(id).orElseThrow();
    }

    // ------------------------------------------------------------------- wallet

    @Transactional(readOnly = true)
    public Wallet wallet() {
        AuthUser user = CurrentUser.member();
        WalletRow w = payments.findWallet(user.memberId()).orElseThrow(() -> ApiException.notFound("Wallet", "-"));
        return new Wallet(w.balance(), w.currency());
    }

    @Transactional(readOnly = true)
    public PageResponse<WalletTransaction> walletTransactions(Integer page, Integer size) {
        AuthUser user = CurrentUser.member();
        Paging p = Paging.of(page, size);
        WalletRow w = payments.findWallet(user.memberId()).orElseThrow(() -> ApiException.notFound("Wallet", "-"));
        return PageResponse.of(payments.walletTxns(w.id(), p.offset(), p.size()), p.page(), p.size(),
                payments.countWalletTxns(w.id()));
    }
}
