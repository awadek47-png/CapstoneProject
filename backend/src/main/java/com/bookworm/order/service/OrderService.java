package com.bookworm.order.service;

import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import com.bookworm.catalog.repository.CatalogRepository;
import com.bookworm.catalog.repository.CatalogRepository.ProductRow;
import com.bookworm.catalog.repository.RecommendationRepository;
import com.bookworm.catalog.repository.RecommendationRepository.BuyAgainRow;
import com.bookworm.catalog.service.CatalogService;
import com.bookworm.catalog.service.Entitlements;
import com.bookworm.common.ApiException;
import com.bookworm.common.ErrorDetail;
import com.bookworm.common.Money;
import com.bookworm.common.PageResponse;
import com.bookworm.common.Paging;
import com.bookworm.config.AppProperties;
import com.bookworm.member.dto.MemberDtos.Address;
import com.bookworm.member.repository.AddressRepository;
import com.bookworm.order.dto.OrderDtos.BuyAgainItem;
import com.bookworm.order.dto.OrderDtos.CancelOrderRequest;
import com.bookworm.order.dto.OrderDtos.CreateOrderRequest;
import com.bookworm.order.dto.OrderDtos.Order;
import com.bookworm.order.dto.OrderDtos.OrderItem;
import com.bookworm.order.dto.OrderDtos.OrderStatusHistoryEntry;
import com.bookworm.order.dto.OrderDtos.OrderSummary;
import com.bookworm.order.dto.OrderDtos.ReturnItemRequest;
import com.bookworm.order.dto.OrderDtos.ReturnRequest;
import com.bookworm.order.dto.OrderDtos.ReturnRequestCreate;
import com.bookworm.order.repository.CartRepository;
import com.bookworm.order.repository.CartRepository.CartLine;
import com.bookworm.order.repository.OrderRepository;
import com.bookworm.order.repository.OrderRepository.NewOrderItem;
import com.bookworm.order.repository.OrderRepository.OrderRow;
import com.bookworm.order.repository.OrderRepository.ReturnItemRow;
import com.bookworm.order.service.CartService.Priced;
import com.bookworm.order.service.OrderStateMachine.OrderStatus;
import com.bookworm.payment.service.PaymentService;
import com.bookworm.security.AuthUser;
import com.bookworm.security.CurrentUser;
import com.bookworm.shipping.dto.ShippingDtos.Shipment;
import com.bookworm.shipping.repository.ShippingRepository;
import com.bookworm.shipping.service.ShippingService;
import com.bookworm.store.repository.StoreRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Order creation, queries, cancellation, returns and Buy It Again. */
@Service
public class OrderService {

    private static final Set<String> NOT_RETURNABLE_FORMATS = Set.of("EBOOK", "AUDIOBOOK");

    private final OrderRepository orders;
    private final CartRepository carts;
    private final CartService cartService;
    private final CatalogRepository catalogRepo;
    private final CatalogService catalog;
    private final Entitlements entitlements;
    private final RecommendationRepository history;
    private final AddressRepository addresses;
    private final ShippingRepository shippingRepo;
    private final ShippingService shipping;
    private final StoreRepository stores;
    private final PaymentService payments;
    private final OrderLifecycle lifecycle;
    private final AppProperties props;
    private final Clock clock;

    public OrderService(OrderRepository orders, CartRepository carts, CartService cartService,
                        CatalogRepository catalogRepo, CatalogService catalog, Entitlements entitlements,
                        RecommendationRepository history, AddressRepository addresses,
                        ShippingRepository shippingRepo, ShippingService shipping, StoreRepository stores,
                        PaymentService payments, OrderLifecycle lifecycle, AppProperties props, Clock clock) {
        this.orders = orders;
        this.carts = carts;
        this.cartService = cartService;
        this.catalogRepo = catalogRepo;
        this.catalog = catalog;
        this.entitlements = entitlements;
        this.history = history;
        this.addresses = addresses;
        this.shippingRepo = shippingRepo;
        this.shipping = shipping;
        this.stores = stores;
        this.payments = payments;
        this.lifecycle = lifecycle;
        this.props = props;
        this.clock = clock;
    }

    // ------------------------------------------------------------------- create

    /** Snapshots the cart into a PENDING_PAYMENT order. The cart is emptied only when the payment succeeds. */
    @Transactional
    public Order create(CreateOrderRequest r) {
        AuthUser user = CurrentUser.session();
        Address address = addresses.findActive(r.addressId(), user.memberId())
                .orElseThrow(() -> ApiException.notFound("Address", r.addressId()));
        long cartId = carts.cartId(user.memberId());
        List<CartLine> lines = carts.lines(cartId);
        if (lines.isEmpty()) {
            throw ApiException.unprocessable("CART_EMPTY", "The cart is empty");
        }
        Set<String> ents = entitlements.current();
        Map<Long, ProductRow> products = CatalogRepository.byId(catalogRepo.findVisibleByIds(
                lines.stream().map(CartLine::productId).toList(), ents));
        List<NewOrderItem> items = new ArrayList<>();
        for (CartLine l : lines) {
            ProductRow p = products.get(l.productId());
            if (p == null) {
                throw ApiException.conflict("ITEM_UNAVAILABLE", "A book in the cart is no longer available");
            }
            if (!p.available() || (p.stockQty() != null && l.quantity() > p.stockQty())) {
                throw ApiException.conflict("OUT_OF_STOCK", "'" + p.title() + "' is out of stock");
            }
            items.add(new NewOrderItem(p.id(), p.title(), l.quantity(), p.price(),
                    Money.round(p.price().multiply(BigDecimal.valueOf(l.quantity())))));
        }
        Priced priced = cartService.price(cartId, lines);
        long storeId = stores.primaryStore().id();
        String datePart = LocalDate.now(clock).format(DateTimeFormatter.BASIC_ISO_DATE);
        long id = orders.insert(user.memberId(), storeId, address.id(),
                priced.coupon() == null ? null : priced.coupon().id(), stores.primaryStore().currency(),
                priced.pricing().subtotal(), priced.pricing().taxAmount(), priced.pricing().couponDiscount(),
                priced.pricing().totalAmount(), datePart);
        orders.insertItems(id, items);
        lifecycle.placed(id, user.memberId());
        return toOrder(orders.findOwned(id, user.memberId()).orElseThrow());
    }

    // ------------------------------------------------------------------ queries

    @Transactional(readOnly = true)
    public Order get(long orderId) {
        return toOrder(owned(orderId));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummary> list(String status, Integer page, Integer size) {
        AuthUser user = CurrentUser.session();
        Paging p = Paging.of(page, size);
        String filter = null;
        if (status != null && !status.isBlank()) {
            try {
                filter = OrderStatus.valueOf(status).name();
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("Request validation failed",
                        List.of(new ErrorDetail("status", "must be one of " + List.of(OrderStatus.values()))));
            }
        }
        List<OrderRow> rows = orders.listOwned(user.memberId(), filter, p.offset(), p.size());
        Map<Long, List<OrderItem>> items = orders.itemsByOrders(rows.stream().map(OrderRow::id).toList());
        List<OrderSummary> content = rows.stream()
                .map(o -> toSummary(o, items.getOrDefault(o.id(), List.of()))).toList();
        return PageResponse.of(content, p.page(), p.size(), orders.countOwned(user.memberId(), filter));
    }

    @Transactional(readOnly = true)
    public List<OrderStatusHistoryEntry> statusHistory(long orderId) {
        owned(orderId);
        return orders.history(orderId);
    }

    private OrderRow owned(long orderId) {
        AuthUser user = CurrentUser.session();
        return orders.findOwned(orderId, user.memberId()).orElseThrow(() -> ApiException.notFound("Order", orderId));
    }

    private OrderSummary toSummary(OrderRow o, List<OrderItem> items) {
        LocalDate deliveryBy = o.shipmentEta() != null ? o.shipmentEta()
                : addresses.findById(o.addressId()).map(a -> shipping.deliveryBy(a.state())).orElse(null);
        return new OrderSummary(o.id(), o.orderNo(), o.status().name(), o.placedAt(), o.currency(),
                items.stream().mapToInt(OrderItem::quantity).sum(), o.totalAmount(), deliveryBy, items);
    }

    private Order toOrder(OrderRow o) {
        List<OrderItem> items = orders.items(o.id());
        OrderSummary s = toSummary(o, items);
        Address address = addresses.findById(o.addressId()).orElseThrow();
        Shipment shipment = shippingRepo.findShipmentByOrder(o.id()).orElse(null);
        return new Order(s.id(), s.orderNo(), s.status(), s.placedAt(), s.currency(), s.itemCount(),
                s.totalAmount(), s.deliveryBy(), items, o.subtotal(), o.couponCode(), o.couponDiscount(),
                o.taxAmount(), 0, address, payments.displayPayment(o).orElse(null), shipment, o.cancelledAt(),
                o.cancelReason());
    }

    // ------------------------------------------------------------------- cancel

    /** Before shipping only. A paid order is refunded, its stock restored and its shipment cancelled. */
    @Transactional
    public Order cancel(long orderId, CancelOrderRequest r) {
        AuthUser user = CurrentUser.session();
        owned(orderId);
        orders.lock(orderId);
        OrderRow order = owned(orderId);
        if (!OrderStateMachine.isCancellable(order.status())) {
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE", "Order is " + order.status() + " and cannot be cancelled");
        }
        String reason = r == null || r.reason() == null || r.reason().isBlank() ? null : r.reason().trim();
        if (order.status() == OrderStatus.CONFIRMED) {
            payments.refundForOrder(order, reason == null ? "Order cancelled" : reason);
            orders.items(orderId).forEach(i -> orders.restoreStock(i.productId(), i.quantity()));
            shipping.cancelShipment(orderId);
            if (order.couponId() != null) {
                orders.decrementCouponUse(order.couponId());
            }
        }
        lifecycle.cancel(order, user.memberId(), reason);
        return toOrder(owned(orderId));
    }

    // ---------------------------------------------------------------- buy again

    @Transactional(readOnly = true)
    public PageResponse<BuyAgainItem> buyAgain(Integer page, Integer size) {
        AuthUser user = CurrentUser.member();
        Paging p = Paging.of(page, size);
        Set<String> ents = entitlements.current();
        List<BuyAgainRow> rows = history.buyAgain(user.memberId(), ents, p.offset(), p.size());
        Map<Long, ProductSummary> products = catalog.summariesById(rows.stream().map(BuyAgainRow::productId).toList());
        List<BuyAgainItem> content = rows.stream()
                .map(r -> new BuyAgainItem(products.get(r.productId()), r.lastPurchasedAt(), r.purchaseCount()))
                .toList();
        return PageResponse.of(content, p.page(), p.size(), history.countBuyAgain(user.memberId(), ents));
    }

    // ------------------------------------------------------------------ returns

    /** Registered members, DELIVERED orders, within the store return window; one request row per item. */
    @Transactional
    public List<ReturnRequest> createReturn(long orderId, ReturnRequestCreate r) {
        AuthUser user = CurrentUser.member();
        owned(orderId);
        orders.lock(orderId);
        OrderRow order = owned(orderId);
        if (order.status() != OrderStatus.DELIVERED) {
            throw ApiException.conflict("ORDER_NOT_RETURNABLE", "Only delivered orders can be returned");
        }
        int windowDays = stores.returnWindowDays(order.storeId());
        Instant deliveredAt = shippingRepo.findShipmentByOrder(orderId).map(Shipment::deliveredAt)
                .orElse(order.placedAt());
        if (deliveredAt == null) {
            deliveredAt = order.placedAt();
        }
        if (Instant.now(clock).isAfter(deliveredAt.plus(Duration.ofDays(windowDays)))) {
            throw ApiException.unprocessable("RETURN_WINDOW_EXPIRED",
                    "The " + windowDays + "-day return window has expired");
        }
        String status = props.returns().autoApprove() ? "APPROVED" : "REQUESTED";
        List<ReturnRequest> created = new ArrayList<>();
        for (ReturnItemRequest item : r.items()) {
            ReturnItemRow row = orders.findReturnItem(orderId, item.orderItemId()).orElseThrow(
                    () -> ApiException.notFound("Order item", item.orderItemId()));
            if (NOT_RETURNABLE_FORMATS.contains(row.format())) {
                throw ApiException.unprocessable("ITEM_NOT_RETURNABLE", "Digital items cannot be returned");
            }
            if (item.quantity() > row.orderedQuantity() - orders.returnedQuantity(row.orderItemId())) {
                throw ApiException.unprocessable("RETURN_QUANTITY_EXCEEDED",
                        "Return quantity exceeds the quantity ordered and not yet returned");
            }
            long id = orders.insertReturnRequest(orderId, row.orderItemId(), item.quantity(), r.reason().trim(), status);
            if ("APPROVED".equals(status)) {
                shipping.scheduleReturnShipment(id, orderId);
            }
            created.add(orders.findReturnRequest(id).orElseThrow());
        }
        lifecycle.transition(order, OrderStatus.RETURN_REQUESTED, user.memberId(), "Return requested");
        return created;
    }

    @Transactional(readOnly = true)
    public List<ReturnRequest> listReturns(long orderId) {
        CurrentUser.member();
        owned(orderId);
        return orders.returnRequests(orderId);
    }
}
