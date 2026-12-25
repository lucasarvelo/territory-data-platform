package com.lucasarvelo.territory.api.service;

import com.lucasarvelo.territory.api.dto.ApiDtos.TerritoriesResponse;
import com.lucasarvelo.territory.api.dto.ApiDtos.TerritoryItem;
import com.lucasarvelo.territory.api.error.ApiExceptions.BadRequestException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/** Paged, searchable, sortable territory mart query with a strict whitelist for sort columns. */
@Service
public class TerritoryService {

    private static final int MAX_PAGE_SIZE = 100;

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "opportunity", "opportunity_score",
            "population", "population",
            "companies", "companies",
            "stations", "fuel_station_count",
            "diesel", "avg_diesel_price",
            "name", "municipality_name",
            "code", "municipality_code");

    private static final String SELECT_COLUMNS = """
            municipality_code, municipality_name, province, province_code, population, companies,
            fuel_station_count, avg_diesel_price, avg_petrol95_price, min_diesel_price, max_diesel_price,
            diesel_price_spread, stations_per_10k_population, population_score, business_score,
            coverage_score, pricing_score, opportunity_score, eligible, data_quality_flag,
            data_quality_notes, updated_at
            """;

    private final JdbcClient jdbc;

    public TerritoryService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public TerritoriesResponse query(int page, int size, String search, String province, String dq, String sort, String dir) {
        if (page < 0) {
            throw new BadRequestException("invalid_page", "page must be 0 or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("invalid_size", "size must be between 1 and 100");
        }
        String sortKey = sort == null || sort.isBlank() ? "opportunity" : sort.trim().toLowerCase();
        String sortColumn = SORT_COLUMNS.get(sortKey);
        if (sortColumn == null) {
            throw new BadRequestException("invalid_sort",
                    "sort must be one of: opportunity, population, companies, stations, diesel, name, code");
        }
        String direction;
        if (dir == null || dir.isBlank()) {
            direction = sortKey.equals("name") || sortKey.equals("code") ? "asc" : "desc";
        } else {
            direction = dir.trim().toLowerCase();
            if (!direction.equals("asc") && !direction.equals("desc")) {
                throw new BadRequestException("invalid_dir", "dir must be 'asc' or 'desc'");
            }
        }

        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        Map<String, Object> params = new HashMap<>();
        if (search != null && !search.isBlank()) {
            String term = search.trim();
            String escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            where.append(" AND (municipality_name ILIKE :search ESCAPE '\\' OR municipality_code LIKE :codeSearch)");
            params.put("search", "%" + escaped + "%");
            params.put("codeSearch", term + "%");
        }
        if (province != null && !province.isBlank()) {
            where.append(" AND (province = :province OR province_code = :province)");
            params.put("province", province.trim());
        }
        if (dq != null && !dq.isBlank()) {
            String flag = dq.trim().toUpperCase();
            if (!flag.equals("PASS") && !flag.equals("WARN")) {
                throw new BadRequestException("invalid_dq", "dq must be 'PASS' or 'WARN'");
            }
            where.append(" AND data_quality_flag = :dq");
            params.put("dq", flag);
        }

        Long total = jdbc.sql("SELECT COUNT(*) FROM mart_territory_profile" + where)
                .params(params)
                .query(Long.class)
                .single();

        Map<String, Object> pageParams = new HashMap<>(params);
        pageParams.put("limit", size);
        pageParams.put("offset", (long) page * size);
        String sql = "SELECT " + SELECT_COLUMNS + " FROM mart_territory_profile" + where
                + " ORDER BY " + sortColumn + " " + direction.toUpperCase()
                + " NULLS LAST, municipality_code ASC LIMIT :limit OFFSET :offset";
        java.util.List<TerritoryItem> items = jdbc.sql(sql)
                .params(pageParams)
                .query((rs, rowNum) -> mapTerritory(rs))
                .list();
        return new TerritoriesResponse(items, total == null ? 0L : total, page, size);
    }

    private static TerritoryItem mapTerritory(ResultSet rs) throws SQLException {
        return new TerritoryItem(
                rs.getString("municipality_code"),
                rs.getString("municipality_name"),
                rs.getString("province"),
                rs.getString("province_code"),
                rs.getInt("population"),
                rs.getInt("companies"),
                rs.getInt("fuel_station_count"),
                rs.getBigDecimal("avg_diesel_price"),
                rs.getBigDecimal("avg_petrol95_price"),
                rs.getBigDecimal("min_diesel_price"),
                rs.getBigDecimal("max_diesel_price"),
                rs.getBigDecimal("diesel_price_spread"),
                rs.getBigDecimal("stations_per_10k_population"),
                rs.getBigDecimal("population_score"),
                rs.getBigDecimal("business_score"),
                rs.getBigDecimal("coverage_score"),
                rs.getBigDecimal("pricing_score"),
                rs.getBigDecimal("opportunity_score"),
                rs.getBoolean("eligible"),
                rs.getString("data_quality_flag"),
                rs.getString("data_quality_notes"),
                RunMapper.instant(rs, "updated_at"));
    }
}
