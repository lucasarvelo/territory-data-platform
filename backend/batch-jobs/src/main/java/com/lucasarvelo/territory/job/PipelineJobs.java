package com.lucasarvelo.territory.job;

import java.util.List;
import java.util.Optional;

/** Job names and refresh order shared by the API, the SCDF task runner and the listener catalog. */
public final class PipelineJobs {

    public static final String INGEST_POPULATION = "ingestPopulationJob";
    public static final String INGEST_COMPANIES = "ingestCompaniesJob";
    public static final String INGEST_FUEL_PRICES = "ingestFuelPricesJob";
    public static final String BUILD_MARTS = "buildMartsJob";

    public static final List<String> ALL = List.of(INGEST_POPULATION, INGEST_COMPANIES, INGEST_FUEL_PRICES, BUILD_MARTS);

    public static final List<String> REFRESH_ORDER = ALL;

    private PipelineJobs() {
    }

    /** @return source key for ingest jobs, empty for buildMartsJob. */
    public static Optional<String> sourceFor(String jobName) {
        return switch (jobName) {
            case INGEST_POPULATION -> Optional.of("population");
            case INGEST_COMPANIES -> Optional.of("companies");
            case INGEST_FUEL_PRICES -> Optional.of("fuel");
            default -> Optional.empty();
        };
    }
}
