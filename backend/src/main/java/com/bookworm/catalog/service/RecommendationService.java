package com.bookworm.catalog.service;

import com.bookworm.catalog.repository.CatalogRepository;
import com.bookworm.catalog.repository.CatalogRepository.ProductRow;
import com.bookworm.catalog.repository.RecommendationRepository;
import com.bookworm.catalog.service.RecommendationScorer.Candidate;
import com.bookworm.catalog.service.RecommendationScorer.TasteProfile;
import com.bookworm.common.Sql;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Order-history recommendations (docs/data-model.md section 4). Returns product rows in rank order; hydration
 * into DTOs happens in {@link CatalogService}.
 */
@Service
public class RecommendationService {

    private static final int CANDIDATE_POOL = 200;

    private final CatalogRepository catalog;
    private final RecommendationRepository history;
    private final Clock clock;

    public RecommendationService(CatalogRepository catalog, RecommendationRepository history, Clock clock) {
        this.catalog = catalog;
        this.history = history;
        this.clock = clock;
    }

    /**
     * Recommended books for a member (null for guests/anonymous) seeded additionally with the books in the cart.
     * Relations of cart items rank first (cart screen), then history scoring, then the curated fallback
     * ({@code RECOMMENDED}, then {@code BESTSELLER}). Purchased and in-cart books are never returned.
     */
    @Transactional(readOnly = true)
    public List<ProductRow> recommend(Long memberId, Collection<Long> cartProductIds, Set<String> ents, int limit) {
        Map<Long, Integer> purchased = memberId == null ? Map.of() : history.purchasedQuantities(memberId);
        Set<Long> exclude = new HashSet<>(purchased.keySet());
        exclude.addAll(cartProductIds);

        List<ProductRow> result = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>(exclude);

        // 1) up-sell / cross-sell relations of the cart items rank first
        for (Long cartId : cartProductIds) {
            for (String type : List.of("CROSS_SELL", "UP_SELL")) {
                for (ProductRow r : catalog.relatedCurated(cartId, type, ents, limit)) {
                    if (seen.add(r.id()) && result.size() < limit) {
                        result.add(r);
                    }
                }
            }
        }

        // 2) history (+ cart) taste profile scoring
        Map<Long, Integer> seeds = new HashMap<>(purchased);
        cartProductIds.forEach(id -> seeds.merge(id, 1, Integer::sum));
        if (!seeds.isEmpty() && result.size() < limit) {
            TasteProfile profile = profile(seeds);
            if (!profile.isEmpty()) {
                for (ProductRow r : rankedCandidates(profile, purchased.keySet(), seen, ents, limit)) {
                    if (seen.add(r.id()) && result.size() < limit) {
                        result.add(r);
                    }
                }
            }
        }

        // 3) curated fallback
        LocalDate today = LocalDate.now(clock);
        for (String type : List.of("RECOMMENDED", "BESTSELLER")) {
            if (result.size() >= limit) {
                break;
            }
            for (ProductRow r : catalog.collection(type, today, ents, seen, limit)) {
                if (seen.add(r.id()) && result.size() < limit) {
                    result.add(r);
                }
            }
        }
        return result;
    }

    private TasteProfile profile(Map<Long, Integer> seeds) {
        Map<Long, Integer> authorWeights = new HashMap<>();
        Map<Long, Integer> categoryWeights = new HashMap<>();
        catalog.authorsOf(seeds.keySet()).forEach((pid, authors) ->
                authors.forEach(a -> authorWeights.merge(a.id(), seeds.get(pid), Integer::sum)));
        catalog.categoriesOf(seeds.keySet()).forEach((pid, cats) ->
                cats.forEach(c -> categoryWeights.merge(c.id(), seeds.get(pid), Integer::sum)));
        return new TasteProfile(authorWeights, categoryWeights);
    }

    private List<ProductRow> rankedCandidates(TasteProfile profile, Collection<Long> purchasedIds,
                                              Collection<Long> excludeIds, Set<String> ents, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("exclude", Sql.ids(excludeIds))
                .addValue("authors", Sql.ids(profile.authorWeights().keySet()))
                .addValue("cats", Sql.ids(profile.categoryWeights().keySet()));
        List<ProductRow> pool = catalog.query("""
                p.id NOT IN (:exclude) AND (
                  EXISTS (SELECT 1 FROM product_author pa WHERE pa.product_id = p.id AND pa.author_id IN (:authors))
                  OR EXISTS (SELECT 1 FROM product_category pc WHERE pc.product_id = p.id
                             AND pc.category_id IN (:cats)))""", p, ents,
                "p.avg_rating DESC, p.copies_sold DESC, p.id", CANDIDATE_POOL);
        if (pool.isEmpty()) {
            return List.of();
        }
        List<Long> ids = pool.stream().map(ProductRow::id).toList();
        Map<Long, Set<Long>> authors = new HashMap<>();
        catalog.authorsOf(ids).forEach((pid, list) ->
                authors.put(pid, new HashSet<>(list.stream().map(a -> a.id()).toList())));
        Map<Long, Set<Long>> cats = new HashMap<>();
        catalog.categoriesOf(ids).forEach((pid, list) ->
                cats.put(pid, new HashSet<>(list.stream().map(c -> c.id()).toList())));
        Map<Long, Integer> coPurchase = history.coPurchaseCounts(purchasedIds, ids);

        List<Candidate> candidates = pool.stream().map(r -> new Candidate(r.id(), authors.getOrDefault(r.id(), Set.of()),
                cats.getOrDefault(r.id(), Set.of()), r.avgRating(), r.copiesSold(),
                coPurchase.getOrDefault(r.id(), 0))).toList();
        Map<Long, ProductRow> byId = CatalogRepository.byId(pool);
        return RecommendationScorer.rank(profile, candidates, limit).stream().map(byId::get).toList();
    }
}
