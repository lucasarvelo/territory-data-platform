package com.lucasarvelo.territory.source;

import com.lucasarvelo.territory.config.PipelineProperties;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Static metadata for the public data sources and attribution. */
public final class SourceCatalog {

    public static final String POPULATION = "population";
    public static final String COMPANIES = "companies";
    public static final String FUEL = "fuel";

    public record Definition(
            String key,
            String name,
            String dataset,
            String description,
            String snapshotFile,
            String accept,
            String license,
            String attribution) {
    }

    private static final Map<String, Definition> DEFINITIONS = new LinkedHashMap<>();

    static {
        register(new Definition(
                POPULATION,
                "INE population by municipality",
                "INE table 29005 (Municipios;Sexo;Periodo;Total)",
                "Municipality population for the latest published year (Sexo=Total).",
                "population.csv.gz",
                null,
                "INE, CC BY 4.0",
                "Instituto Nacional de Estadística (INE), table 29005, CC BY 4.0"));
        register(new Definition(
                COMPANIES,
                "INE companies by municipality",
                "INE table 4721 (Totales Territoriales;Provincias;Municipios;Grupos CNAE;Periodo;Total)",
                "Companies per municipality for the latest published year (Grupo CNAE=Total).",
                "companies.csv.gz",
                null,
                "INE, CC BY 4.0",
                "Instituto Nacional de Estadística (INE), table 4721, CC BY 4.0"));
        register(new Definition(
                FUEL,
                "MITECO fuel station prices",
                "MITECO Precios Carburantes — Estaciones Terrestres",
                "Fuel station locations and diesel/petrol prices; municipality resolved to INE code.",
                "fuel-stations.json.gz",
                "application/json",
                "Spanish public-sector information reuse (MITECO)",
                "Ministerio para la Transición Ecológica y el Reto Demográfico (MITECO), Precios de Carburantes"));
    }

    private SourceCatalog() {
    }

    private static void register(Definition definition) {
        DEFINITIONS.put(definition.key(), definition);
    }

    public static Optional<Definition> find(String key) {
        return Optional.ofNullable(DEFINITIONS.get(key));
    }

    public static Definition get(String key) {
        return find(key).orElseThrow(() -> new IllegalArgumentException("Unknown source: " + key));
    }

    public static Map<String, Definition> all() {
        return java.util.Collections.unmodifiableMap(DEFINITIONS);
    }

    public static String liveUrl(PipelineProperties properties, String key) {
        PipelineProperties.Sources s = properties.getSources();
        return switch (key) {
            case POPULATION -> s.getPopulationUrl();
            case COMPANIES -> s.getCompaniesUrl();
            case FUEL -> s.getFuelUrl();
            default -> throw new IllegalArgumentException("Unknown source: " + key);
        };
    }
}
