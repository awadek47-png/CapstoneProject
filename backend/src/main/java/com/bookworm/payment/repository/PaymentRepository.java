package com.bookworm.payment.repository;

import com.bookworm.common.Rows;
import com.bookworm.payment.dto.PaymentDtos.Refund;
import com.bookworm.payment.dto.PaymentDtos.WalletTransaction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Payments, refunds and wallet. No card data exists in any of these tables. */
@Repository
public class PaymentRepository {

    public record PaymentRow(long id, long orderId, String method, String status, BigDecimal amount,
                             String currency, String instrumentHint, String gatewayRef, String idempotencyKey,
                             String failureReason, Instant createdAt) {
    }

    public record WalletRow(long id, long memberId, BigDecimal balance, String currency) {
    }

    private static final RowMapper<PaymentRow> PAYMENT = (rs, i) -> new PaymentRow(rs.getLong("id"),
            rs.getLong("order_id"), rs.getString("method"), rs.getString("status"), rs.getBigDecimal("amount"),
            rs.getString("currency").trim(), rs.getString("instrument_hint"), rs.getString("gateway_ref"),
            rs.getString("idempotency_key"), rs.getString("failure_reason"), Rows.instant(rs, "created_at"));

    private static final RowMapper<Refund> REFUND = (rs, i) -> new Refund(rs.getLong("id"),
            rs.getLong("payment_id"), Rows.longOrNull(rs, "return_request_id"), rs.getBigDecimal("amount"),
            rs.getString("status"), rs.getString("reason"), rs.getString("gateway_ref"),
            Rows.instant(rs, "created_at"));

    private final NamedParameterJdbcTemplate jdbc;

    public PaymentRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ----------------------------------------------------------------- payments

    public Optional<PaymentRow> findById(long id) {
        return jdbc.query("SELECT * FROM payment WHERE id = :id", new MapSqlParameterSource("id", id), PAYMENT)
                .stream().findFirst();
    }

    public Optional<PaymentRow> findByIdempotencyKey(String key) {
        return jdbc.query("SELECT * FROM payment WHERE idempotency_key = :k", new MapSqlParameterSource("k", key),
                PAYMENT).stream().findFirst();
    }

    /** Latest successful (or refunded) payment of the order, else the latest attempt. */
    public Optional<PaymentRow> findDisplayPayment(long orderId) {
        return jdbc.query("""
                SELECT * FROM payment WHERE order_id = :o
                ORDER BY (status IN ('SUCCESS', 'PARTIALLY_REFUNDED', 'REFUNDED')) DESC, id DESC LIMIT 1""",
                new MapSqlParameterSource("o", orderId), PAYMENT).stream().findFirst();
    }

    /** The payment that actually collected the money (at most one per order, see uq_payment_one_success). */
    public Optional<PaymentRow> findPaid(long orderId) {
        return jdbc.query("""
                SELECT * FROM payment WHERE order_id = :o AND status IN ('SUCCESS', 'PARTIALLY_REFUNDED', 'REFUNDED')""",
                new MapSqlParameterSource("o", orderId), PAYMENT).stream().findFirst();
    }

    public long insert(long orderId, String method, String status, BigDecimal amount, String currency,
                       String hint, String gatewayRef, String key, String failureReason) {
        return jdbc.queryForObject("""
                INSERT INTO payment (order_id, method, status, amount, currency, instrument_hint, gateway_ref,
                                     idempotency_key, failure_reason)
                VALUES (:o, :m, :s, :a, :c, :h, :g, :k, :f) RETURNING id""",
                new MapSqlParameterSource().addValue("o", orderId).addValue("m", method).addValue("s", status)
                        .addValue("a", amount).addValue("c", currency).addValue("h", hint)
                        .addValue("g", gatewayRef).addValue("k", key).addValue("f", failureReason), Long.class);
    }

    public void updateStatus(long id, String status) {
        jdbc.update("UPDATE payment SET status = :s, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", id).addValue("s", status));
    }

    // ------------------------------------------------------------------ refunds

    public BigDecimal refundedTotal(long paymentId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM refund WHERE payment_id = :p AND status <> 'FAILED'""",
                new MapSqlParameterSource("p", paymentId), BigDecimal.class);
    }

    public long insertRefund(long paymentId, Long returnRequestId, BigDecimal amount, String status, String reason,
                             String gatewayRef) {
        return jdbc.queryForObject("""
                INSERT INTO refund (payment_id, return_request_id, amount, status, reason, gateway_ref)
                VALUES (:p, :r, :a, :s, :reason, :g) RETURNING id""",
                new MapSqlParameterSource().addValue("p", paymentId).addValue("r", returnRequestId)
                        .addValue("a", amount).addValue("s", status).addValue("reason", reason)
                        .addValue("g", gatewayRef), Long.class);
    }

    public Optional<Refund> findRefund(long id) {
        return jdbc.query("SELECT * FROM refund WHERE id = :id", new MapSqlParameterSource("id", id), REFUND)
                .stream().findFirst();
    }

    public boolean returnRequestRefunded(long returnRequestId) {
        return jdbc.queryForObject("SELECT count(*) FROM refund WHERE return_request_id = :r AND status <> 'FAILED'",
                new MapSqlParameterSource("r", returnRequestId), Integer.class) > 0;
    }

    // ------------------------------------------------------------------- wallet

    public Optional<WalletRow> findWallet(long memberId) {
        return jdbc.query("SELECT id, member_id, balance, currency FROM wallet WHERE member_id = :m",
                new MapSqlParameterSource("m", memberId),
                (rs, i) -> new WalletRow(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3), rs.getString(4).trim()))
                .stream().findFirst();
    }

    /** Debits atomically; returns the new balance, or empty when the balance is insufficient. */
    public Optional<BigDecimal> debit(long walletId, BigDecimal amount) {
        return jdbc.query("""
                UPDATE wallet SET balance = balance - :a, updated_at = now()
                WHERE id = :id AND balance >= :a RETURNING balance""",
                new MapSqlParameterSource("id", walletId).addValue("a", amount), (rs, i) -> rs.getBigDecimal(1))
                .stream().findFirst();
    }

    public BigDecimal credit(long walletId, BigDecimal amount) {
        return jdbc.queryForObject("""
                UPDATE wallet SET balance = balance + :a, updated_at = now() WHERE id = :id RETURNING balance""",
                new MapSqlParameterSource("id", walletId).addValue("a", amount), BigDecimal.class);
    }

    public void insertWalletTxn(long walletId, String type, BigDecimal amount, BigDecimal balanceAfter,
                                Long paymentId, Long refundId) {
        jdbc.update("""
                INSERT INTO wallet_txn (wallet_id, txn_type, amount, balance_after, payment_id, refund_id)
                VALUES (:w, :t, :a, :b, :p, :r)""",
                new MapSqlParameterSource().addValue("w", walletId).addValue("t", type).addValue("a", amount)
                        .addValue("b", balanceAfter).addValue("p", paymentId).addValue("r", refundId));
    }

    public long countWalletTxns(long walletId) {
        return jdbc.queryForObject("SELECT count(*) FROM wallet_txn WHERE wallet_id = :w",
                new MapSqlParameterSource("w", walletId), Long.class);
    }

    public List<WalletTransaction> walletTxns(long walletId, int offset, int size) {
        return jdbc.query("""
                SELECT id, txn_type, amount, balance_after, payment_id, refund_id, created_at FROM wallet_txn
                WHERE wallet_id = :w ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset""",
                new MapSqlParameterSource("w", walletId).addValue("limit", size).addValue("offset", offset),
                (rs, i) -> new WalletTransaction(rs.getLong("id"), rs.getString("txn_type"),
                        rs.getBigDecimal("amount"), rs.getBigDecimal("balance_after"),
                        Rows.longOrNull(rs, "payment_id"), Rows.longOrNull(rs, "refund_id"),
                        Rows.instant(rs, "created_at")));
    }
}
