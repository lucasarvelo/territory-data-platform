package com.lucasarvelo.territory.domain;

import java.math.BigDecimal;

/** One data-quality check result produced by a mart build run. */
public record QualityCheckResult(
        String checkName,
        String dimension,
        String status,
        long affectedCount,
        long totalCount,
        BigDecimal passRate,
        String threshold,
        String detail) {
}
