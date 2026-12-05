package com.bookworm.catalog.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure recommendation scoring (docs/data-model.md section 4), kept free of I/O so it can be unit tested.
 *
 * <p>Taste profile = categories and authors of the member's purchased books, weighted by purchased quantity.
 * Candidate score = {@code 3 x (author weight of every shared author) + 1 x (category weight of every shared
 * category) + number of orders in which another member co-purchased it with the member's books}. Ties break on
 * {@code avg_rating}, then {@code copies_sold}, then id. Candidates scoring 0 are dropped.
 */
public final class RecommendationScorer {

    public static final int AUTHOR_FACTOR = 3;
    public static final int CATEGORY_FACTOR = 1;

    private RecommendationScorer() {
    }

    public record TasteProfile(Map<Long, Integer> authorWeights, Map<Long, Integer> categoryWeights) {
        public boolean isEmpty() {
            return authorWeights.isEmpty() && categoryWeights.isEmpty();
        }
    }

    public record Candidate(long productId, Set<Long> authorIds, Set<Long> categoryIds, BigDecimal avgRating,
                            int copiesSold, int coPurchaseCount) {
    }

    public static int score(TasteProfile profile, Candidate c) {
        int s = 0;
        for (Long a : c.authorIds()) {
            s += AUTHOR_FACTOR * profile.authorWeights().getOrDefault(a, 0);
        }
        for (Long cat : c.categoryIds()) {
            s += CATEGORY_FACTOR * profile.categoryWeights().getOrDefault(cat, 0);
        }
        return s + c.coPurchaseCount();
    }

    /** Candidate ids ordered best first (score, avg rating, copies sold, id), at most {@code limit}. */
    public static List<Long> rank(TasteProfile profile, List<Candidate> candidates, int limit) {
        record Scored(Candidate c, int score) {
        }
        List<Scored> scored = new ArrayList<>();
        for (Candidate c : candidates) {
            int s = score(profile, c);
            if (s > 0) {
                scored.add(new Scored(c, s));
            }
        }
        scored.sort(Comparator.<Scored>comparingInt(Scored::score).reversed()
                .thenComparing((Scored x) -> x.c().avgRating(), Comparator.reverseOrder())
                .thenComparing((Scored x) -> x.c().copiesSold(), Comparator.reverseOrder())
                .thenComparingLong(x -> x.c().productId()));
        return scored.stream().limit(limit).map(x -> x.c().productId()).toList();
    }
}
