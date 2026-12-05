package com.bookworm.catalog.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class CatalogDtos {

    private CatalogDtos() {
    }

    public enum ProductFormat { PAPERBACK, HARDCOVER, EBOOK, AUDIOBOOK }

    public enum ProductSort { RELEVANCE, PRICE_ASC, PRICE_DESC, RATING_DESC, NEWEST, BESTSELLING }

    public enum RelationType { RELATED, UP_SELL, CROSS_SELL }

    public record Category(long id, Long parentId, String name, String slug, int sortOrder) {
    }

    public record Brand(long id, String name, String slug) {
    }

    public record AuthorRef(long id, String name) {
    }

    public record CategoryRef(long id, String name, String slug) {
    }

    public record Author(long id, String name, String bio, String photoUrl) {
    }

    public record AuthorDetail(long id, String name, String bio, String photoUrl, List<ProductSummary> books) {
    }

    /** Book card (lists, carousels, cart lines, wishlist). */
    public record ProductSummary(
            long id, String isbn, String title, String tagline, String shortDescription, String format,
            String language, BigDecimal price, String currency, String coverUrl, Brand brand,
            List<AuthorRef> authors, List<CategoryRef> categories, BigDecimal avgRating, int ratingCount,
            LocalDate deliveryBy, boolean available) {
    }

    /** {@link ProductSummary} plus detail fields (flat JSON, as in the spec's allOf). */
    public record ProductDetail(
            long id, String isbn, String title, String tagline, String shortDescription, String format,
            String language, BigDecimal price, String currency, String coverUrl, Brand brand,
            List<AuthorRef> authors, List<CategoryRef> categories, BigDecimal avgRating, int ratingCount,
            LocalDate deliveryBy, boolean available,
            String description, String backCoverUrl, LocalDate publishedOn, int copiesSold, Boolean inWishlist) {

        public static ProductDetail of(ProductSummary s, String description, String backCoverUrl,
                                       LocalDate publishedOn, int copiesSold, Boolean inWishlist) {
            return new ProductDetail(s.id(), s.isbn(), s.title(), s.tagline(), s.shortDescription(), s.format(),
                    s.language(), s.price(), s.currency(), s.coverUrl(), s.brand(), s.authors(), s.categories(),
                    s.avgRating(), s.ratingCount(), s.deliveryBy(), s.available(), description, backCoverUrl,
                    publishedOn, copiesSold, inWishlist);
        }
    }

    public record HomeSections(List<ProductSummary> recommended, List<ProductSummary> bestsellers,
                               List<ProductSummary> newLaunches) {
    }

    public record Review(long id, long productId, String authorName, int rating, String comment, Instant createdAt) {
    }

    public record ReviewCreateRequest(
            @NotNull @Min(1) @Max(5) Integer rating,
            @NotBlank @Size(min = 1, max = 100) String comment) {
    }
}
