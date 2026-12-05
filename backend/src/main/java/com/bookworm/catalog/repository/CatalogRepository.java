package com.bookworm.catalog.repository;

import com.bookworm.catalog.dto.CatalogDtos.Author;
import com.bookworm.catalog.dto.CatalogDtos.AuthorRef;
import com.bookworm.catalog.dto.CatalogDtos.Brand;
import com.bookworm.catalog.dto.CatalogDtos.Category;
import com.bookworm.catalog.dto.CatalogDtos.CategoryRef;
import com.bookworm.catalog.dto.CatalogDtos.Review;
import com.bookworm.common.Rows;
import com.bookworm.common.Sql;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read model of the catalog: products visible to a caller's entitlements, taxonomy, authors and reviews. */
@Repository
public class CatalogRepository {

    public record ProductRow(long id, String isbn, String title, String tagline, String description, String format,
                             String language, BigDecimal price, Integer stockQty, String coverUrl,
                             String backCoverUrl, LocalDate publishedOn, int copiesSold, BigDecimal avgRating,
                             int ratingCount, String status, long brandId, String brandName, String brandSlug) {

        /** Purchasable: active and not out of stock (null stock = unlimited, e.g. eBooks). */
        public boolean available() {
            return "ACTIVE".equals(status) && (stockQty == null || stockQty > 0);
        }
    }

    public record SearchFilter(String q, Long category, Long brand, Long author, String language, String format,
                               BigDecimal minPrice, BigDecimal maxPrice, String sort) {
    }

    private static final String COLS = """
            p.id, p.isbn, p.title, p.tagline, p.description, p.format, p.language, p.price, p.stock_qty,
            p.cover_url, p.back_cover_url, p.published_on, p.copies_sold, p.avg_rating, p.rating_count, p.status,
            b.id AS brand_id, b.name AS brand_name, b.slug AS brand_slug""";

    private static final String FROM = """
            FROM product p JOIN catalog c ON c.id = p.catalog_id JOIN brand b ON b.id = p.brand_id""";

    /** Active product in an active catalog the caller is entitled to (no entitlement rows = public). */
    public static final String VISIBLE = """
            c.is_active AND p.status = 'ACTIVE' AND (
              NOT EXISTS (SELECT 1 FROM catalog_entitlement ce WHERE ce.catalog_id = c.id)
              OR EXISTS (SELECT 1 FROM catalog_entitlement ce JOIN entitlement e ON e.id = ce.entitlement_id
                         WHERE ce.catalog_id = c.id AND e.code IN (:ents)))""";

    private static final RowMapper<ProductRow> PRODUCT = (rs, i) -> new ProductRow(rs.getLong("id"),
            rs.getString("isbn"), rs.getString("title"), rs.getString("tagline"), rs.getString("description"),
            rs.getString("format"), rs.getString("language"), rs.getBigDecimal("price"),
            Rows.intOrNull(rs, "stock_qty"), rs.getString("cover_url"), rs.getString("back_cover_url"),
            Rows.date(rs, "published_on"), rs.getInt("copies_sold"), rs.getBigDecimal("avg_rating"),
            rs.getInt("rating_count"), rs.getString("status"), rs.getLong("brand_id"),
            rs.getString("brand_name"), rs.getString("brand_slug"));

    private final NamedParameterJdbcTemplate jdbc;

    public CatalogRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource params(Collection<String> ents) {
        return new MapSqlParameterSource("ents", Sql.strings(ents));
    }

    // ------------------------------------------------------------------ products

    public boolean exists(long productId) {
        return jdbc.queryForObject("SELECT count(*) FROM product WHERE id = :id",
                new MapSqlParameterSource("id", productId), Integer.class) > 0;
    }

    public Optional<ProductRow> findVisible(long id, Collection<String> ents) {
        return jdbc.query("SELECT " + COLS + " " + FROM + " WHERE p.id = :id AND " + VISIBLE,
                params(ents).addValue("id", id), PRODUCT).stream().findFirst();
    }

    /** Products by id regardless of entitlement or status (cart, wishlist and order hydration). */
    public List<ProductRow> findByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT " + COLS + " " + FROM + " WHERE p.id IN (:ids)",
                new MapSqlParameterSource("ids", List.copyOf(ids)), PRODUCT);
    }

    public List<ProductRow> findVisibleByIds(Collection<Long> ids, Collection<String> ents) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT " + COLS + " " + FROM + " WHERE p.id IN (:ids) AND " + VISIBLE,
                params(ents).addValue("ids", List.copyOf(ids)), PRODUCT);
    }

    /** Visible products matching {@code extraWhere}, ordered by {@code orderBy}, at most {@code limit}. */
    public List<ProductRow> query(String extraWhere, MapSqlParameterSource extra, Collection<String> ents,
                                  String orderBy, int limit) {
        MapSqlParameterSource p = params(ents).addValue("limit", limit);
        if (extra != null) {
            p.addValues(extra.getValues());
        }
        return jdbc.query("SELECT " + COLS + " " + FROM + " WHERE " + VISIBLE
                + (extraWhere == null ? "" : " AND (" + extraWhere + ")")
                + " ORDER BY " + orderBy + " LIMIT :limit", p, PRODUCT);
    }

    public record SearchPage(List<ProductRow> rows, long total) {
    }

    public SearchPage search(SearchFilter f, Collection<String> ents, int offset, int size) {
        MapSqlParameterSource p = params(ents).addValue("limit", size).addValue("offset", offset);
        StringBuilder where = new StringBuilder(VISIBLE);
        boolean hasQ = f.q() != null && !f.q().isBlank();
        if (hasQ) {
            String q = f.q().trim();
            where.append(" AND (p.search_tsv @@ websearch_to_tsquery('english', :q)")
                    .append(" OR p.title ILIKE :like ESCAPE '\\')");
            p.addValue("q", q);
            p.addValue("like", "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        if (f.category() != null) {
            where.append(" AND EXISTS (SELECT 1 FROM product_category pc WHERE pc.product_id = p.id")
                    .append(" AND pc.category_id = :category)");
            p.addValue("category", f.category());
        }
        if (f.brand() != null) {
            where.append(" AND p.brand_id = :brand");
            p.addValue("brand", f.brand());
        }
        if (f.author() != null) {
            where.append(" AND EXISTS (SELECT 1 FROM product_author pa WHERE pa.product_id = p.id")
                    .append(" AND pa.author_id = :author)");
            p.addValue("author", f.author());
        }
        if (f.language() != null && !f.language().isBlank()) {
            where.append(" AND p.language = :language");
            p.addValue("language", f.language());
        }
        if (f.format() != null) {
            where.append(" AND p.format = :format");
            p.addValue("format", f.format());
        }
        if (f.minPrice() != null) {
            where.append(" AND p.price >= :minPrice");
            p.addValue("minPrice", f.minPrice());
        }
        if (f.maxPrice() != null) {
            where.append(" AND p.price <= :maxPrice");
            p.addValue("maxPrice", f.maxPrice());
        }
        long total = jdbc.queryForObject("SELECT count(*) " + FROM + " WHERE " + where, p, Long.class);
        List<ProductRow> rows = jdbc.query("SELECT " + COLS + " " + FROM + " WHERE " + where
                + " ORDER BY " + orderBy(f.sort(), hasQ) + " LIMIT :limit OFFSET :offset", p, PRODUCT);
        return new SearchPage(rows, total);
    }

    private static String orderBy(String sort, boolean hasQ) {
        return switch (sort == null ? "RELEVANCE" : sort) {
            case "PRICE_ASC" -> "p.price ASC, p.id";
            case "PRICE_DESC" -> "p.price DESC, p.id";
            case "RATING_DESC" -> "p.avg_rating DESC, p.rating_count DESC, p.id";
            case "NEWEST" -> "p.published_on DESC NULLS LAST, p.id";
            case "BESTSELLING" -> "p.copies_sold DESC, p.id";
            default -> hasQ
                    ? "ts_rank(p.search_tsv, websearch_to_tsquery('english', :q)) DESC, p.copies_sold DESC, p.id"
                    : "p.copies_sold DESC, p.id";
        };
    }

    /** Curated collection (RECOMMENDED / BESTSELLER / NEW_LAUNCH) valid on {@code today}, in curated order. */
    public List<ProductRow> collection(String type, LocalDate today, Collection<String> ents,
                                       Collection<Long> excludeIds, int limit) {
        MapSqlParameterSource p = params(ents).addValue("limit", limit).addValue("type", type)
                .addValue("today", today).addValue("exclude", Sql.ids(excludeIds));
        return jdbc.query("SELECT " + COLS + " " + FROM + """
                 JOIN product_collection pcol ON pcol.product_id = p.id
                WHERE\s""" + VISIBLE + """
                 AND pcol.collection_type = :type
                  AND (pcol.valid_from IS NULL OR pcol.valid_from <= :today)
                  AND (pcol.valid_to IS NULL OR pcol.valid_to >= :today)
                  AND p.id NOT IN (:exclude)
                ORDER BY pcol.sort_order, p.id LIMIT :limit""", p, PRODUCT);
    }

    // ----------------------------------------------------------------- relations

    public List<ProductRow> relatedCurated(long productId, String type, Collection<String> ents, int limit) {
        return jdbc.query("SELECT " + COLS + " " + FROM + """
                 JOIN product_relation pr ON pr.related_product_id = p.id
                WHERE\s""" + VISIBLE + """
                 AND pr.product_id = :pid AND pr.relation_type = :type
                ORDER BY pr.sort_order, p.id LIMIT :limit""",
                params(ents).addValue("pid", productId).addValue("type", type).addValue("limit", limit), PRODUCT);
    }

    public List<ProductRow> sameAuthor(long productId, Collection<String> ents, Collection<Long> excludeIds,
                                       int limit) {
        return query("""
                EXISTS (SELECT 1 FROM product_author pa JOIN product_author me ON me.author_id = pa.author_id
                        WHERE pa.product_id = p.id AND me.product_id = :pid) AND p.id NOT IN (:exclude)""",
                new MapSqlParameterSource("pid", productId).addValue("exclude", Sql.ids(excludeIds)), ents,
                "p.avg_rating DESC, p.copies_sold DESC, p.id", limit);
    }

    public List<ProductRow> sameCategory(long productId, Collection<String> ents, Collection<Long> excludeIds,
                                         int limit) {
        return query("""
                EXISTS (SELECT 1 FROM product_category pc JOIN product_category me ON me.category_id = pc.category_id
                        WHERE pc.product_id = p.id AND me.product_id = :pid) AND p.id NOT IN (:exclude)""",
                new MapSqlParameterSource("pid", productId).addValue("exclude", Sql.ids(excludeIds)), ents,
                "p.avg_rating DESC, p.copies_sold DESC, p.id", limit);
    }

    public List<ProductRow> byAuthor(long authorId, Collection<String> ents) {
        return query("EXISTS (SELECT 1 FROM product_author pa WHERE pa.product_id = p.id AND pa.author_id = :a)",
                new MapSqlParameterSource("a", authorId), ents, "p.published_on DESC NULLS LAST, p.id", 100);
    }

    // ----------------------------------------------------------------- hydration

    public Map<Long, List<AuthorRef>> authorsOf(Collection<Long> productIds) {
        Map<Long, List<AuthorRef>> map = new HashMap<>();
        if (productIds.isEmpty()) {
            return map;
        }
        jdbc.query("""
                SELECT pa.product_id, a.id, a.name FROM product_author pa JOIN author a ON a.id = pa.author_id
                WHERE pa.product_id IN (:ids) ORDER BY pa.product_id, pa.sort_order, a.id""",
                new MapSqlParameterSource("ids", List.copyOf(productIds)), rs -> {
                    map.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                            .add(new AuthorRef(rs.getLong(2), rs.getString(3)));
                });
        return map;
    }

    public Map<Long, List<CategoryRef>> categoriesOf(Collection<Long> productIds) {
        Map<Long, List<CategoryRef>> map = new HashMap<>();
        if (productIds.isEmpty()) {
            return map;
        }
        jdbc.query("""
                SELECT pc.product_id, c.id, c.name, c.slug FROM product_category pc
                JOIN category c ON c.id = pc.category_id
                WHERE pc.product_id IN (:ids) ORDER BY pc.product_id, c.sort_order, c.id""",
                new MapSqlParameterSource("ids", List.copyOf(productIds)), rs -> {
                    map.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                            .add(new CategoryRef(rs.getLong(2), rs.getString(3), rs.getString(4)));
                });
        return map;
    }

    // ------------------------------------------------------------------ taxonomy

    public List<Category> categories() {
        return jdbc.query("SELECT id, parent_id, name, slug, sort_order FROM category ORDER BY sort_order, id",
                (rs, i) -> new Category(rs.getLong("id"), Rows.longOrNull(rs, "parent_id"), rs.getString("name"),
                        rs.getString("slug"), rs.getInt("sort_order")));
    }

    public List<Brand> brands() {
        return jdbc.query("SELECT id, name, slug FROM brand ORDER BY name",
                (rs, i) -> new Brand(rs.getLong("id"), rs.getString("name"), rs.getString("slug")));
    }

    public record AuthorPage(List<Author> rows, long total) {
    }

    public AuthorPage authors(String q, int offset, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("limit", size).addValue("offset", offset);
        String where = "";
        if (q != null && !q.isBlank()) {
            where = " WHERE lower(name) LIKE :like ESCAPE '\\'";
            p.addValue("like", "%" + q.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM author" + where, p, Long.class);
        List<Author> rows = jdbc.query("SELECT id, name, bio, photo_url FROM author" + where
                        + " ORDER BY name, id LIMIT :limit OFFSET :offset", p,
                (rs, i) -> new Author(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)));
        return new AuthorPage(rows, total);
    }

    public Optional<Author> findAuthor(long id) {
        return jdbc.query("SELECT id, name, bio, photo_url FROM author WHERE id = :id",
                new MapSqlParameterSource("id", id),
                (rs, i) -> new Author(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)))
                .stream().findFirst();
    }

    // ------------------------------------------------------------------- reviews

    public long countReviews(long productId) {
        return jdbc.queryForObject("SELECT count(*) FROM review WHERE product_id = :p",
                new MapSqlParameterSource("p", productId), Long.class);
    }

    public List<Review> reviews(long productId, int offset, int size) {
        return jdbc.query("""
                SELECT r.id, r.product_id, r.rating, r.comment, r.created_at, m.first_name, m.last_name
                FROM review r JOIN member m ON m.id = r.member_id WHERE r.product_id = :p
                ORDER BY r.created_at DESC, r.id DESC LIMIT :limit OFFSET :offset""",
                new MapSqlParameterSource("p", productId).addValue("limit", size).addValue("offset", offset),
                (rs, i) -> toReview(rs.getLong("id"), rs.getLong("product_id"), rs.getString("first_name"),
                        rs.getString("last_name"), rs.getInt("rating"), rs.getString("comment"),
                        Rows.instant(rs, "created_at")));
    }

    public boolean hasReviewed(long productId, long memberId) {
        return jdbc.queryForObject("SELECT count(*) FROM review WHERE product_id = :p AND member_id = :m",
                new MapSqlParameterSource("p", productId).addValue("m", memberId), Integer.class) > 0;
    }

    public long insertReview(long productId, long memberId, int rating, String comment) {
        return jdbc.queryForObject("""
                INSERT INTO review (product_id, member_id, rating, comment) VALUES (:p, :m, :r, :c) RETURNING id""",
                new MapSqlParameterSource("p", productId).addValue("m", memberId).addValue("r", rating)
                        .addValue("c", comment), Long.class);
    }

    public Optional<Review> findReview(long id) {
        return jdbc.query("""
                SELECT r.id, r.product_id, r.rating, r.comment, r.created_at, m.first_name, m.last_name
                FROM review r JOIN member m ON m.id = r.member_id WHERE r.id = :id""",
                new MapSqlParameterSource("id", id),
                (rs, i) -> toReview(rs.getLong("id"), rs.getLong("product_id"), rs.getString("first_name"),
                        rs.getString("last_name"), rs.getInt("rating"), rs.getString("comment"),
                        Rows.instant(rs, "created_at"))).stream().findFirst();
    }

    /** Recomputes the denormalised rating aggregates of a product from its reviews. */
    public void refreshRating(long productId) {
        jdbc.update("""
                UPDATE product SET
                  avg_rating = COALESCE((SELECT round(avg(rating), 1) FROM review WHERE product_id = :p), 0),
                  rating_count = (SELECT count(*) FROM review WHERE product_id = :p),
                  updated_at = now()
                WHERE id = :p""", new MapSqlParameterSource("p", productId));
    }

    private static Review toReview(long id, long productId, String first, String last, int rating, String comment,
                                   java.time.Instant createdAt) {
        return new Review(id, productId, displayName(first, last), rating, comment, createdAt);
    }

    /** Reviewer first name and last initial, e.g. "Asha R.". */
    static String displayName(String first, String last) {
        String f = first == null || first.isBlank() ? "Reader" : first.trim();
        return last == null || last.isBlank() ? f : f + " " + Character.toUpperCase(last.trim().charAt(0)) + ".";
    }

    public boolean isInWishlist(long memberId, long productId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM wishlist w JOIN wishlist_item wi ON wi.wishlist_id = w.id
                WHERE w.member_id = :m AND wi.product_id = :p""",
                new MapSqlParameterSource("m", memberId).addValue("p", productId), Integer.class) > 0;
    }

    /** Insertion-ordered lookup helper for services that need rows keyed by id. */
    public static Map<Long, ProductRow> byId(Collection<ProductRow> rows) {
        Map<Long, ProductRow> map = new LinkedHashMap<>();
        rows.forEach(r -> map.put(r.id(), r));
        return map;
    }
}
