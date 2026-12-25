package com.lucasarvelo.territory.source;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Resolves MITECO stations (province code + municipality name) to 5-digit INE
 * municipality codes using the raw population/companies data already ingested.
 */
public final class MunicipalityIndex {

    public record MunicipalityName(String code, String name) {
    }

    private final Map<String, String> lookup;
    private final Set<String> codes;

    private MunicipalityIndex(Map<String, String> lookup, Set<String> codes) {
        this.lookup = lookup;
        this.codes = codes;
    }

    public static MunicipalityIndex empty() {
        return new MunicipalityIndex(Map.of(), Set.of());
    }

    public static MunicipalityIndex fromEntries(List<MunicipalityName> entries) {
        Map<String, String> lookup = new HashMap<>();
        Set<String> codes = new HashSet<>();
        for (MunicipalityName entry : entries) {
            if (entry.code() == null || entry.code().length() < 2) {
                continue;
            }
            String code = entry.code().trim();
            if (code.length() != 5) {
                continue;
            }
            codes.add(code);
            String provinceCode = code.substring(0, 2);
            for (String variant : NameNormalizer.variants(entry.name())) {
                lookup.putIfAbsent(provinceCode + "|" + variant, code);
            }
        }
        return new MunicipalityIndex(lookup, codes);
    }

    /** Loads municipality names from the latest population and companies snapshots. */
    public static MunicipalityIndex load(JdbcClient jdbc) {
        List<MunicipalityName> entries = jdbc.sql("""
                        SELECT municipality_code AS code, municipality_name AS name
                        FROM raw_population
                        WHERE snapshot_id = (SELECT MAX(id) FROM source_snapshots WHERE source = 'population')
                        UNION
                        SELECT municipality_code AS code, municipality_name AS name
                        FROM raw_companies
                        WHERE snapshot_id = (SELECT MAX(id) FROM source_snapshots WHERE source = 'companies')
                        """)
                .query((rs, rowNum) -> new MunicipalityName(rs.getString("code"), rs.getString("name")))
                .list();
        return fromEntries(entries);
    }

    public Optional<String> resolveByCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String trimmed = code.trim();
        return trimmed.length() == 5 && codes.contains(trimmed) ? Optional.of(trimmed) : Optional.empty();
    }

    public Optional<String> resolve(String provinceCode, String municipalityName) {
        if (provinceCode == null || provinceCode.isBlank() || municipalityName == null || municipalityName.isBlank()) {
            return Optional.empty();
        }
        String pc = provinceCode.trim();
        if (pc.length() == 1) {
            pc = "0" + pc;
        }
        for (String variant : NameNormalizer.variants(municipalityName)) {
            String code = lookup.get(pc + "|" + variant);
            if (code != null) {
                return Optional.of(code);
            }
        }
        return Optional.empty();
    }
}
