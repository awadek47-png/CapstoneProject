package com.bookworm.member.repository;

import com.bookworm.common.Rows;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class MemberRepository {

    public record MemberRow(long id, String email, String passwordHash, String firstName, String lastName,
                            String phone, boolean guest, String status, Instant createdAt) {
    }

    private static final RowMapper<MemberRow> MAPPER = (rs, i) -> new MemberRow(
            rs.getLong("id"), rs.getString("email"), rs.getString("password_hash"), rs.getString("first_name"),
            rs.getString("last_name"), rs.getString("phone"), rs.getBoolean("is_guest"), rs.getString("status"),
            Rows.instant(rs, "created_at"));

    private final NamedParameterJdbcTemplate jdbc;

    public MemberRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<MemberRow> findByEmail(String email) {
        return jdbc.query("SELECT * FROM member WHERE lower(email) = lower(:email)",
                new MapSqlParameterSource("email", email), MAPPER).stream().findFirst();
    }

    public Optional<MemberRow> findById(long id) {
        return jdbc.query("SELECT * FROM member WHERE id = :id", new MapSqlParameterSource("id", id), MAPPER)
                .stream().findFirst();
    }

    public long insert(String email, String passwordHash, String firstName, String lastName, String phone,
                       boolean guest) {
        return jdbc.queryForObject("""
                INSERT INTO member (email, password_hash, first_name, last_name, phone, is_guest)
                VALUES (:email, :hash, :first, :last, :phone, :guest) RETURNING id""",
                new MapSqlParameterSource().addValue("email", email).addValue("hash", passwordHash)
                        .addValue("first", firstName).addValue("last", lastName).addValue("phone", phone)
                        .addValue("guest", guest), Long.class);
    }

    public void assignRole(long memberId, String roleCode) {
        jdbc.update("""
                INSERT INTO member_role (member_id, role_id) SELECT :m, id FROM role WHERE code = :code
                ON CONFLICT DO NOTHING""", new MapSqlParameterSource("m", memberId).addValue("code", roleCode));
    }

    public List<String> roleCodes(long memberId) {
        return jdbc.queryForList("""
                SELECT r.code FROM member_role mr JOIN role r ON r.id = mr.role_id
                WHERE mr.member_id = :m ORDER BY r.id""", new MapSqlParameterSource("m", memberId), String.class);
    }

    /** Distinct entitlement codes granted through the given role codes. */
    public List<String> entitlementCodes(Collection<String> roleCodes) {
        if (roleCodes.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("""
                SELECT DISTINCT e.code FROM role r
                JOIN role_entitlement re ON re.role_id = r.id
                JOIN entitlement e ON e.id = re.entitlement_id
                WHERE r.code IN (:roles) ORDER BY e.code""",
                new MapSqlParameterSource("roles", List.copyOf(roleCodes)), String.class);
    }

    public Set<String> entitlementSet(Collection<String> roleCodes) {
        return Set.copyOf(entitlementCodes(roleCodes));
    }

    public void ensureCart(long memberId) {
        jdbc.update("INSERT INTO cart (member_id) VALUES (:m) ON CONFLICT DO NOTHING",
                new MapSqlParameterSource("m", memberId));
    }

    public void ensureWallet(long memberId) {
        jdbc.update("INSERT INTO wallet (member_id) VALUES (:m) ON CONFLICT DO NOTHING",
                new MapSqlParameterSource("m", memberId));
    }

    public void ensureWishlist(long memberId) {
        jdbc.update("INSERT INTO wishlist (member_id) VALUES (:m) ON CONFLICT DO NOTHING",
                new MapSqlParameterSource("m", memberId));
    }

    public void updateProfile(long id, String firstName, String lastName, String phone) {
        jdbc.update("""
                UPDATE member SET first_name = :first, last_name = :last, phone = :phone, updated_at = now()
                WHERE id = :id""", new MapSqlParameterSource("id", id).addValue("first", firstName)
                .addValue("last", lastName).addValue("phone", phone));
    }
}
