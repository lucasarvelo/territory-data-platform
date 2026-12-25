package com.lucasarvelo.territory.domain;

import java.math.BigDecimal;

/** Normalized row written to {@code raw_fuel_stations}. */
public record FuelStationRecord(
        String stationId,
        String brand,
        String address,
        String town,
        String municipalityName,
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
