package com.bookworm.catalog.service;

import com.bookworm.catalog.dto.CatalogDtos.Author;
import com.bookworm.catalog.dto.CatalogDtos.AuthorDetail;
import com.bookworm.catalog.dto.CatalogDtos.AuthorRef;
import com.bookworm.catalog.dto.CatalogDtos.Brand;
import com.bookworm.catalog.dto.CatalogDtos.Category;
import com.bookworm.catalog.dto.CatalogDtos.CategoryRef;
import com.bookworm.catalog.dto.CatalogDtos.HomeSections;
import com.bookworm.catalog.dto.CatalogDtos.ProductDetail;
import com.bookworm.catalog.dto.CatalogDtos.ProductFormat;
import com.bookworm.catalog.dto.CatalogDtos.ProductSort;
import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import com.bookworm.catalog.dto.CatalogDtos.RelationType;
import com.bookworm.catalog.dto.CatalogDtos.Review;
import com.bookworm.catalog.dto.CatalogDtos.ReviewCreateRequest;
import com.bookworm.catalog.repository.CatalogRepository;
import com.bookworm.catalog.repository.CatalogRepository.ProductRow;
import com.bookworm.catalog.repository.CatalogRepository.SearchFilter;
import com.bookworm.catalog.repository.CatalogRepository.SearchPage;
import com.bookworm.common.ApiException;
import com.bookworm.common.PageResponse;
import com.bookworm.common.Paging;
import com.bookworm.security.AuthUser;
import com.bookworm.security.CurrentUser;
import com.bookworm.shipping.service.ShippingService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Browse, search, detail, related reads, reviews and home sections; also hydrates product rows into DTOs. */
@Service
public class CatalogService {

    private static final int SHORT_DESCRIPTION_MAX = 200;

    private final CatalogRepository repo;
    private final Entitlements entitlements;
    private final ShippingService shipping;
    private final RecommendationService recommendations;
    private final Clock clock;

    public CatalogService(CatalogRepository repo, Entitlements entitlements, ShippingService shipping,
                          RecommendationService recommendations, Clock clock) {
        this.repo = repo;
        this.entitlements = entitlements;
        this.shipping = shipping;
        this.recommendations = recommendations;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ hydration

    /** Hydrates product rows into cards, keeping the order of {@code rows}. */
    public List<ProductSummary> toSummaries(Collection<ProductRow> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(ProductRow::id).toList();
        Map<Long, List<AuthorRef>> authors = repo.authorsOf(ids);
        Map<Long, List<CategoryRef>> cats = repo.categoriesOf(ids);
        LocalDate deliveryBy = shipping.deliveryBy(null);
        return rows.stream().map(r -> toSummary(r, authors.getOrDefault(r.id(), List.of()),
                cats.getOrDefault(r.id(), List.of()), deliveryBy)).toList();
    }

    public ProductSummary toSummary(ProductRow r) {
        return toSummaries(List.of(r)).get(0);
    }

    private ProductSummary toSummary(ProductRow r, List<AuthorRef> authors, List<CategoryRef> cats,
                                     LocalDate deliveryBy) {
        return new ProductSummary(r.id(), r.isbn(), r.title(), r.tagline(), shortDescription(r.description()),
                r.format(), r.language(), r.price(), "INR", r.coverUrl(), new Brand(r.brandId(), r.brandName(),
                r.brandSlug()), authors, cats, r.avgRating(), r.ratingCount(), deliveryBy, r.available());
    }

    static String shortDescription(String description) {
        if (description == null) {
            return null;
        }
        return description.length() <= SHORT_DESCRIPTION_MAX ? description
                : description.substring(0, SHORT_DESCRIPTION_MAX - 1).trim() + "\u2026";
    }

    /** Cards by id (any status/entitlement), for wishlist and cart lines; unknown ids are absent. */
    @Transactional(readOnly = true)
    public Map<Long, ProductSummary> summariesById(Collection<Long> ids) {
        List<ProductRow> rows = repo.findByIds(ids);
        Map<Long, ProductSummary> out = new LinkedHashMap<>();
        toSummaries(rows).forEach(s -> out.put(s.id(), s));
        return out;
    }

    public boolean exists(long productId) {
        return repo.exists(productId);
    }

    // ------------------------------------------------------------------ taxonomy

    @Transactional(readOnly = true)
    public List<Category> categories() {
        return repo.categories();
    }

    @Transactional(readOnly = true)
    public List<Brand> brands() {
        return repo.brands();
    }

    @Transactional(readOnly = true)
    public PageResponse<Author> authors(String q, Integer page, Integer size) {
        Paging paging = Paging.of(page, size);
        var result = repo.authors(q, paging.offset(), paging.size());
        return PageResponse.of(result.rows(), paging.page(), paging.size(), result.total());
    }

    @Transactional(readOnly = true)
    public AuthorDetail author(long id) {
        Author a = repo.findAuthor(id).orElseThrow(() -> ApiException.notFound("Author", id));
        List<ProductSummary> books = toSummaries(repo.byAuthor(id, entitlements.current()));
        return new AuthorDetail(a.id(), a.name(), a.bio(), a.photoUrl(), books);
    }

    // ------------------------------------------------------------------- search

    @Transactional(readOnly = true)
    public PageResponse<ProductSummary> search(String q, Long category, Long brand, Long author, String language,
                                               ProductFormat format, BigDecimal minPrice, BigDecimal maxPrice,
                                               ProductSort sort, Integer page, Integer size) {
        Paging paging = Paging.of(page, size);
        if (q != null && q.length() > 100) {
            throw ApiException.badRequest("q", "must be at most 100 characters");
        }
        if (minPrice != null && minPrice.signum() < 0) {
            throw ApiException.badRequest("minPrice", "must be >= 0");
        }
        if (maxPrice != null && maxPrice.signum() < 0) {
            throw ApiException.badRequest("maxPrice", "must be >= 0");
        }
        SearchFilter filter = new SearchFilter(q, category, brand, author, language,
                format == null ? null : format.name(), minPrice, maxPrice, sort == null ? null : sort.name());
        SearchPage result = repo.search(filter, entitlements.current(), paging.offset(), paging.size());
        return PageResponse.of(toSummaries(result.rows()), paging.page(), paging.size(), result.total());
    }

    // ------------------------------------------------------------------- detail

    @Transactional(readOnly = true)
    public ProductDetail detail(long id) {
        ProductRow r = repo.findVisible(id, entitlements.current())
                .orElseThrow(() -> ApiException.notFound("Product", id));
        Boolean inWishlist = CurrentUser.optional().filter(u -> !u.guest())
                .map(u -> repo.isInWishlist(u.memberId(), id)).orElse(null);
        return ProductDetail.of(toSummary(r), r.description(), r.backCoverUrl(), r.publishedOn(), r.copiesSold(),
                inWishlist);
    }

    /** Curated relations of the requested type; RELATED is topped up with same-author then same-category books. */
    @Transactional(readOnly = true)
    public List<ProductSummary> related(long id, RelationType type, Integer limitParam) {
        int limit = Paging.limit(limitParam);
        Set<String> ents = entitlements.current();
        repo.findVisible(id, ents).orElseThrow(() -> ApiException.notFound("Product", id));
        RelationType t = type == null ? RelationType.RELATED : type;

        List<ProductRow> rows = new ArrayList<>(repo.relatedCurated(id, t.name(), ents, limit));
        if (t == RelationType.RELATED && rows.size() < limit) {
            Set<Long> exclude = new LinkedHashSet<>(rows.stream().map(ProductRow::id).toList());
            exclude.add(id);
            rows.addAll(repo.sameAuthor(id, ents, exclude, limit - rows.size()));
            exclude.addAll(rows.stream().map(ProductRow::id).toList());
            if (rows.size() < limit) {
                rows.addAll(repo.sameCategory(id, ents, exclude, limit - rows.size()));
            }
        }
        return toSummaries(rows);
    }

    // ------------------------------------------------------------------ reviews

    @Transactional(readOnly = true)
    public PageResponse<Review> reviews(long productId, Integer page, Integer size) {
        Paging paging = Paging.of(page, size);
        if (!repo.exists(productId)) {
            throw ApiException.notFound("Product", productId);
        }
        return PageResponse.of(repo.reviews(productId, paging.offset(), paging.size()), paging.page(), paging.size(),
                repo.countReviews(productId));
    }

    @Transactional
    public Review createReview(long productId, ReviewCreateRequest r) {
        AuthUser user = CurrentUser.member();
        if (!repo.exists(productId)) {
            throw ApiException.notFound("Product", productId);
        }
        if (repo.hasReviewed(productId, user.memberId())) {
            throw ApiException.conflict("ALREADY_REVIEWED", "You have already reviewed this book");
        }
        long id = repo.insertReview(productId, user.memberId(), r.rating(), r.comment().trim());
        repo.refreshRating(productId);
        return repo.findReview(id).orElseThrow();
    }

    // --------------------------------------------------------------------- home

    @Transactional(readOnly = true)
    public HomeSections home(Integer limitParam) {
        int limit = Paging.limit(limitParam);
        Set<String> ents = entitlements.current();
        LocalDate today = LocalDate.now(clock);
        Long memberId = CurrentUser.optional().filter(u -> !u.guest()).map(AuthUser::memberId).orElse(null);

        List<ProductRow> recommended = recommendations.recommend(memberId, List.of(), ents, limit);

        List<ProductRow> best = new ArrayList<>(repo.collection("BESTSELLER", today, ents, List.of(), limit));
        if (best.size() < limit) {
            Set<Long> have = new LinkedHashSet<>(best.stream().map(ProductRow::id).toList());
            repo.query("p.id NOT IN (:have)", new org.springframework.jdbc.core.namedparam.MapSqlParameterSource(
                    "have", com.bookworm.common.Sql.ids(have)), ents, "p.copies_sold DESC, p.id", limit - best.size())
                    .forEach(best::add);
        }
        List<ProductRow> fresh = new ArrayList<>(repo.collection("NEW_LAUNCH", today, ents, List.of(), limit));
        if (fresh.size() < limit) {
            Set<Long> have = new LinkedHashSet<>(fresh.stream().map(ProductRow::id).toList());
            repo.query("p.id NOT IN (:have)", new org.springframework.jdbc.core.namedparam.MapSqlParameterSource(
                    "have", com.bookworm.common.Sql.ids(have)), ents, "p.published_on DESC NULLS LAST, p.id",
                    limit - fresh.size()).forEach(fresh::add);
        }
        return new HomeSections(toSummaries(recommended), toSummaries(best), toSummaries(fresh));
    }
}
