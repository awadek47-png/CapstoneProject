package com.bookworm.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookworm.catalog.service.RecommendationScorer.Candidate;
import com.bookworm.catalog.service.RecommendationScorer.TasteProfile;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RecommendationScorerTest {

    // Member bought 2 books by author 1 (categories 10, 11) and 1 book by author 2 (category 10).
    private static final TasteProfile PROFILE = new TasteProfile(Map.of(1L, 2, 2L, 1), Map.of(10L, 3, 11L, 2));

    private static Candidate candidate(long id, Set<Long> authors, Set<Long> cats, String rating, int sold,
                                       int coPurchases) {
        return new Candidate(id, authors, cats, new BigDecimal(rating), sold, coPurchases);
    }

    @Test
    void authorMatchWeighsThreeTimesACategoryMatch() {
        Candidate byAuthor = candidate(1, Set.of(1L), Set.of(), "4.0", 0, 0);
        Candidate byCategory = candidate(2, Set.of(), Set.of(11L), "4.0", 0, 0);
        assertThat(RecommendationScorer.score(PROFILE, byAuthor)).isEqualTo(6); // 3 x 2
        assertThat(RecommendationScorer.score(PROFILE, byCategory)).isEqualTo(2); // 1 x 2
    }

    @Test
    void scoreAddsAuthorCategoryAndCoPurchase() {
        Candidate c = candidate(1, Set.of(1L, 2L), Set.of(10L, 11L), "4.0", 0, 4);
        // authors 3x(2+1)=9, categories 3+2=5, co-purchases 4
        assertThat(RecommendationScorer.score(PROFILE, c)).isEqualTo(18);
    }

    @Test
    void candidatesWithZeroScoreAreDropped() {
        Candidate unrelated = candidate(1, Set.of(99L), Set.of(98L), "5.0", 1000, 0);
        assertThat(RecommendationScorer.rank(PROFILE, List.of(unrelated), 10)).isEmpty();
    }

    @Test
    void rankingOrdersByScoreThenRatingThenCopiesSoldThenId() {
        Candidate top = candidate(5, Set.of(1L), Set.of(), "3.0", 0, 0); // 6
        Candidate tieHighRating = candidate(3, Set.of(), Set.of(10L), "4.8", 5, 0); // 3
        Candidate tieLowRating = candidate(2, Set.of(), Set.of(10L), "4.0", 900, 0); // 3
        Candidate tieSameRatingMoreSold = candidate(7, Set.of(), Set.of(10L), "4.0", 950, 0); // 3
        Candidate tieSameAll = candidate(6, Set.of(), Set.of(10L), "4.0", 950, 0); // 3
        List<Long> ranked = RecommendationScorer.rank(PROFILE,
                List.of(tieSameAll, tieLowRating, top, tieHighRating, tieSameRatingMoreSold), 10);
        assertThat(ranked).containsExactly(5L, 3L, 6L, 7L, 2L);
    }

    @Test
    void rankingHonoursTheLimit() {
        List<Candidate> many = List.of(candidate(1, Set.of(1L), Set.of(), "4", 0, 0),
                candidate(2, Set.of(1L), Set.of(), "4", 0, 0), candidate(3, Set.of(1L), Set.of(), "4", 0, 0));
        assertThat(RecommendationScorer.rank(PROFILE, many, 2)).hasSize(2);
    }

    @Test
    void emptyProfileOnlyScoresThroughCoPurchases() {
        TasteProfile empty = new TasteProfile(Map.of(), Map.of());
        assertThat(empty.isEmpty()).isTrue();
        assertThat(RecommendationScorer.score(empty, candidate(1, Set.of(1L), Set.of(10L), "4", 0, 2))).isEqualTo(2);
    }
}
