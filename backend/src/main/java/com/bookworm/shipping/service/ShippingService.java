package com.bookworm.shipping.service;

import com.bookworm.common.ApiException;
import com.bookworm.order.repository.OrderRepository;
import com.bookworm.security.AuthUser;
import com.bookworm.security.CurrentUser;
import com.bookworm.shipping.dto.ShippingDtos.ReturnShipment;
import com.bookworm.shipping.dto.ShippingDtos.Shipment;
import com.bookworm.shipping.dto.ShippingDtos.ShippingEstimate;
import com.bookworm.shipping.repository.ShippingRepository;
import com.bookworm.shipping.repository.ShippingRepository.Rate;
import com.bookworm.store.dto.StoreDtos.Store;
import com.bookworm.store.repository.StoreRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Mock carrier: delivery is always free, the shipment rate only supplies the ETA ("Delivery by"). */
@Service
public class ShippingService {

    static final String CARRIER = "MockExpress";

    /** Best-effort PIN prefix to state lookup (first 2 digits); unknown prefixes fall back to the default rate. */
    private static final Map<String, String> PIN_PREFIX_STATE = new TreeMap<>(Map.ofEntries(
            Map.entry("11", "Delhi"),
            Map.entry("40", "Maharashtra"), Map.entry("41", "Maharashtra"), Map.entry("42", "Maharashtra"),
            Map.entry("43", "Maharashtra"), Map.entry("44", "Maharashtra"),
            Map.entry("56", "Karnataka"), Map.entry("57", "Karnataka"), Map.entry("58", "Karnataka"),
            Map.entry("59", "Karnataka"),
            Map.entry("60", "Tamil Nadu"), Map.entry("61", "Tamil Nadu"), Map.entry("62", "Tamil Nadu"),
            Map.entry("63", "Tamil Nadu"), Map.entry("64", "Tamil Nadu")));

    private final ShippingRepository shipping;
    private final StoreRepository stores;
    private final OrderRepository orders;
    private final Clock clock;

    public ShippingService(ShippingRepository shipping, StoreRepository stores, OrderRepository orders,
                           Clock clock) {
        this.shipping = shipping;
        this.stores = stores;
        this.orders = orders;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ estimate

    /** {@code GET /shipping/estimate}: at least one of state / pincode is required. */
    @Transactional(readOnly = true)
    public ShippingEstimate estimate(String state, String pincode) {
        boolean noState = state == null || state.isBlank();
        boolean noPin = pincode == null || pincode.isBlank();
        if (noState && noPin) {
            throw ApiException.badRequest("state", "state or pincode is required");
        }
        String resolved = noState ? stateForPincode(pincode.trim()) : state.trim();
        Store store = stores.primaryStore();
        Rate rate = rate(store.id(), resolved);
        return new ShippingEstimate(rate.state(), rate.etaDays(), LocalDate.now(clock).plusDays(rate.etaDays()), 0,
                store.currency());
    }

    /** "Delivery by" date for a destination state (null/unknown = default rate). */
    @Transactional(readOnly = true)
    public LocalDate deliveryBy(String state) {
        return LocalDate.now(clock).plusDays(rate(stores.primaryStore().id(), state).etaDays());
    }

    private Rate rate(long storeId, String state) {
        return shipping.findRate(storeId, state)
                .orElseThrow(() -> new IllegalStateException("No shipment rate configured for store " + storeId));
    }

    static String stateForPincode(String pincode) {
        return pincode.length() >= 2 ? PIN_PREFIX_STATE.get(pincode.substring(0, 2)) : null;
    }

    // ------------------------------------------------------------------ shipments

    /** Creates the shipment of a freshly confirmed order (called inside the payment transaction). */
    @Transactional
    public Shipment createShipment(long orderId, long storeId, String destinationState) {
        Rate rate = rate(storeId, destinationState);
        long id = shipping.insertShipment(orderId, CARRIER, "MX" + String.format("%08d", orderId),
                LocalDate.now(clock).plusDays(rate.etaDays()));
        return shipping.findShipmentByOrder(orderId).filter(s -> s.id() == id).orElseThrow();
    }

    @Transactional
    public void cancelShipment(long orderId) {
        shipping.cancelShipment(orderId);
    }

    /** Schedules the pickup of a return request against the order's original shipment. */
    @Transactional
    public ReturnShipment scheduleReturnShipment(long returnRequestId, long orderId) {
        Shipment shipment = shipping.findShipmentByOrder(orderId)
                .orElseThrow(() -> ApiException.notFound("Shipment for order", orderId));
        long id = shipping.insertReturnShipment(returnRequestId, shipment.id(), CARRIER,
                "RX" + String.format("%08d", returnRequestId));
        return new ReturnShipment(id, returnRequestId, shipment.id(), "SCHEDULED", CARRIER,
                "RX" + String.format("%08d", returnRequestId));
    }

    @Transactional(readOnly = true)
    public Shipment orderShipment(long orderId) {
        AuthUser user = CurrentUser.session();
        orders.findOwned(orderId, user.memberId()).orElseThrow(() -> ApiException.notFound("Order", orderId));
        return shipping.findShipmentByOrder(orderId)
                .orElseThrow(() -> ApiException.notFound("Shipment for order", orderId));
    }

    @Transactional(readOnly = true)
    public ReturnShipment returnShipment(long returnRequestId) {
        AuthUser user = CurrentUser.member();
        if (!orders.returnRequestBelongsTo(returnRequestId, user.memberId())) {
            throw ApiException.notFound("Return request", returnRequestId);
        }
        return shipping.findReturnShipment(returnRequestId)
                .orElseThrow(() -> ApiException.notFound("Return shipment for request", returnRequestId));
    }
}
