package com.lucasarvelo.territory.domain;

import java.math.BigDecimal;

/** Row of {@code mart_territory_profile}. */
public record TerritoryProfile(
        String municipalityCode,
        String municipalityName,
        String province,
        String provinceCode,
        int population,
        int companies,
        int fuelStationCount,
        BigDecimal avgDieselPrice,
        BigDecimal avgPetrol95Price,
        BigDecimal minDieselPrice,
        BigDecimal maxDieselPrice,
        BigDecimal dieselPriceSpread,
        BigDecimal stationsPer10kPopulation,
        BigDecimal populationScore,
        BigDecimal businessScore,
        BigDecimal coverageScore,
        BigDecimal pricingScore,
        BigDecimal opportunityScore,
        boolean eligible,
        String dataQualityFlag,
        String dataQualityNotes) {
}
