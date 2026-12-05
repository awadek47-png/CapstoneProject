package com.bookworm.store.repository;

import com.bookworm.common.Rows;
import com.bookworm.store.dto.StoreDtos.Catalog;
import com.bookworm.store.dto.StoreDtos.Store;
import com.bookworm.store.dto.StoreDtos.StorePolicy;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StoreRepository {

    private static final RowMapper<Store> STORE = (rs, i) -> new Store(rs.getLong("id"), rs.getString("code"),
            rs.getString("name"), rs.getString("currency").trim(), rs.getBigDecimal("tax_rate_pct"),
            rs.getString("status"), Rows.instant(rs, "created_at"));

    private static final RowMapper<StorePolicy> POLICY = (rs, i) -> new StorePolicy(rs.getLong("id"),
            rs.getLong("store_id"), rs.getString("policy_type"), rs.getString("title"), rs.getString("body"),
            Rows.intOrNull(rs, "return_window_days"), rs.getBoolean("is_active"));

    private final NamedParameterJdbcTemplate jdbc;

    public StoreRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // --------------------------------------------------------------------- store

    public List<Store> listStores() {
        return jdbc.query("SELECT * FROM store ORDER BY id", STORE);
    }

    public Optional<Store> findStore(long id) {
        return jdbc.query("SELECT * FROM store WHERE id = :id", new MapSqlParameterSource("id", id), STORE)
                .stream().findFirst();
    }

    /** The single selling store (lowest id); the API has no multi-store checkout. */
    public Store primaryStore() {
        return jdbc.query("SELECT * FROM store WHERE status = 'ACTIVE' ORDER BY id LIMIT 1", STORE)
                .stream().findFirst().orElseThrow(() -> new IllegalStateException("No active store configured"));
    }

    public boolean storeCodeExists(String code) {
        return jdbc.queryForObject("SELECT count(*) FROM store WHERE code = :c",
                new MapSqlParameterSource("c", code), Integer.class) > 0;
    }

    public long insertStore(String code, String name, String currency, BigDecimal taxRatePct) {
        return jdbc.queryForObject("""
                INSERT INTO store (code, name, currency, tax_rate_pct) VALUES (:c, :n, :cur, :t) RETURNING id""",
                new MapSqlParameterSource().addValue("c", code).addValue("n", name).addValue("cur", currency)
                        .addValue("t", taxRatePct), Long.class);
    }

    public void updateStore(long id, String name, BigDecimal taxRatePct, String status) {
        jdbc.update("""
                UPDATE store SET name = :n, tax_rate_pct = :t, status = :s, updated_at = now() WHERE id = :id""",
                new MapSqlParameterSource("id", id).addValue("n", name).addValue("t", taxRatePct)
                        .addValue("s", status));
    }

    // ------------------------------------------------------------------ catalogs

    public List<Catalog> listCatalogs(long storeId) {
        return jdbc.query("SELECT * FROM catalog WHERE store_id = :s ORDER BY id",
                new MapSqlParameterSource("s", storeId), (rs, i) -> catalog(rs.getLong("id"), rs.getLong("store_id"),
                        rs.getString("code"), rs.getString("name"), rs.getBoolean("is_active")));
    }

    public Optional<Catalog> findCatalog(long id) {
        return jdbc.query("SELECT * FROM catalog WHERE id = :id", new MapSqlParameterSource("id", id),
                (rs, i) -> catalog(rs.getLong("id"), rs.getLong("store_id"), rs.getString("code"),
                        rs.getString("name"), rs.getBoolean("is_active"))).stream().findFirst();
    }

    private Catalog catalog(long id, long storeId, String code, String name, boolean active) {
        List<String> ents = jdbc.queryForList("""
                SELECT e.code FROM catalog_entitlement ce JOIN entitlement e ON e.id = ce.entitlement_id
                WHERE ce.catalog_id = :c ORDER BY e.code""", new MapSqlParameterSource("c", id), String.class);
        return new Catalog(id, storeId, code, name, active, ents);
    }

    public boolean catalogCodeExists(long storeId, String code) {
        return jdbc.queryForObject("SELECT count(*) FROM catalog WHERE store_id = :s AND code = :c",
                new MapSqlParameterSource("s", storeId).addValue("c", code), Integer.class) > 0;
    }

    public long insertCatalog(long storeId, String code, String name, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO catalog (store_id, code, name, is_active) VALUES (:s, :c, :n, :a) RETURNING id""",
                new MapSqlParameterSource().addValue("s", storeId).addValue("c", code).addValue("n", name)
                        .addValue("a", active), Long.class);
    }

    public void updateCatalog(long id, String name, boolean active) {
        jdbc.update("UPDATE catalog SET name = :n, is_active = :a, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", id).addValue("n", name).addValue("a", active));
    }

    public void replaceCatalogEntitlements(long catalogId, List<String> codes) {
        jdbc.update("DELETE FROM catalog_entitlement WHERE catalog_id = :c", new MapSqlParameterSource("c", catalogId));
        if (codes.isEmpty()) {
            return;
        }
        jdbc.update("""
                INSERT INTO catalog_entitlement (catalog_id, entitlement_id)
                SELECT :c, id FROM entitlement WHERE code IN (:codes)""",
                new MapSqlParameterSource("c", catalogId).addValue("codes", codes));
    }

    public long countEntitlements(List<String> codes) {
        if (codes.isEmpty()) {
            return 0;
        }
        return jdbc.queryForObject("SELECT count(*) FROM entitlement WHERE code IN (:codes)",
                new MapSqlParameterSource("codes", codes), Long.class);
    }

    // ------------------------------------------------------------------ policies

    public List<StorePolicy> listPolicies(long storeId, boolean activeOnly) {
        return jdbc.query("SELECT * FROM store_policy WHERE store_id = :s"
                        + (activeOnly ? " AND is_active" : "") + " ORDER BY id",
                new MapSqlParameterSource("s", storeId), POLICY);
    }

    public Optional<StorePolicy> findPolicy(long id) {
        return jdbc.query("SELECT * FROM store_policy WHERE id = :id", new MapSqlParameterSource("id", id), POLICY)
                .stream().findFirst();
    }

    public boolean policyExists(long storeId, String type) {
        return jdbc.queryForObject("SELECT count(*) FROM store_policy WHERE store_id = :s AND policy_type = :t",
                new MapSqlParameterSource("s", storeId).addValue("t", type), Integer.class) > 0;
    }

    public long insertPolicy(long storeId, String type, String title, String body, Integer windowDays,
                             boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO store_policy (store_id, policy_type, title, body, return_window_days, is_active)
                VALUES (:s, :t, :title, :body, :w, :a) RETURNING id""",
                new MapSqlParameterSource().addValue("s", storeId).addValue("t", type).addValue("title", title)
                        .addValue("body", body).addValue("w", windowDays).addValue("a", active), Long.class);
    }

    public void updatePolicy(long id, String title, String body, Integer windowDays, boolean active) {
        jdbc.update("""
                UPDATE store_policy SET title = :title, body = :body, return_window_days = :w, is_active = :a,
                updated_at = now() WHERE id = :id""",
                new MapSqlParameterSource("id", id).addValue("title", title).addValue("body", body)
                        .addValue("w", windowDays).addValue("a", active));
    }

    /** Return window (days) of the active RETURN policy of the store; 0 when none is configured. */
    public int returnWindowDays(long storeId) {
        List<Integer> r = jdbc.query("""
                SELECT return_window_days FROM store_policy
                WHERE store_id = :s AND policy_type = 'RETURN' AND is_active""",
                new MapSqlParameterSource("s", storeId), (rs, i) -> rs.getInt(1));
        return r.isEmpty() ? 0 : r.get(0);
    }
}
