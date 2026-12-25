package com.lucasarvelo.territory.domain;

/** Aggregate counts over the data-quality checks of a mart build. */
public record DqSummary(int pass, int warn, int fail) {

    public int total() {
        return pass + warn + fail;
    }

    public double passRate() {
        int total = total();
        if (total == 0) {
            return 0.0;
        }
        return Math.round((pass * 10000.0) / total) / 100.0;
    }
}
