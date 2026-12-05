package com.bookworm.store.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class StoreDtos {

    private StoreDtos() {
    }

    public record Store(long id, String code, String name, String currency, BigDecimal taxRatePct, String status,
                        Instant createdAt) {
    }

    public record StoreCreateRequest(
            @NotBlank @Size(max = 30) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(min = 3, max = 3) String currency,
            @DecimalMin("0") @DecimalMax("100") BigDecimal taxRatePct) {
    }

    public record StoreUpdateRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal taxRatePct,
            @NotBlank @Size(max = 20) String status) {
    }

    public record Catalog(long id, long storeId, String code, String name,
                          @JsonProperty("isActive") boolean isActive, List<String> entitlements) {
    }

    public record CatalogCreateRequest(
            @NotBlank @Size(max = 30) String code,
            @NotBlank @Size(max = 120) String name,
            @NotNull @JsonProperty("isActive") Boolean isActive,
            List<String> entitlements) {
    }

    public record CatalogUpdateRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull @JsonProperty("isActive") Boolean isActive,
            List<String> entitlements) {
    }

    public record StorePolicy(long id, long storeId, String policyType, String title, String body,
                              Integer returnWindowDays, @JsonProperty("isActive") boolean isActive) {
    }

    public record StorePolicyCreateRequest(
            @NotBlank String policyType,
            @NotBlank @Size(max = 150) String title,
            @NotBlank String body,
            @Min(0) Integer returnWindowDays,
            @JsonProperty("isActive") Boolean isActive) {
    }

    public record StorePolicyInput(
            @NotBlank @Size(max = 150) String title,
            @NotBlank String body,
            @Min(0) Integer returnWindowDays,
            @JsonProperty("isActive") Boolean isActive) {
    }
}
