package com.lucasarvelo.territory.domain;

/** Normalized row written to {@code raw_population}. */
public record PopulationRecord(String municipalityCode, String municipalityName, int year, int population) {
}
