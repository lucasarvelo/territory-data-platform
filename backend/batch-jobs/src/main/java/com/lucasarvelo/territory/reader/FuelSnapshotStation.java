package com.lucasarvelo.territory.reader;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/** Station object inside the curated {@code fuel-stations.json.gz} snapshot. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FuelSnapshotStation(
        String id,
        String brand,
        String address,
        String town,
        String municipality,
        String municipalityCode,
        String province,
        String provinceCode,
        String postalCode,
        Double latitude,
        Double longitude,
        BigDecimal dieselA,
        BigDecimal petrol95,
        String saleType,
        String schedule) {
}
