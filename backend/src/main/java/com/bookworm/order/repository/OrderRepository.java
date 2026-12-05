package com.bookworm.order.repository;

import com.bookworm.common.Rows;
import com.bookworm.order.dto.OrderDtos.OrderItem;
import com.bookworm.order.dto.OrderDtos.OrderStatusHistoryEntry;
import com.bookworm.order.dto.OrderDtos.ReturnRequest;
import com.bookworm.order.service.OrderStateMachine.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {

    public record OrderRow(long id, String orderNo, long memberId, long storeId, long addressId, Long couponId,
                           String couponCode, OrderStatus status, String currency, BigDecimal subtotal,
                           BigDecimal taxAmount, BigDecimal couponDiscount, BigDecimal totalAmount,
                           Instant placedAt, Instant cancelledAt, String cancelReason, Instant updatedAt,
                           LocalDate shipmentEta) {
    }

    public record NewOrderItem(long productId, String title, int quantity, BigDecimal unitPrice,
                               BigDecimal lineTotal) {
    }

    public record ReturnItemRow(long orderItemId, long productId, int orderedQuantity, BigDecimal unitPrice,
                                String format) {
    }

    private static final String SELECT = """
            SELECT o.id, o.order_no, o.member_id, o.store_id, o.shipping_address_id, o.coupon_id, c.code AS coupon_code,
                   o.status, o.currency, o.subtotal, o.tax_amount, o.coupon_discount, o.total_amount, o.placed_at,
                   o.cancelled_at, o.cancel_reason, o.updated_at, s.estimated_delivery_date AS eta
            FROM orders o LEFT JOIN coupon c ON c.id = o.coupon_id LEFT JOIN shipment s ON s.order_id = o.id""";

    private static final RowMapper<OrderRow> ORDER = (rs, i) -> new OrderRow(rs.getLong("id"),
            rs.getString("order_no"), rs.getLong("member_id"), rs.getLong("store_id"),
            rs.getLong("shipping_address_id"), Rows.longOrNull(rs, "coupon_id"), rs.getString("coupon_code"),
            OrderStatus.valueOf(rs.getString("status")), rs.getString("currency").trim(),
            rs.getBigDecimal("subtotal"), rs.getBigDecimal("tax_amount"), rs.getBigDecimal("coupon_discount"),
            rs.getBigDecimal("total_amount"), Rows.instant(rs, "placed_at"), Rows.instant(rs, "cancelled_at"),
            rs.getString("cancel_reason"), Rows.instant(rs, "updated_at"), Rows.date(rs, "eta"));

    private final NamedParameterJdbcTemplate jdbc;

    public OrderRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------- orders

    public Optional<OrderRow> findOwned(long orderId, long memberId) {
        return jdbc.query(SELECT + " WHERE o.id = :id AND o.member_id = :m",
                new MapSqlParameterSource("id", orderId).addValue("m", memberId), ORDER).stream().findFirst();
    }

    public Optional<OrderRow> findById(long orderId) {
        return jdbc.query(SELECT + " WHERE o.id = :id", new MapSqlParameterSource("id", orderId), ORDER)
                .stream().findFirst();
    }

    /** Locks the order row for the rest of the transaction (payment, cancel and return are serialised per order). */
    public void lock(long orderId) {
        jdbc.query("SELECT id FROM orders WHERE id = :id FOR UPDATE", new MapSqlParameterSource("id", orderId),
                rs -> {
                });
    }

    public long countOwned(long memberId, String status) {
        return jdbc.queryForObject("SELECT count(*) FROM orders WHERE member_id = :m"
                        + (status == null ? "" : " AND status = :s"),
                new MapSqlParameterSource("m", memberId).addValue("s", status), Long.class);
    }

    public List<OrderRow> listOwned(long memberId, String status, int offset, int size) {
        return jdbc.query(SELECT + " WHERE o.member_id = :m" + (status == null ? "" : " AND o.status = :s")
                        + " ORDER BY o.placed_at DESC, o.id DESC LIMIT :limit OFFSET :offset",
                new MapSqlParameterSource("m", memberId).addValue("s", status).addValue("limit", size)
                        .addValue("offset", offset), ORDER);
    }

    /** Inserts the order with a temporary number, then sets {@code BW-yyyymmdd-<id, 6 digits>}. */
    public long insert(long memberId, long storeId, long addressId, Long couponId, String currency,
                       BigDecimal subtotal, BigDecimal tax, BigDecimal discount, BigDecimal total, String datePart) {
        long id = jdbc.queryForObject("""
                INSERT INTO orders (order_no, member_id, store_id, shipping_address_id, coupon_id, status, currency,
                                    subtotal, tax_amount, delivery_charge, coupon_discount, total_amount)
                VALUES ('T' || substr(md5(random()::text), 1, 18), :m, :s, :a, :c, 'PENDING_PAYMENT', :cur,
                        :sub, :tax, 0, :disc, :total) RETURNING id""",
                new MapSqlParameterSource().addValue("m", memberId).addValue("s", storeId)
                        .addValue("a", addressId).addValue("c", couponId).addValue("cur", currency)
                        .addValue("sub", subtotal).addValue("tax", tax).addValue("disc", discount)
                        .addValue("total", total), Long.class);
        jdbc.update("UPDATE orders SET order_no = :no WHERE id = :id", new MapSqlParameterSource("id", id)
                .addValue("no", "BW-" + datePart + "-" + String.format("%06d", id)));
        return id;
    }

    public void insertItems(long orderId, List<NewOrderItem> items) {
        for (NewOrderItem i : items) {
            jdbc.update("""
                    INSERT INTO order_item (order_id, product_id, product_title, quantity, unit_price, line_total)
                    VALUES (:o, :p, :t, :q, :u, :l)""",
                    new MapSqlParameterSource().addValue("o", orderId).addValue("p", i.productId())
                            .addValue("t", i.title()).addValue("q", i.quantity()).addValue("u", i.unitPrice())
                            .addValue("l", i.lineTotal()));
        }
    }

    public List<OrderItem> items(long orderId) {
        return itemsByOrders(List.of(orderId)).getOrDefault(orderId, List.of());
    }

    public Map<Long, List<OrderItem>> itemsByOrders(Collection<Long> orderIds) {
        Map<Long, List<OrderItem>> map = new HashMap<>();
        if (orderIds.isEmpty()) {
            return map;
        }
        jdbc.query("""
                SELECT id, order_id, product_id, product_title, quantity, unit_price, line_total FROM order_item
                WHERE order_id IN (:ids) ORDER BY order_id, id""",
                new MapSqlParameterSource("ids", List.copyOf(orderIds)), rs -> {
                    map.computeIfAbsent(rs.getLong("order_id"), k -> new ArrayList<>()).add(new OrderItem(
                            rs.getLong("id"), rs.getLong("product_id"), rs.getString("product_title"),
                            rs.getInt("quantity"), rs.getBigDecimal("unit_price"), rs.getBigDecimal("line_total")));
                });
        return map;
    }

    // ------------------------------------------------------------------- status

    public void updateStatus(long orderId, OrderStatus status) {
        jdbc.update("UPDATE orders SET status = :s, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", orderId).addValue("s", status.name()));
    }

    public void markCancelled(long orderId, String reason) {
        jdbc.update("""
                UPDATE orders SET status = 'CANCELLED', cancelled_at = now(), cancel_reason = :r, updated_at = now()
                WHERE id = :id""", new MapSqlParameterSource("id", orderId).addValue("r", reason));
    }

    public void insertHistory(long orderId, OrderStatus from, OrderStatus to, Long changedBy, String note) {
        jdbc.update("""
                INSERT INTO order_status_history (order_id, from_status, to_status, changed_by, note)
                VALUES (:o, :f, :t, :by, :n)""",
                new MapSqlParameterSource().addValue("o", orderId).addValue("f", from == null ? null : from.name())
                        .addValue("t", to.name()).addValue("by", changedBy).addValue("n", note));
    }

    public List<OrderStatusHistoryEntry> history(long orderId) {
        return jdbc.query("""
                SELECT from_status, to_status, note, created_at FROM order_status_history
                WHERE order_id = :o ORDER BY created_at, id""", new MapSqlParameterSource("o", orderId),
                (rs, i) -> new OrderStatusHistoryEntry(rs.getString("from_status"), rs.getString("to_status"),
                        rs.getString("note"), Rows.instant(rs, "created_at")));
    }

    // -------------------------------------------------------------- stock & sales

    /** Atomically takes stock; returns false (nothing changed) when the book is limited and short. */
    public boolean takeStock(long productId, int quantity) {
        return jdbc.update("""
                UPDATE product SET stock_qty = CASE WHEN stock_qty IS NULL THEN NULL ELSE stock_qty - :q END,
                       copies_sold = copies_sold + :q, updated_at = now()
                WHERE id = :id AND (stock_qty IS NULL OR stock_qty >= :q)""",
                new MapSqlParameterSource("id", productId).addValue("q", quantity)) == 1;
    }

    /** Reverses {@link #takeStock} (decline after reservation, cancel, return). */
    public void restoreStock(long productId, int quantity) {
        jdbc.update("""
                UPDATE product SET stock_qty = CASE WHEN stock_qty IS NULL THEN NULL ELSE stock_qty + :q END,
                       copies_sold = GREATEST(copies_sold - :q, 0), updated_at = now()
                WHERE id = :id""", new MapSqlParameterSource("id", productId).addValue("q", quantity));
    }

    public void incrementCouponUse(long couponId) {
        jdbc.update("UPDATE coupon SET used_count = used_count + 1, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", couponId));
    }

    public void decrementCouponUse(long couponId) {
        jdbc.update("UPDATE coupon SET used_count = GREATEST(used_count - 1, 0), updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", couponId));
    }

    // ------------------------------------------------------------------ returns

    public Optional<ReturnItemRow> findReturnItem(long orderId, long orderItemId) {
        return jdbc.query("""
                SELECT oi.id, oi.product_id, oi.quantity, oi.unit_price, p.format
                FROM order_item oi JOIN product p ON p.id = oi.product_id
                WHERE oi.id = :i AND oi.order_id = :o""",
                new MapSqlParameterSource("i", orderItemId).addValue("o", orderId),
                (rs, n) -> new ReturnItemRow(rs.getLong(1), rs.getLong(2), rs.getInt(3), rs.getBigDecimal(4),
                        rs.getString(5))).stream().findFirst();
    }

    /** Quantity of an order item already covered by non-rejected return requests. */
    public int returnedQuantity(long orderItemId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(quantity), 0) FROM return_request
                WHERE order_item_id = :i AND status <> 'REJECTED'""",
                new MapSqlParameterSource("i", orderItemId), Integer.class);
    }

    public long insertReturnRequest(long orderId, long orderItemId, int quantity, String reason, String status) {
        return jdbc.queryForObject("""
                INSERT INTO return_request (order_id, order_item_id, quantity, reason, status)
                VALUES (:o, :i, :q, :r, :s) RETURNING id""",
                new MapSqlParameterSource().addValue("o", orderId).addValue("i", orderItemId)
                        .addValue("q", quantity).addValue("r", reason).addValue("s", status), Long.class);
    }

    public List<ReturnRequest> returnRequests(long orderId) {
        return jdbc.query("""
                SELECT id, order_id, order_item_id, quantity, reason, status, created_at FROM return_request
                WHERE order_id = :o ORDER BY id""", new MapSqlParameterSource("o", orderId), RETURN);
    }

    public Optional<ReturnRequest> findReturnRequest(long id) {
        return jdbc.query("""
                SELECT id, order_id, order_item_id, quantity, reason, status, created_at FROM return_request
                WHERE id = :id""", new MapSqlParameterSource("id", id), RETURN).stream().findFirst();
    }

    private static final RowMapper<ReturnRequest> RETURN = (rs, i) -> new ReturnRequest(rs.getLong("id"),
            rs.getLong("order_id"), rs.getLong("order_item_id"), rs.getInt("quantity"), rs.getString("reason"),
            rs.getString("status"), Rows.instant(rs, "created_at"));

    public boolean returnRequestBelongsTo(long returnRequestId, long memberId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM return_request r JOIN orders o ON o.id = r.order_id
                WHERE r.id = :r AND o.member_id = :m""",
                new MapSqlParameterSource("r", returnRequestId).addValue("m", memberId), Integer.class) > 0;
    }

    public void updateReturnRequestStatus(long id, String status) {
        jdbc.update("UPDATE return_request SET status = :s, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", id).addValue("s", status));
    }

    public void updateReturnShipmentStatus(long returnRequestId, String status) {
        jdbc.update("UPDATE return_shipment SET status = :s, updated_at = now() WHERE return_request_id = :id",
                new MapSqlParameterSource("id", returnRequestId).addValue("s", status));
    }

    /** True when every return request of the order is finished (REFUNDED or REJECTED). */
    public boolean allReturnsFinished(long orderId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM return_request WHERE order_id = :o AND status NOT IN ('REFUNDED', 'REJECTED')""",
                new MapSqlParameterSource("o", orderId), Integer.class) == 0;
    }

    /** Order item (and quantity) of a return request, for stock restore and refund sizing. */
    public Optional<ReturnItemRow> returnRequestItem(long returnRequestId) {
        return jdbc.query("""
                SELECT oi.id, oi.product_id, rr.quantity, oi.unit_price, p.format
                FROM return_request rr JOIN order_item oi ON oi.id = rr.order_item_id
                JOIN product p ON p.id = oi.product_id WHERE rr.id = :r""",
                new MapSqlParameterSource("r", returnRequestId),
                (rs, n) -> new ReturnItemRow(rs.getLong(1), rs.getLong(2), rs.getInt(3), rs.getBigDecimal(4),
                        rs.getString(5))).stream().findFirst();
    }
}
