package com.bookworm.member.repository;

import com.bookworm.member.dto.MemberDtos.Address;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AddressRepository {

    private static final RowMapper<Address> MAPPER = (rs, i) -> new Address(
            rs.getLong("id"), rs.getString("first_name"), rs.getString("last_name"), rs.getString("line1"),
            rs.getString("line2"), rs.getString("city"), rs.getString("state"), rs.getString("country"),
            rs.getString("postal_code"), rs.getString("phone_country_code"), rs.getString("phone"),
            rs.getString("email"), rs.getBoolean("is_default"));

    private final NamedParameterJdbcTemplate jdbc;

    public AddressRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Address> listActive(long memberId) {
        return jdbc.query("""
                SELECT * FROM address WHERE member_id = :m AND deleted_at IS NULL
                ORDER BY is_default DESC, id""", new MapSqlParameterSource("m", memberId), MAPPER);
    }

    /** A non-deleted address of the member. */
    public Optional<Address> findActive(long id, long memberId) {
        return jdbc.query("SELECT * FROM address WHERE id = :id AND member_id = :m AND deleted_at IS NULL",
                new MapSqlParameterSource("id", id).addValue("m", memberId), MAPPER).stream().findFirst();
    }

    /** Any address by id (including soft-deleted ones still referenced by orders). */
    public Optional<Address> findById(long id) {
        return jdbc.query("SELECT * FROM address WHERE id = :id", new MapSqlParameterSource("id", id), MAPPER)
                .stream().findFirst();
    }

    public int countActive(long memberId) {
        return jdbc.queryForObject("SELECT count(*) FROM address WHERE member_id = :m AND deleted_at IS NULL",
                new MapSqlParameterSource("m", memberId), Integer.class);
    }

    public void clearDefault(long memberId) {
        jdbc.update("UPDATE address SET is_default = false, updated_at = now() WHERE member_id = :m AND is_default",
                new MapSqlParameterSource("m", memberId));
    }

    public long insert(long memberId, com.bookworm.member.dto.MemberDtos.AddressRequest r, boolean isDefault) {
        return jdbc.queryForObject("""
                INSERT INTO address (member_id, first_name, last_name, line1, line2, city, state, country,
                                     postal_code, phone_country_code, phone, email, is_default)
                VALUES (:m, :first, :last, :line1, :line2, :city, :state, :country, :postal, :cc, :phone, :email,
                        :def) RETURNING id""",
                new MapSqlParameterSource().addValue("m", memberId).addValue("first", r.firstName())
                        .addValue("last", r.lastName()).addValue("line1", r.line1()).addValue("line2", r.line2())
                        .addValue("city", r.city()).addValue("state", r.state()).addValue("country", r.country())
                        .addValue("postal", r.postalCode())
                        .addValue("cc", r.phoneCountryCode() == null || r.phoneCountryCode().isBlank()
                                ? "+91" : r.phoneCountryCode())
                        .addValue("phone", r.phone()).addValue("email", r.email()).addValue("def", isDefault),
                Long.class);
    }

    public void softDelete(long id) {
        jdbc.update("UPDATE address SET deleted_at = now(), is_default = false, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", id));
    }

}
