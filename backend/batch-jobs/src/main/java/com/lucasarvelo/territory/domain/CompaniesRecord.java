package com.lucasarvelo.territory.domain;

/** Normalized row written to {@code raw_companies}. */
public record CompaniesRecord(
        String municipalityCode,
        String municipalityName,
        String province,
        int year,
        int companies) {
}
