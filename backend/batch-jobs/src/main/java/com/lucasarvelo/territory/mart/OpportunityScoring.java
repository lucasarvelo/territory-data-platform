package com.lucasarvelo.territory.mart;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Opportunity score formula.
 *
 * <p>Percentile ranks are computed over <strong>eligible</strong> municipalities only
 * (population &gt; 0 and companies &gt; 0):</p>
 * <pre>
 *   population_score = percentileRank(population)          weight 30%
 *   business_score   = percentileRank(companies)           weight 35%
 *   coverage_score   = 1 - percentileRank(stations/10k)    weight 20%   (coverage gap)
 *   pricing_score    = percentileRank(diesel price spread) weight 15%
 *   opportunity      = 100 * (0.30*pop + 0.35*biz + 0.20*coverage + 0.15*pricing)
 * </pre>
 *
 * <p>Components are stored on a 0–100 scale and rounded to 2 decimals. Ties share the
 * lowest rank ({@code (minRank - 1) / (n - 1)}); a single eligible municipality scores 0.
 * Municipalities without a station have a diesel spread of 0 (lowest pricing percentile).</p>
 */
public final class OpportunityScoring {

    public static final double POPULATION_WEIGHT = 0.30;
    public static final double BUSINESS_WEIGHT = 0.35;
    public static final double COVERAGE_WEIGHT = 0.20;
    public static final double PRICING_WEIGHT = 0.15;

    private OpportunityScoring() {
    }

    public record Input(
            String key,
            double population,
            double companies,
            double stationsPer10kPopulation,
            double dieselPriceSpread) {
    }

    public record Scores(
            BigDecimal populationScore,
            BigDecimal businessScore,
            BigDecimal coverageScore,
            BigDecimal pricingScore,
            BigDecimal opportunityScore) {
    }

    public static Map<String, Scores> score(List<Input> eligible) {
        Map<String, Scores> result = new LinkedHashMap<>();
        int n = eligible.size();
        if (n == 0) {
            return result;
        }
        double[] population = new double[n];
        double[] companies = new double[n];
        double[] density = new double[n];
        double[] spread = new double[n];
        for (int i = 0; i < n; i++) {
            Input input = eligible.get(i);
            population[i] = input.population();
            companies[i] = input.companies();
            density[i] = input.stationsPer10kPopulation();
            spread[i] = input.dieselPriceSpread();
        }
        double[] populationRank = percentileRanks(population);
        double[] businessRank = percentileRanks(companies);
        double[] densityRank = percentileRanks(density);
        double[] pricingRank = percentileRanks(spread);
        for (int i = 0; i < n; i++) {
            double coverageGapRank = 1.0 - densityRank[i];
            double opportunity = 100.0 * (POPULATION_WEIGHT * populationRank[i]
                    + BUSINESS_WEIGHT * businessRank[i]
                    + COVERAGE_WEIGHT * coverageGapRank
                    + PRICING_WEIGHT * pricingRank[i]);
            result.put(eligible.get(i).key(), new Scores(
                    percentage(populationRank[i]),
                    percentage(businessRank[i]),
                    percentage(coverageGapRank),
                    percentage(pricingRank[i]),
                    round2(opportunity)));
        }
        return result;
    }

    /**
     * Percentile rank of each value with ties sharing the lowest rank:
     * {@code (minRank - 1) / (n - 1)} where rank is 1-based.
     */
    public static double[] percentileRanks(double[] values) {
        int n = values.length;
        double[] ranks = new double[n];
        if (n <= 1) {
            return ranks;
        }
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator.comparingDouble(i -> values[i]));
        int i = 0;
        while (i < n) {
            int j = i;
            while (j + 1 < n && Double.compare(values[order[j + 1]], values[order[i]]) == 0) {
                j++;
            }
            double rank = (double) i / (n - 1);
            for (int k = i; k <= j; k++) {
                ranks[order[k]] = rank;
            }
            i = j + 1;
        }
        return ranks;
    }

    private static BigDecimal percentage(double rank) {
        return round2(rank * 100.0);
    }

    private static BigDecimal round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }
}
