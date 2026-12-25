package com.lucasarvelo.territory.mart;

import com.lucasarvelo.territory.mart.OpportunityScoring.Input;
import com.lucasarvelo.territory.mart.OpportunityScoring.Scores;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpportunityScoringTest {

    @Test
    void percentileRanksUseMinRankForTies() {
        double[] ranks = OpportunityScoring.percentileRanks(new double[]{10, 20, 30, 40});
        assertEquals(0.0, ranks[0], 1e-9);
        assertEquals(1.0 / 3.0, ranks[1], 1e-9);
        assertEquals(2.0 / 3.0, ranks[2], 1e-9);
        assertEquals(1.0, ranks[3], 1e-9);

        double[] ties = OpportunityScoring.percentileRanks(new double[]{10, 10, 20, 30});
        assertEquals(0.0, ties[0], 1e-9);
        assertEquals(0.0, ties[1], 1e-9);
        assertEquals(2.0 / 3.0, ties[2], 1e-9);
        assertEquals(1.0, ties[3], 1e-9);

        double[] single = OpportunityScoring.percentileRanks(new double[]{42});
        assertEquals(0.0, single[0], 1e-9);
        assertTrue(OpportunityScoring.score(List.of()).isEmpty());
    }

    @Test
    void formulaAppliesWeightsAndCoverageGap() {
        List<Input> inputs = List.of(
                new Input("a", 100, 10, 0.0, 0.0),
                new Input("b", 200, 20, 5.0, 0.1),
                new Input("c", 300, 30, 10.0, 0.2));
        Map<String, Scores> scores = OpportunityScoring.score(inputs);

        assertScores(scores.get("a"), "0.00", "0.00", "100.00", "0.00", "20.00");
        assertScores(scores.get("b"), "50.00", "50.00", "50.00", "50.00", "50.00");
        assertScores(scores.get("c"), "100.00", "100.00", "0.00", "100.00", "80.00");
    }

    @Test
    void handlesNoStationMunicipalityWithZeroSpread() {
        // A, B, C, D: only A has stations and a spread; B/C/D have 0 density and 0 spread.
        List<Input> inputs = List.of(
                new Input("A", 1000, 100, 10.0, 0.15),
                new Input("B", 2000, 200, 0.0, 0.0),
                new Input("C", 3000, 300, 0.0, 0.0),
                new Input("D", 4000, 400, 0.0, 0.0));
        Map<String, Scores> scores = OpportunityScoring.score(inputs);

        // Density percentile: B, C, D tie at rank 0 -> coverage score 100; A rank 1 -> coverage 0.
        assertEquals(new BigDecimal("100.00"), scores.get("B").coverageScore());
        assertEquals(new BigDecimal("0.00"), scores.get("A").coverageScore());
        // Spread percentile: B, C, D tie at rank 0 -> pricing score 0; A rank 1 -> 100.
        assertEquals(new BigDecimal("0.00"), scores.get("B").pricingScore());
        assertEquals(new BigDecimal("100.00"), scores.get("A").pricingScore());
        assertEquals(4, scores.size());
        assertFalse(scores.containsKey("missing"));
    }

    private static void assertScores(Scores scores, String pop, String biz, String coverage, String pricing, String opportunity) {
        assertEquals(new BigDecimal(pop), scores.populationScore());
        assertEquals(new BigDecimal(biz), scores.businessScore());
        assertEquals(new BigDecimal(coverage), scores.coverageScore());
        assertEquals(new BigDecimal(pricing), scores.pricingScore());
        assertEquals(new BigDecimal(opportunity), scores.opportunityScore());
    }
}
