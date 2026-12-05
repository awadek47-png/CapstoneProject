package com.bookworm.order.repository;

import com.bookworm.common.Rows;
import com.bookworm.order.service.PricingCalculator.CouponTerms;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CartRepository {

    public record CartLine(long id, long productId, int quantity) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public CartRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The member's cart id, created on first use (registered members and guests get one at sign-up). */
    public long cartId(long memberId) {
        jdbc.update("INSERT INTO cart (member_id) VALUES (:m) ON CONFLICT DO NOTHING",
                new MapSqlParameterSource("m", memberId));
        return jdbc.queryForObject("SELECT id FROM cart WHERE member_id = :m",
                new MapSqlParameterSource("m", memberId), Long.class);
    }

    public List<CartLine> lines(long cartId) {
        return jdbc.query("SELECT id, product_id, quantity FROM cart_item WHERE cart_id = :c ORDER BY id",
                new MapSqlParameterSource("c", cartId),
                (rs, i) -> new CartLine(rs.getLong(1), rs.getLong(2), rs.getInt(3)));
    }

    public Optional<CartLine> findLine(long cartId, long itemId) {
        return jdbc.query("SELECT id, product_id, quantity FROM cart_item WHERE cart_id = :c AND id = :i",
                new MapSqlParameterSource("c", cartId).addValue("i", itemId),
                (rs, i) -> new CartLine(rs.getLong(1), rs.getLong(2), rs.getInt(3))).stream().findFirst();
    }

    /** Adds a line or merges the quantity into the existing one (capped at 99). */
    public void addOrMerge(long cartId, long productId, int quantity) {
        jdbc.update("""
                INSERT INTO cart_item (cart_id, product_id, quantity) VALUES (:c, :p, LEAST(:q, 99))
                ON CONFLICT (cart_id, product_id)
                DO UPDATE SET quantity = LEAST(cart_item.quantity + :q, 99), updated_at = now()""",
                new MapSqlParameterSource("c", cartId).addValue("p", productId).addValue("q", quantity));
        touch(cartId);
    }

    public void setQuantity(long itemId, int quantity) {
        jdbc.update("UPDATE cart_item SET quantity = :q, updated_at = now() WHERE id = :i",
                new MapSqlParameterSource("i", itemId).addValue("q", quantity));
    }

    public void deleteLine(long cartId, long itemId) {
        jdbc.update("DELETE FROM cart_item WHERE cart_id = :c AND id = :i",
                new MapSqlParameterSource("c", cartId).addValue("i", itemId));
        touch(cartId);
    }

    public void clear(long cartId) {
        jdbc.update("DELETE FROM cart_item WHERE cart_id = :c", new MapSqlParameterSource("c", cartId));
        jdbc.update("UPDATE cart SET coupon_id = NULL, updated_at = now() WHERE id = :c",
                new MapSqlParameterSource("c", cartId));
    }

    private void touch(long cartId) {
        jdbc.update("UPDATE cart SET updated_at = now() WHERE id = :c", new MapSqlParameterSource("c", cartId));
    }

    // ------------------------------------------------------------------- coupon

    public void setCoupon(long cartId, Long couponId) {
        jdbc.update("UPDATE cart SET coupon_id = :k, updated_at = now() WHERE id = :c",
                new MapSqlParameterSource("c", cartId).addValue("k", couponId));
    }

    /** The coupon currently applied to the cart, if any. */
    public Optional<CouponTerms> appliedCoupon(long cartId) {
        return jdbc.query(COUPON_SELECT + " JOIN cart ca ON ca.coupon_id = c.id WHERE ca.id = :c",
                new MapSqlParameterSource("c", cartId), (rs, i) -> coupon(rs)).stream().findFirst();
    }

    public Optional<CouponTerms> findCoupon(String upperCode) {
        return jdbc.query(COUPON_SELECT + " WHERE c.code = :code", new MapSqlParameterSource("code", upperCode),
                (rs, i) -> coupon(rs)).stream().findFirst();
    }

    private static final String COUPON_SELECT = """
            SELECT c.id, c.code, c.discount_type, c.discount_value, c.max_discount, c.min_order_amount, c.valid_from,
                   c.valid_to, c.usage_limit, c.used_count, c.is_active FROM coupon c""";

    private static CouponTerms coupon(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CouponTerms(rs.getLong("id"), rs.getString("code"), rs.getString("discount_type"),
                rs.getBigDecimal("discount_value"), rs.getBigDecimal("max_discount"),
                rs.getBigDecimal("min_order_amount"), Rows.instant(rs, "valid_from"), Rows.instant(rs, "valid_to"),
                Rows.intOrNull(rs, "usage_limit"), rs.getInt("used_count"), rs.getBoolean("is_active"));
    }
}
