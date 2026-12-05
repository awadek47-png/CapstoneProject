package com.bookworm.catalog.repository;

import com.bookworm.common.Sql;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Order-history queries behind recommendations, Buy It Again and cart suggestions. */
@Repository
public class RecommendationRepository {

    /** Orders that count as purchases: confirmed, shipped or delivered (not cancelled / returned). */
    public static final String ELIGIBLE_STATUSES = "'CONFIRMED','SHIPPED','DELIVERED'";

    private final NamedParameterJdbcTemplate jdbc;

    public RecommendationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Purchased product id -> total quantity bought across eligible orders. */
    public Map<Long, Integer> purchasedQuantities(long memberId) {
        Map<Long, Integer> map = new HashMap<>();
        jdbc.query("""
                SELECT oi.product_id, SUM(oi.quantity) FROM orders o JOIN order_item oi ON oi.order_id = o.id
                WHERE o.member_id = :m AND o.status IN (""" + ELIGIBLE_STATUSES + """
                ) GROUP BY oi.product_id""", new MapSqlParameterSource("m", memberId),
                rs -> {
                    map.put(rs.getLong(1), rs.getInt(2));
                });
        return map;
    }

    /** Candidate id -> number of distinct orders (of any member) that also contained one of the given books. */
    public Map<Long, Integer> coPurchaseCounts(Collection<Long> purchasedIds, Collection<Long> candidateIds) {
        Map<Long, Integer> map = new HashMap<>();
        if (purchasedIds.isEmpty() || candidateIds.isEmpty()) {
            return map;
        }
        jdbc.query("""
                SELECT other.product_id, count(DISTINCT other.order_id)
                FROM order_item mine
                JOIN order_item other ON other.order_id = mine.order_id AND other.product_id <> mine.product_id
                JOIN orders o ON o.id = mine.order_id
                WHERE mine.product_id IN (:mine) AND other.product_id IN (:cands)
                  AND o.status IN (""" + ELIGIBLE_STATUSES + """
                ) GROUP BY other.product_id""",
                new MapSqlParameterSource("mine", Sql.ids(purchasedIds)).addValue("cands", Sql.ids(candidateIds)),
                rs -> {
                    map.put(rs.getLong(1), rs.getInt(2));
                });
        return map;
    }

    public record BuyAgainRow(long productId, java.time.Instant lastPurchasedAt, int purchaseCount) {
    }

    /** Buy It Again is limited to books that are active and in a catalog the caller is entitled to. */
    private static final String BUY_AGAIN_FROM = """
            FROM orders o JOIN order_item oi ON oi.order_id = o.id
            JOIN product p ON p.id = oi.product_id JOIN catalog c ON c.id = p.catalog_id
            WHERE o.member_id = :m AND o.status IN (""" + ELIGIBLE_STATUSES + ") AND " + CatalogRepository.VISIBLE;

    public long countBuyAgain(long memberId, Collection<String> ents) {
        return jdbc.queryForObject("SELECT count(DISTINCT oi.product_id) " + BUY_AGAIN_FROM,
                new MapSqlParameterSource("m", memberId).addValue("ents", Sql.strings(ents)), Long.class);
    }

    /** Distinct purchased books, most recently bought first. */
    public List<BuyAgainRow> buyAgain(long memberId, Collection<String> ents, int offset, int size) {
        return jdbc.query("SELECT oi.product_id, MAX(o.placed_at) AS last_at, SUM(oi.quantity) AS cnt "
                + BUY_AGAIN_FROM + " GROUP BY oi.product_id ORDER BY last_at DESC, oi.product_id"
                + " LIMIT :limit OFFSET :offset",
                new MapSqlParameterSource("m", memberId).addValue("ents", Sql.strings(ents))
                        .addValue("limit", size).addValue("offset", offset),
                (rs, i) -> new BuyAgainRow(rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getInt(3)));
    }
}
