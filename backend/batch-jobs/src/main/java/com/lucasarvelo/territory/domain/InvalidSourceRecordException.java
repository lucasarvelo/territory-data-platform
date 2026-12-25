package com.lucasarvelo.territory.domain;

/**
 * Thrown by readers/processors for malformed or incomplete source rows. The batch steps
 * are fault tolerant for this exception only, so these rows are skipped and counted in
 * {@code pipeline_runs.skipped_count} / step skip counters.
 */
public class InvalidSourceRecordException extends RuntimeException {

    public InvalidSourceRecordException(String message) {
        super(message);
    }

    public InvalidSourceRecordException(String message, Throwable cause) {
        super(message, cause);
    }
}
