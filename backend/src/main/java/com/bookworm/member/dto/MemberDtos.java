package com.bookworm.member.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class MemberDtos {

    private MemberDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @Size(max = 20) String phone) {
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    public record AuthResponse(String accessToken, String tokenType, long expiresIn, MemberProfile member) {
    }

    public record MemberProfile(
            long id, String email, String firstName, String lastName, String phone,
            @JsonProperty("isGuest") boolean isGuest,
            List<String> roles, List<String> entitlements, Instant createdAt) {
    }

    public record ProfileUpdateRequest(
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @Size(max = 20) String phone) {
    }

    public record AddressRequest(
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @NotBlank @Size(max = 200) String line1,
            @Size(max = 200) String line2,
            @NotBlank @Size(max = 80) String city,
            @NotBlank @Size(max = 80) String state,
            @NotBlank @Size(max = 80) String country,
            @NotBlank @Size(max = 12) String postalCode,
            @Size(max = 6) String phoneCountryCode,
            @NotBlank @Size(max = 20) String phone,
            @Email @Size(max = 255) String email,
            @JsonProperty("isDefault") Boolean isDefault) {
    }

    public record Address(
            long id, String firstName, String lastName, String line1, String line2, String city, String state,
            String country, String postalCode, String phoneCountryCode, String phone, String email,
            @JsonProperty("isDefault") boolean isDefault) {
    }

    public record WishlistItem(ProductSummary product, Instant addedAt) {
    }

    public record Wishlist(List<WishlistItem> items) {
    }
}
