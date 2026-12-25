package com.lucasarvelo.territory.api.service;

import com.lucasarvelo.territory.api.dto.ApiDtos.ProvinceSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.List;

/** Province mart rows. */
@Service
public class ProvinceService {

    private final JdbcClient jdbc;

    public ProvinceService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ProvinceSummary> list() {
        return jdbc.sql("""
                        SELECT province, province_code, municipality_count, population, companies, fuel_station_count,
                               avg_diesel_price, avg_petrol95_price, avg_opportunity_score, top_municipality,
                               top_municipality_code, top_opportunity_score, updated_at
                        FROM mart_province_summary
                        ORDER BY avg_opportunity_score DESC, province ASC
                        """)
                .query((rs, rowNum) -> new ProvinceSummary(
                        rs.getString("province"),
                        rs.getString("province_code"),
                        rs.getInt("municipality_count"),
                        rs.getLong("population"),
                        rs.getLong("companies"),
                        rs.getInt("fuel_station_count"),
                        rs.getBigDecimal("avg_diesel_price"),
                        rs.getBigDecimal("avg_petrol95_price"),
                        rs.getBigDecimal("avg_opportunity_score"),
                        rs.getString("top_municipality"),
                        rs.getString("top_municipality_code"),
                        rs.getBigDecimal("top_opportunity_score"),
                        RunMapper.instant(rs, "updated_at")))
                .list();
    }
}
