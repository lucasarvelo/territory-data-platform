package com.lucasarvelo.territory.writer;

import com.lucasarvelo.territory.domain.FuelStationRecord;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;

/** Transactional chunk writer for {@code raw_fuel_stations}. */
public class FuelStationItemWriter implements ItemWriter<FuelStationRecord> {

    private static final String SQL = """
            INSERT INTO raw_fuel_stations (
                snapshot_id, station_id, brand, address, town, municipality_name, municipality_code,
                province, province_code, postal_code, latitude, longitude, diesel_a, petrol_95, sale_type, schedule
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (snapshot_id, station_id) DO UPDATE SET
                brand = EXCLUDED.brand,
                address = EXCLUDED.address,
                town = EXCLUDED.town,
                municipality_name = EXCLUDED.municipality_name,
                municipality_code = EXCLUDED.municipality_code,
                province = EXCLUDED.province,
                province_code = EXCLUDED.province_code,
                postal_code = EXCLUDED.postal_code,
                latitude = EXCLUDED.latitude,
                longitude = EXCLUDED.longitude,
                diesel_a = EXCLUDED.diesel_a,
                petrol_95 = EXCLUDED.petrol_95,
                sale_type = EXCLUDED.sale_type,
                schedule = EXCLUDED.schedule
            """;

    private final JdbcTemplate jdbcTemplate;
    private final long snapshotId;

    public FuelStationItemWriter(JdbcTemplate jdbcTemplate, long snapshotId) {
        this.jdbcTemplate = jdbcTemplate;
        this.snapshotId = snapshotId;
    }

    @Override
    public void write(Chunk<? extends FuelStationRecord> chunk) {
        List<? extends FuelStationRecord> items = chunk.getItems();
        if (items.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(SQL, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                FuelStationRecord r = items.get(i);
                ps.setLong(1, snapshotId);
                ps.setString(2, r.stationId());
                setNullableString(ps, 3, r.brand());
                setNullableString(ps, 4, r.address());
                setNullableString(ps, 5, r.town());
                setNullableString(ps, 6, r.municipalityName());
                setNullableString(ps, 7, r.municipalityCode());
                setNullableString(ps, 8, r.province());
                setNullableString(ps, 9, r.provinceCode());
                setNullableString(ps, 10, r.postalCode());
                if (r.latitude() == null) {
                    ps.setNull(11, Types.DOUBLE);
                } else {
                    ps.setDouble(11, r.latitude());
                }
                if (r.longitude() == null) {
                    ps.setNull(12, Types.DOUBLE);
                } else {
                    ps.setDouble(12, r.longitude());
                }
                if (r.dieselA() == null) {
                    ps.setNull(13, Types.NUMERIC);
                } else {
                    ps.setBigDecimal(13, r.dieselA());
                }
                if (r.petrol95() == null) {
                    ps.setNull(14, Types.NUMERIC);
                } else {
                    ps.setBigDecimal(14, r.petrol95());
                }
                setNullableString(ps, 15, r.saleType());
                setNullableString(ps, 16, r.schedule());
            }

            @Override
            public int getBatchSize() {
                return items.size();
            }
        });
    }

    private static void setNullableString(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }
}
