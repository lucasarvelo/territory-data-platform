package com.lucasarvelo.territory.domain;

/** Outcome of a mart build: row counts plus the DQ summary. */
public record MartBuildResult(int territoryCount, int provinceCount, DqSummary dq) {
}
