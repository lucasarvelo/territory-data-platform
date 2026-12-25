package com.lucasarvelo.territory.api.service;

import com.lucasarvelo.territory.api.dto.ApiDtos.RunSummary;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;

/** Shared JDBC helpers for pipeline run rows and timestamps. */
final class RunMapper {

    static final String RUN_COLUMNS = """
            id, job_name, trigger_source, status, started_at, finished_at, duration_ms,
            read_count, write_count, skipped_count, message, job_execution_id
            """;

    private RunMapper() {
    }

    static RunSummary mapRun(ResultSet rs) throws SQLException {
        return new RunSummary(
                rs.getLong("id"),
                rs.getString("job_name"),
                rs.getString("trigger_source"),
                rs.getString("status"),
                instant(rs, "started_at"),
                instant(rs, "finished_at"),
                nullableLong(rs, "duration_ms"),
                rs.getLong("read_count"),
                rs.getLong("write_count"),
                rs.getLong("skipped_count"),
                rs.getString("message"),
                nullableLong(rs, "job_execution_id"));
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
