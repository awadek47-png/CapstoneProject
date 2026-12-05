package com.bookworm;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** The main shopping flow: guest -> browse -> cart -> coupon -> summary -> order -> pay -> success. */
class ShopFlowIT extends AbstractApiIT {

    private static final long BOOK_A = 1; // The Art of Focus, 349.00
    private static final long BOOK_B = 2; // The Art of Learning, 399.00

    private JsonNode ok(MvcResult r, int status) throws Exception {
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        return body(r);
    }

    private void expectError(MvcResult r, int status, String code) throws Exception {
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        JsonNode e = body(r);
        assertThat(e.get("code").asText()).isEqualTo(code);
        assertThat(e.get("message").asText()).isNotBlank();
        assertThat(e.get("details").isArray()).isTrue();
        assertThat(e.get("traceId").asText()).isNotBlank();
    }

    private int stock(long productId) {
        return jdbc.queryForObject("SELECT stock_qty FROM product WHERE id = ?", Integer.class, productId);
    }

    private int sold(long productId) {
        return jdbc.queryForObject("SELECT copies_sold FROM product WHERE id = ?", Integer.class, productId);
    }

    @Test
    void guestCompletesTheWholePurchaseFlow() throws Exception {
        String t = guestToken();

        // browse (public + guest)
        JsonNode home = ok(get(null, "/home"), 200);
        assertThat(home.has("recommended")).isTrue();
        JsonNode search = ok(get(t, "/products?sort=PRICE_ASC&size=5"), 200);
        assertThat(search.get("content").size()).isEqualTo(5);
        assertThat(ok(get(t, "/products/" + BOOK_A), 200).get("title").asText()).isEqualTo("The Art of Focus");

        int stockA = stock(BOOK_A);
        int soldA = sold(BOOK_A);

        // cart + coupon + summary
        ok(post(t, "/cart/items", Map.of("productId", BOOK_A, "quantity", 2)), 200);
        JsonNode cart = ok(post(t, "/cart/items", Map.of("productId", BOOK_B, "quantity", 1)), 200);
        assertThat(cart.get("itemCount").asInt()).isEqualTo(3);

        JsonNode summary = ok(put(t, "/cart/coupon", Map.of("code", "flat100")), 200);
        assertThat(summary.get("subtotal").decimalValue()).isEqualByComparingTo("1097.00");
        assertThat(summary.get("couponCode").asText()).isEqualTo("FLAT100");
        assertThat(summary.get("couponDiscount").decimalValue()).isEqualByComparingTo("100.00");
        assertThat(summary.get("taxRatePct").decimalValue()).isEqualByComparingTo("18.00");
        assertThat(summary.get("taxAmount").decimalValue()).isEqualByComparingTo("179.46");
        assertThat(summary.get("deliveryCharge").asInt()).isZero();
        assertThat(summary.get("totalAmount").decimalValue()).isEqualByComparingTo("1176.46");

        expectError(put(t, "/cart/coupon", Map.of("code", "NOPE")), 422, "COUPON_INVALID");

        // order
        long addressId = createAddress(t, "Karnataka");
        JsonNode withAddress = ok(get(t, "/cart/summary?addressId=" + addressId), 200);
        assertThat(withAddress.get("totalAmount").decimalValue()).isEqualByComparingTo("1176.46");

        JsonNode order = ok(post(t, "/orders", Map.of("addressId", addressId)), 201);
        long orderId = order.get("id").asLong();
        assertThat(order.get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(order.get("orderNo").asText()).matches("BW-\\d{8}-\\d{6}");
        assertThat(order.get("totalAmount").decimalValue()).isEqualByComparingTo("1176.46");
        assertThat(order.get("items").size()).isEqualTo(2);
        assertThat(order.get("payment").isNull()).isTrue();
        assertThat(order.get("shipment").isNull()).isTrue();
        // cart stays until the payment succeeds
        assertThat(ok(get(t, "/cart"), 200).get("itemCount").asInt()).isEqualTo(3);

        // a declined card keeps the order payable
        JsonNode declined = ok(pay(t, orderId, "decline-key-" + orderId, declinedCard()), 201);
        assertThat(declined.get("status").asText()).isEqualTo("FAILED");
        assertThat(declined.get("failureReason").asText()).isEqualTo("Card declined by issuer");
        assertThat(declined.get("orderStatus").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(declined.get("instrumentHint").asText()).isEqualTo("VISA ****0000");
        assertThat(stock(BOOK_A)).isEqualTo(stockA);
        assertThat(ok(get(t, "/cart"), 200).get("itemCount").asInt()).isEqualTo(3);

        // successful payment
        String key = "success-key-" + orderId;
        JsonNode paid = ok(pay(t, orderId, key, goodCard()), 201);
        assertThat(paid.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(paid.get("orderStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(paid.get("amount").decimalValue()).isEqualByComparingTo("1176.46");
        assertThat(paid.get("instrumentHint").asText()).isEqualTo("VISA ****1111");
        assertThat(paid.get("gatewayRef").asText()).startsWith("MOCK-");
        // never any card data in the response
        assertThat(paid.toString()).doesNotContain("4111111111111111").doesNotContain("cvv").doesNotContain("cardNumber");

        // idempotent replay and key misuse
        JsonNode replay = ok(pay(t, orderId, key, goodCard()), 200);
        assertThat(replay.get("id").asLong()).isEqualTo(paid.get("id").asLong());
        expectError(pay(t, orderId, key, Map.of("method", "UPI", "upiId", "asha@okbank")), 409,
                "IDEMPOTENCY_KEY_REUSED");
        expectError(pay(t, orderId, "another-key-" + orderId, goodCard()), 409, "ORDER_NOT_PAYABLE");

        // side effects
        JsonNode confirmed = ok(get(t, "/orders/" + orderId), 200);
        assertThat(confirmed.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(confirmed.get("payment").get("status").asText()).isEqualTo("SUCCESS");
        assertThat(confirmed.get("shipment").get("status").asText()).isEqualTo("PENDING");
        assertThat(confirmed.get("shipment").get("shippingCharge").asInt()).isZero();
        assertThat(confirmed.get("deliveryBy").asText()).isEqualTo(
                confirmed.get("shipment").get("estimatedDeliveryDate").asText());
        assertThat(ok(get(t, "/cart"), 200).get("itemCount").asInt()).isZero();
        assertThat(stock(BOOK_A)).isEqualTo(stockA - 2);
        assertThat(sold(BOOK_A)).isEqualTo(soldA + 2);
        JsonNode history = ok(get(t, "/orders/" + orderId + "/status-history"), 200);
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.get(1).get("toStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(ok(get(t, "/orders/" + orderId + "/shipment"), 200).get("orderId").asLong()).isEqualTo(orderId);
        assertThat(ok(get(t, "/orders?status=CONFIRMED"), 200).get("totalElements").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment WHERE order_id = ? AND status = 'SUCCESS'",
                Integer.class, orderId)).isEqualTo(1);
    }

    @Test
    void guestIsForbiddenFromMemberOnlyFeatures() throws Exception {
        String t = guestToken();
        expectError(get(t, "/wallet"), 403, "GUEST_NOT_ALLOWED");
        expectError(get(t, "/wallet/transactions"), 403, "GUEST_NOT_ALLOWED");
        expectError(get(t, "/wishlist"), 403, "GUEST_NOT_ALLOWED");
        expectError(put(t, "/wishlist/items/" + BOOK_A, Map.of()), 403, "GUEST_NOT_ALLOWED");
        expectError(get(t, "/orders/buy-again"), 403, "GUEST_NOT_ALLOWED");
        expectError(post(t, "/products/" + BOOK_A + "/reviews", Map.of("rating", 5, "comment", "Nice")),
                403, "GUEST_NOT_ALLOWED");
        expectError(post(t, "/orders/1/returns", Map.of("reason", "x", "items",
                List.of(Map.of("orderItemId", 1, "quantity", 1)))), 403, "GUEST_NOT_ALLOWED");
        expectError(get(t, "/orders/1/returns"), 403, "GUEST_NOT_ALLOWED");
        expectError(get(t, "/returns/1/shipment"), 403, "GUEST_NOT_ALLOWED");
    }

    @Test
    void guestCannotPayFromTheWallet() throws Exception {
        String t = guestToken();
        ok(post(t, "/cart/items", Map.of("productId", 9, "quantity", 1)), 200);
        long addressId = createAddress(t, "Delhi");
        long orderId = ok(post(t, "/orders", Map.of("addressId", addressId)), 201).get("id").asLong();
        expectError(pay(t, orderId, "wallet-guest-" + orderId, Map.of("method", "WALLET")), 403,
                "GUEST_NOT_ALLOWED");
    }

    @Test
    void protectedEndpointsNeedAToken() throws Exception {
        expectError(get(null, "/cart"), 401, "UNAUTHORIZED");
        expectError(get(null, "/orders"), 401, "UNAUTHORIZED");
        expectError(get("not-a-token", "/cart"), 401, "UNAUTHORIZED");
        // public / optional-auth endpoints stay open
        ok(get(null, "/stores/1/policies"), 200);
        ok(get(null, "/categories"), 200);
        ok(get(null, "/products?q=focus"), 200);
        assertThat(ok(get(null, "/shipping/estimate?state=Maharashtra"), 200).get("etaDays").asInt()).isEqualTo(2);
    }

    @Test
    void validationAndEmptyCartErrorsUseTheErrorModel() throws Exception {
        String t = registerMember();
        long addressId = createAddress(t, "Karnataka");
        expectError(post(t, "/orders", Map.of("addressId", addressId)), 422, "CART_EMPTY");
        expectError(post(t, "/cart/items", Map.of("quantity", 1)), 400, "VALIDATION_FAILED");
        expectError(post(t, "/cart/items", Map.of("productId", 987654)), 404, "NOT_FOUND");
        expectError(pay(t, 1, "short", Map.of("method", "WALLET")), 400, "VALIDATION_FAILED");
        expectError(post(t, "/auth/register", Map.of("email", "bad")), 400, "VALIDATION_FAILED");
    }

    @Test
    void discountNeverExceedsTheSubtotal() throws Exception {
        String t = guestToken();
        ok(post(t, "/cart/items", Map.of("productId", 9, "quantity", 1)), 200); // 149.00
        JsonNode s = ok(put(t, "/cart/coupon", Map.of("code", "FLAT100")), 200);
        BigDecimal subtotal = s.get("subtotal").decimalValue();
        assertThat(s.get("couponDiscount").decimalValue()).isLessThanOrEqualTo(subtotal);
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("57.82"); // 149 + 8.82 tax on (149-100) - 100
    }
}
