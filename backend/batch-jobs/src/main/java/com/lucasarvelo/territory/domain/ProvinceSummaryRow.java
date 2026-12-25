package com.lucasarvelo.territory.domain;

import java.math.BigDecimal;

/** Row of {@code mart_province_summary}. */
public record ProvinceSummaryRow(
        String province,
        String provinceCode,
        int municipalityCount,
        long population,
        long companies,
        int fuelStationCount,
        BigDecimal avgDieselPrice,
        BigDecimal avgPetrol95Price,
        BigDecimal avgOpportunityScore,
        String topMunicipality,
        String topMunicipalityCode,
        BigDecimal topOpportunityScore) {
}
