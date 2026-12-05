package com.bookworm.shipping.repository;

import com.bookworm.common.Rows;
import com.bookworm.shipping.dto.ShippingDtos.ReturnShipment;
import com.bookworm.shipping.dto.ShippingDtos.Shipment;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ShippingRepository {

    /** Matching rate: {@code state} is null when the default rate applied. */
    public record Rate(String state, int etaDays) {
    }

    private static final RowMapper<Shipment> SHIPMENT = (rs, i) -> new Shipment(rs.getLong("id"),
            rs.getLong("order_id"), rs.getString("status"), rs.getString("carrier"), rs.getString("tracking_no"), 0,
            Rows.date(rs, "estimated_delivery_date"), Rows.instant(rs, "shipped_at"),
            Rows.instant(rs, "delivered_at"));

    private static final RowMapper<ReturnShipment> RETURN_SHIPMENT = (rs, i) -> new ReturnShipment(rs.getLong("id"),
            rs.getLong("return_request_id"), rs.getLong("shipment_id"), rs.getString("status"),
            rs.getString("carrier"), rs.getString("tracking_no"));

    private final NamedParameterJdbcTemplate jdbc;

    public ShippingRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Active rate of the destination state (case-insensitive), else the default rate (state NULL). */
    public Optional<Rate> findRate(long storeId, String state) {
        return jdbc.query("""
                SELECT destination_state, eta_days FROM shipment_rate
                WHERE store_id = :s AND is_active
                  AND (destination_state IS NULL OR lower(destination_state) = lower(:st))
                ORDER BY (destination_state IS NULL) LIMIT 1""",
                new MapSqlParameterSource("s", storeId).addValue("st", state == null ? "" : state.trim()),
                (rs, i) -> new Rate(rs.getString(1), rs.getInt(2))).stream().findFirst();
    }

    public long insertShipment(long orderId, String carrier, String trackingNo, LocalDate eta) {
        return jdbc.queryForObject("""
                INSERT INTO shipment (order_id, status, carrier, tracking_no, estimated_delivery_date)
                VALUES (:o, 'PENDING', :c, :t, :eta) RETURNING id""",
                new MapSqlParameterSource().addValue("o", orderId).addValue("c", carrier).addValue("t", trackingNo)
                        .addValue("eta", eta), Long.class);
    }

    public Optional<Shipment> findShipmentByOrder(long orderId) {
        return jdbc.query("SELECT * FROM shipment WHERE order_id = :o", new MapSqlParameterSource("o", orderId),
                SHIPMENT).stream().findFirst();
    }

    public void cancelShipment(long orderId) {
        jdbc.update("UPDATE shipment SET status = 'CANCELLED', updated_at = now() WHERE order_id = :o",
                new MapSqlParameterSource("o", orderId));
    }

    public long insertReturnShipment(long returnRequestId, long shipmentId, String carrier, String trackingNo) {
        return jdbc.queryForObject("""
                INSERT INTO return_shipment (return_request_id, shipment_id, status, carrier, tracking_no)
                VALUES (:r, :s, 'SCHEDULED', :c, :t) RETURNING id""",
                new MapSqlParameterSource().addValue("r", returnRequestId).addValue("s", shipmentId)
                        .addValue("c", carrier).addValue("t", trackingNo), Long.class);
    }

    public Optional<ReturnShipment> findReturnShipment(long returnRequestId) {
        return jdbc.query("SELECT * FROM return_shipment WHERE return_request_id = :r",
                new MapSqlParameterSource("r", returnRequestId), RETURN_SHIPMENT).stream().findFirst();
    }
}
