package com.bookworm;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** Seeded demo member, Buy It Again, wallet payment/refund, returns, admin refunds and role enforcement. */
class MemberFlowIT extends AbstractApiIT {

    private JsonNode ok(MvcResult r, int status) throws Exception {
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        return body(r);
    }

    private void expectError(MvcResult r, int status, String code) throws Exception {
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        assertThat(body(r).get("code").asText()).isEqualTo(code);
    }

    private BigDecimal wallet(String token) throws Exception {
        return ok(get(token, "/wallet"), 200).get("balance").decimalValue();
    }

    @Test
    void demoUserCanLoginAndSeesProfile() throws Exception {
        MvcResult r = post(null, "/auth/login", Map.of("email", "demo@bookworm.test", "password", "Demo@1234"));
        JsonNode auth = ok(r, 200);
        assertThat(auth.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(auth.get("member").get("email").asText()).isEqualTo("demo@bookworm.test");
        assertThat(auth.get("member").get("isGuest").asBoolean()).isFalse();
        String t = auth.get("accessToken").asText();
        assertThat(ok(get(t, "/members/me"), 200).get("email").asText()).isEqualTo("demo@bookworm.test");
        assertThat(ok(get(t, "/members/me/addresses"), 200).size()).isGreaterThanOrEqualTo(1);

        expectError(post(null, "/auth/login", Map.of("email", "demo@bookworm.test", "password", "wrong")), 401,
                "INVALID_CREDENTIALS");
    }

    @Test
    void logoutInvalidatesTheToken() throws Exception {
        String t = registerMember();
        ok(get(t, "/cart"), 200);
        assertThat(post(t, "/auth/logout", null).getResponse().getStatus()).isEqualTo(204);
        expectError(get(t, "/cart"), 401, "UNAUTHORIZED");
    }

    @Test
    void registerRejectsDuplicateEmail() throws Exception {
        String email = unique("dup") + "@example.com";
        Map<String, Object> req = Map.of("email", email, "password", "Passw0rd!x", "firstName", "A", "lastName", "B");
        ok(post(null, "/auth/register", req), 201);
        expectError(post(null, "/auth/register", req), 409, "EMAIL_ALREADY_REGISTERED");
    }

    @Test
    void buyAgainListsPastPurchasesAndRefillsTheCart() throws Exception {
        String t = login("demo@bookworm.test", "Demo@1234");
        JsonNode page = ok(get(t, "/orders/buy-again?size=50"), 200);
        assertThat(page.get("totalElements").asInt()).isGreaterThan(0);
        JsonNode first = page.get("content").get(0);
        assertThat(first.get("product").get("id").asLong()).isPositive();
        assertThat(first.get("purchaseCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(first.has("lastPurchasedAt")).isTrue();

        JsonNode orders = ok(get(t, "/orders"), 200);
        assertThat(orders.get("totalElements").asInt()).isGreaterThanOrEqualTo(3);
        assertThat(orders.get("content").get(0).get("status").asText()).isEqualTo("DELIVERED");
        long orderId = orders.get("content").get(0).get("id").asLong();

        JsonNode result = ok(post(t, "/cart/items/from-order/" + orderId, null), 200);
        assertThat(result.get("cart").get("itemCount").asInt()).isGreaterThan(0);
        assertThat(result.get("skippedItems").isArray()).isTrue();
        // current price is used, not a stale unit price
        JsonNode line = result.get("cart").get("items").get(0);
        assertThat(line.get("unitPrice").decimalValue()).isEqualByComparingTo(line.get("product").get("price").decimalValue());
        // another member's order is not visible
        String other = registerMember();
        expectError(post(other, "/cart/items/from-order/" + orderId, null), 404, "NOT_FOUND");
        // clean up the demo cart for repeatability
        for (JsonNode item : result.get("cart").get("items")) {
            delete(t, "/cart/items/" + item.get("id").asLong());
        }
    }

    @Test
    void walletPaymentDebitsAndCancellationRefundsTheWallet() throws Exception {
        String t = registerMember();
        long memberId = ok(get(t, "/members/me"), 200).get("id").asLong();
        jdbc.update("UPDATE wallet SET balance = 2000 WHERE member_id = ?", memberId);
        long addressId = createAddress(t, "Maharashtra");
        ok(post(t, "/cart/items", Map.of("productId", 4, "quantity", 1)), 200);
        long orderId = ok(post(t, "/orders", Map.of("addressId", addressId)), 201).get("id").asLong();
        BigDecimal total = ok(get(t, "/orders/" + orderId), 200).get("totalAmount").decimalValue();

        JsonNode paid = ok(pay(t, orderId, "wallet-pay-" + orderId, Map.of("method", "WALLET")), 201);
        assertThat(paid.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(paid.get("instrumentHint").isNull()).isTrue();
        assertThat(wallet(t)).isEqualByComparingTo(new BigDecimal("2000").subtract(total));
        JsonNode txns = ok(get(t, "/wallet/transactions"), 200);
        assertThat(txns.get("content").get(0).get("txnType").asText()).isEqualTo("DEBIT");

        int stockBefore = jdbc.queryForObject("SELECT stock_qty FROM product WHERE id = 4", Integer.class);
        JsonNode cancelled = ok(post(t, "/orders/" + orderId + "/cancel", Map.of("reason", "changed my mind")), 200);
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("changed my mind");
        assertThat(cancelled.get("payment").get("status").asText()).isEqualTo("REFUNDED");
        assertThat(wallet(t)).isEqualByComparingTo("2000.00");
        assertThat(ok(get(t, "/wallet/transactions"), 200).get("content").get(0).get("txnType").asText())
                .isEqualTo("REFUND");
        assertThat(jdbc.queryForObject("SELECT stock_qty FROM product WHERE id = 4", Integer.class))
                .isEqualTo(stockBefore + 1);
        expectError(post(t, "/orders/" + orderId + "/cancel", Map.of()), 409, "ORDER_NOT_CANCELLABLE");
    }

    @Test
    void walletPaymentWithTooLowBalanceIsRejected() throws Exception {
        String t = registerMember(); // new wallets start at 0
        long addressId = createAddress(t, "Karnataka");
        ok(post(t, "/cart/items", Map.of("productId", 3, "quantity", 1)), 200);
        long orderId = ok(post(t, "/orders", Map.of("addressId", addressId)), 201).get("id").asLong();
        expectError(pay(t, orderId, "wallet-low-" + orderId, Map.of("method", "WALLET")), 422,
                "INSUFFICIENT_WALLET_BALANCE");
        assertThat(ok(get(t, "/orders/" + orderId), 200).get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment WHERE order_id = ?", Integer.class, orderId))
                .isZero(); // the failed attempt rolled back completely
    }

    @Test
    void pendingOrderCanBeCancelledWithoutRefund() throws Exception {
        String t = guestToken();
        long addressId = createAddress(t, "Delhi");
        ok(post(t, "/cart/items", Map.of("productId", 4, "quantity", 1)), 200);
        long orderId = ok(post(t, "/orders", Map.of("addressId", addressId)), 201).get("id").asLong();
        JsonNode cancelled = ok(post(t, "/orders/" + orderId + "/cancel", null), 200);
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelledAt").isNull()).isFalse();
        expectError(pay(t, orderId, "pay-cancelled-" + orderId, goodCard()), 409, "ORDER_NOT_PAYABLE");
    }

    @Test
    void ordersOfOtherMembersAreNotVisible() throws Exception {
        String a = registerMember();
        String b = registerMember();
        long addressId = createAddress(a, "Karnataka");
        ok(post(a, "/cart/items", Map.of("productId", 5, "quantity", 1)), 200);
        long orderId = ok(post(a, "/orders", Map.of("addressId", addressId)), 201).get("id").asLong();
        expectError(get(b, "/orders/" + orderId), 404, "NOT_FOUND");
        expectError(post(b, "/orders/" + orderId + "/cancel", null), 404, "NOT_FOUND");
        expectError(pay(b, orderId, "steal-" + orderId + "-key", goodCard()), 404, "NOT_FOUND");
    }

    @Test
    void returnsRequireADeliveredOrderInsideTheWindow() throws Exception {
        String t = registerMember();
        long memberId = ok(get(t, "/members/me"), 200).get("id").asLong();
        long addressId = createAddress(t, "Karnataka");
        ok(post(t, "/cart/items", Map.of("productId", 6, "quantity", 2)), 200);
        long orderId = ok(post(t, "/orders", Map.of("addressId", addressId)), 201).get("id").asLong();
        ok(pay(t, orderId, "return-pay-" + orderId, goodCard()), 201);
        long itemId = ok(get(t, "/orders/" + orderId), 200).get("items").get(0).get("id").asLong();
        Map<String, Object> req = Map.of("reason", "Damaged cover", "items",
                List.of(Map.of("orderItemId", itemId, "quantity", 1)));

        // not delivered yet
        expectError(post(t, "/orders/" + orderId + "/returns", req), 409, "ORDER_NOT_RETURNABLE");

        // deliver (no endpoint for carriers in the contract, so simulate it in the DB)
        jdbc.update("UPDATE orders SET status = 'DELIVERED' WHERE id = ?", orderId);
        jdbc.update("UPDATE shipment SET status = 'DELIVERED', delivered_at = now() WHERE order_id = ?", orderId);

        expectError(post(t, "/orders/" + orderId + "/returns", Map.of("reason", "x", "items",
                List.of(Map.of("orderItemId", itemId, "quantity", 3)))), 422, "RETURN_QUANTITY_EXCEEDED");

        JsonNode created = ok(post(t, "/orders/" + orderId + "/returns", req), 201);
        assertThat(created.size()).isEqualTo(1);
        assertThat(created.get(0).get("status").asText()).isEqualTo("APPROVED");
        assertThat(ok(get(t, "/orders/" + orderId), 200).get("status").asText()).isEqualTo("RETURN_REQUESTED");
        long returnId = created.get(0).get("id").asLong();
        assertThat(ok(get(t, "/returns/" + returnId + "/shipment"), 200).get("status").asText())
                .isEqualTo("SCHEDULED");
        assertThat(ok(get(t, "/orders/" + orderId + "/returns"), 200).size()).isEqualTo(1);

        // the order is RETURN_REQUESTED now: a second request is refused by the state machine
        expectError(post(t, "/orders/" + orderId + "/returns", Map.of("reason", "x", "items",
                List.of(Map.of("orderItemId", itemId, "quantity", 2)))), 409, "ORDER_NOT_RETURNABLE");

        // admin refund completes the return: wallet/gateway refund, stock restored, order RETURNED
        String admin = login("admin@bookworm.test", "Admin@1234");
        long paymentId = ok(get(t, "/orders/" + orderId), 200).get("payment").get("id").asLong();
        BigDecimal unit = ok(get(t, "/orders/" + orderId), 200).get("items").get(0).get("unitPrice").decimalValue();
        JsonNode refund = ok(post(admin, "/payments/" + paymentId + "/refunds",
                Map.of("amount", unit, "reason", "Return accepted", "returnRequestId", returnId)), 201);
        assertThat(refund.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(refund.get("returnRequestId").asLong()).isEqualTo(returnId);
        assertThat(ok(get(t, "/orders/" + orderId), 200).get("status").asText()).isEqualTo("RETURNED");
        assertThat(ok(get(t, "/payments/" + paymentId), 200).get("status").asText()).isEqualTo("PARTIALLY_REFUNDED");
        assertThat(memberId).isPositive();
    }

    @Test
    void refundsAreAdminOnlyAndNeverExceedThePayment() throws Exception {
        String t = registerMember();
        long addressId = createAddress(t, "Karnataka");
        ok(post(t, "/cart/items", Map.of("productId", 7, "quantity", 1)), 200);
        long orderId = ok(post(t, "/orders", Map.of("addressId", addressId)), 201).get("id").asLong();
        long paymentId = ok(pay(t, orderId, "refund-pay-" + orderId, goodCard()), 201).get("id").asLong();
        BigDecimal total = ok(get(t, "/payments/" + paymentId), 200).get("amount").decimalValue();

        expectError(post(t, "/payments/" + paymentId + "/refunds", Map.of("reason", "x")), 403, "ADMIN_REQUIRED");
        String admin = login("admin@bookworm.test", "Admin@1234");
        expectError(post(admin, "/payments/" + paymentId + "/refunds",
                Map.of("amount", total.add(BigDecimal.ONE), "reason", "too much")), 409, "REFUND_EXCEEDS_PAYMENT");
        JsonNode partial = ok(post(admin, "/payments/" + paymentId + "/refunds",
                Map.of("amount", BigDecimal.TEN, "reason", "goodwill")), 201);
        assertThat(partial.get("amount").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(ok(get(admin, "/payments/" + paymentId), 200).get("status").asText())
                .isEqualTo("PARTIALLY_REFUNDED");
        expectError(post(admin, "/payments/" + paymentId + "/refunds",
                Map.of("amount", total, "reason", "again")), 409, "REFUND_EXCEEDS_PAYMENT");
        JsonNode rest = ok(post(admin, "/payments/" + paymentId + "/refunds", Map.of("reason", "rest")), 201);
        assertThat(rest.get("amount").decimalValue()).isEqualByComparingTo(total.subtract(BigDecimal.TEN));
        assertThat(ok(get(admin, "/payments/" + paymentId), 200).get("status").asText()).isEqualTo("REFUNDED");
        // another member cannot read the payment
        expectError(get(registerMember(), "/payments/" + paymentId), 404, "NOT_FOUND");
    }

    @Test
    void adminEndpointsRequireTheAdminRole() throws Exception {
        String member = registerMember();
        String guest = guestToken();
        String admin = login("admin@bookworm.test", "Admin@1234");
        expectError(get(null, "/admin/stores"), 401, "UNAUTHORIZED");
        expectError(get(guest, "/admin/stores"), 403, "ADMIN_REQUIRED");
        expectError(get(member, "/admin/stores"), 403, "ADMIN_REQUIRED");
        assertThat(ok(get(admin, "/admin/stores"), 200).size()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void reviewsUpdateTheRatingAggregates() throws Exception {
        String t = registerMember();
        JsonNode before = ok(get(t, "/products/10"), 200);
        int count = before.get("ratingCount").asInt();
        JsonNode review = ok(post(t, "/products/10/reviews", Map.of("rating", 5, "comment", "Loved it")), 201);
        assertThat(review.get("rating").asInt()).isEqualTo(5);
        JsonNode after = ok(get(t, "/products/10"), 200);
        assertThat(after.get("ratingCount").asInt()).isEqualTo(count + 1);
        expectError(post(t, "/products/10/reviews", Map.of("rating", 4, "comment", "Again")), 409,
                "ALREADY_REVIEWED");
    }

    @Test
    void wishlistIsIdempotent() throws Exception {
        String t = registerMember();
        assertThat(put(t, "/wishlist/items/11", Map.of()).getResponse().getStatus()).isEqualTo(204);
        assertThat(put(t, "/wishlist/items/11", Map.of()).getResponse().getStatus()).isEqualTo(204);
        assertThat(ok(get(t, "/wishlist"), 200).get("items").size()).isEqualTo(1);
        assertThat(delete(t, "/wishlist/items/11").getResponse().getStatus()).isEqualTo(204);
        assertThat(delete(t, "/wishlist/items/11").getResponse().getStatus()).isEqualTo(204);
        assertThat(ok(get(t, "/wishlist"), 200).get("items").size()).isZero();
    }

    @Test
    void editingAnAddressSoftDeletesTheOldOne() throws Exception {
        String t = registerMember();
        long id = createAddress(t, "Karnataka");
        MvcResult r = put(t, "/members/me/addresses/" + id, Map.ofEntries(
                Map.entry("firstName", "Asha"), Map.entry("lastName", "Rao"), Map.entry("line1", "99 New Street"),
                Map.entry("city", "Pune"), Map.entry("state", "Maharashtra"), Map.entry("country", "India"),
                Map.entry("postalCode", "411001"), Map.entry("phone", "9876543210"),
                Map.entry("email", "asha@example.com")));
        JsonNode updated = ok(r, 200);
        assertThat(updated.get("id").asLong()).isNotEqualTo(id);
        assertThat(updated.get("city").asText()).isEqualTo("Pune");
        expectError(get(t, "/members/me/addresses/" + id), 404, "NOT_FOUND");
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM address WHERE id = ?", Boolean.class, id))
                .isTrue();
    }

    @Test
    void searchFiltersSortsAndPaginates() throws Exception {
        JsonNode all = ok(get(null, "/products?size=100"), 200);
        assertThat(all.get("totalElements").asInt()).isEqualTo(31);
        JsonNode byText = ok(get(null, "/products?q=focus"), 200);
        assertThat(byText.get("content").get(0).get("title").asText()).containsIgnoringCase("focus");
        JsonNode page2 = ok(get(null, "/products?size=10&page=1&sort=PRICE_DESC"), 200);
        assertThat(page2.get("page").asInt()).isEqualTo(1);
        assertThat(page2.get("content").size()).isEqualTo(10);
        expectError(get(null, "/products?size=500"), 400, "VALIDATION_FAILED");
        expectError(get(null, "/products?sort=BOGUS"), 400, "VALIDATION_FAILED");
        assertThat(ok(get(null, "/products/1/related?type=CROSS_SELL"), 200).isArray()).isTrue();
        JsonNode detail = ok(get(null, "/products/1"), 200);
        assertThat(detail.has("deliveryBy")).isTrue();
        assertThat(detail.get("authors").size()).isGreaterThan(0);
    }

    @Test
    void cartRecommendationsAndSummaryForTheDemoMember() throws Exception {
        String t = login("demo@bookworm.test", "Demo@1234");
        JsonNode recs = ok(get(t, "/cart/recommendations?limit=5"), 200);
        assertThat(recs.isArray()).isTrue();
        assertThat(recs.size()).isLessThanOrEqualTo(5);
        JsonNode summary = ok(get(t, "/cart/summary"), 200);
        assertThat(summary.get("deliveryCharge").asInt()).isZero();
        assertThat(summary.get("currency").asText()).isEqualTo("INR");
    }
}
