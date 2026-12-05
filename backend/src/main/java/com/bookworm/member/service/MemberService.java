package com.bookworm.member.service;

import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import com.bookworm.catalog.service.CatalogService;
import com.bookworm.common.ApiException;
import com.bookworm.member.dto.MemberDtos.Address;
import com.bookworm.member.dto.MemberDtos.AddressRequest;
import com.bookworm.member.dto.MemberDtos.MemberProfile;
import com.bookworm.member.dto.MemberDtos.ProfileUpdateRequest;
import com.bookworm.member.dto.MemberDtos.Wishlist;
import com.bookworm.member.dto.MemberDtos.WishlistItem;
import com.bookworm.member.repository.AddressRepository;
import com.bookworm.member.repository.MemberRepository;
import com.bookworm.member.repository.MemberRepository.MemberRow;
import com.bookworm.security.AuthUser;
import com.bookworm.security.CurrentUser;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profile, saved addresses and wishlist of the current member. */
@Service
public class MemberService {

    private final MemberRepository members;
    private final AddressRepository addresses;
    private final CatalogService catalog;
    private final NamedParameterJdbcTemplate jdbc;

    public MemberService(MemberRepository members, AddressRepository addresses, CatalogService catalog,
                         NamedParameterJdbcTemplate jdbc) {
        this.members = members;
        this.addresses = addresses;
        this.catalog = catalog;
        this.jdbc = jdbc;
    }

    public MemberProfile profile(MemberRow m) {
        List<String> roles = members.roleCodes(m.id());
        return new MemberProfile(m.id(), m.email(), m.firstName(), m.lastName(), m.phone(), m.guest(), roles,
                members.entitlementCodes(roles), m.createdAt());
    }

    @Transactional(readOnly = true)
    public MemberProfile me() {
        AuthUser user = CurrentUser.session();
        return profile(members.findById(user.memberId())
                .orElseThrow(() -> ApiException.unauthorized("UNAUTHORIZED", "Member no longer exists")));
    }

    @Transactional
    public MemberProfile updateMe(ProfileUpdateRequest r) {
        AuthUser user = CurrentUser.member();
        members.updateProfile(user.memberId(), r.firstName().trim(), r.lastName().trim(), r.phone());
        return profile(members.findById(user.memberId()).orElseThrow());
    }

    // ------------------------------------------------------------------ addresses

    @Transactional(readOnly = true)
    public List<Address> listAddresses() {
        return addresses.listActive(CurrentUser.session().memberId());
    }

    @Transactional(readOnly = true)
    public Address getAddress(long id) {
        return addresses.findActive(id, CurrentUser.session().memberId())
                .orElseThrow(() -> ApiException.notFound("Address", id));
    }

    @Transactional
    public Address createAddress(AddressRequest r) {
        long memberId = CurrentUser.session().memberId();
        boolean makeDefault = Boolean.TRUE.equals(r.isDefault()) || addresses.countActive(memberId) == 0;
        if (makeDefault) {
            addresses.clearDefault(memberId);
        }
        return addresses.findById(addresses.insert(memberId, r, makeDefault)).orElseThrow();
    }

    /** Addresses referenced by orders are immutable: update = insert a new row + soft-delete the old one. */
    @Transactional
    public Address updateAddress(long id, AddressRequest r) {
        long memberId = CurrentUser.session().memberId();
        Address old = addresses.findActive(id, memberId).orElseThrow(() -> ApiException.notFound("Address", id));
        boolean makeDefault = r.isDefault() != null ? r.isDefault() : old.isDefault();
        addresses.softDelete(old.id());
        if (makeDefault) {
            addresses.clearDefault(memberId);
        }
        return addresses.findById(addresses.insert(memberId, r, makeDefault)).orElseThrow();
    }

    @Transactional
    public void deleteAddress(long id) {
        long memberId = CurrentUser.session().memberId();
        Address a = addresses.findActive(id, memberId).orElseThrow(() -> ApiException.notFound("Address", id));
        addresses.softDelete(a.id());
    }

    // ------------------------------------------------------------------- wishlist

    @Transactional(readOnly = true)
    public Wishlist wishlist() {
        long memberId = CurrentUser.member().memberId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT wi.product_id, wi.created_at FROM wishlist w
                JOIN wishlist_item wi ON wi.wishlist_id = w.id
                WHERE w.member_id = :m ORDER BY wi.created_at DESC, wi.product_id""",
                new MapSqlParameterSource("m", memberId));
        List<Long> ids = rows.stream().map(r -> ((Number) r.get("product_id")).longValue()).toList();
        Map<Long, ProductSummary> byId = catalog.summariesById(ids);
        List<WishlistItem> items = rows.stream()
                .filter(r -> byId.containsKey(((Number) r.get("product_id")).longValue()))
                .map(r -> new WishlistItem(byId.get(((Number) r.get("product_id")).longValue()),
                        ((java.sql.Timestamp) r.get("created_at")).toInstant()))
                .toList();
        return new Wishlist(items);
    }

    @Transactional
    public void addToWishlist(long productId) {
        long memberId = CurrentUser.member().memberId();
        if (!catalog.exists(productId)) {
            throw ApiException.notFound("Product", productId);
        }
        members.ensureWishlist(memberId);
        jdbc.update("""
                INSERT INTO wishlist_item (wishlist_id, product_id)
                SELECT id, :p FROM wishlist WHERE member_id = :m ON CONFLICT DO NOTHING""",
                new MapSqlParameterSource("p", productId).addValue("m", memberId));
    }

    @Transactional
    public void removeFromWishlist(long productId) {
        long memberId = CurrentUser.member().memberId();
        jdbc.update("""
                DELETE FROM wishlist_item WHERE product_id = :p
                AND wishlist_id = (SELECT id FROM wishlist WHERE member_id = :m)""",
                new MapSqlParameterSource("p", productId).addValue("m", memberId));
    }
}
