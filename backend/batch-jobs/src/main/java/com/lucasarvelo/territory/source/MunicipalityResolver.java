package com.lucasarvelo.territory.source;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Loads a fresh {@link MunicipalityIndex} from the raw tables for the current fuel ingestion step. */
@Component
public class MunicipalityResolver {

    private final JdbcClient jdbcClient;

    public MunicipalityResolver(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public MunicipalityIndex loadIndex() {
        return MunicipalityIndex.load(jdbcClient);
    }
}
