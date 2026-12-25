-- Territory Data Platform — core pipeline, snapshot, raw and mart tables.
-- All statements are idempotent so the schema can be created by Flyway on any app start
-- (platform-api standalone or batch-runner task under Spring Cloud Data Flow).

CREATE TABLE IF NOT EXISTS pipeline_runs (
    id BIGSERIAL PRIMARY KEY,
    job_name VARCHAR(80) NOT NULL,
    trigger_source VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ,
    duration_ms BIGINT,
    read_count BIGINT NOT NULL DEFAULT 0,
    write_count BIGINT NOT NULL DEFAULT 0,
    skipped_count BIGINT NOT NULL DEFAULT 0,
    message TEXT,
    job_execution_id BIGINT
);
CREATE INDEX IF NOT EXISTS idx_pipeline_runs_started ON pipeline_runs (started_at DESC);
CREATE INDEX IF NOT EXISTS idx_pipeline_runs_job ON pipeline_runs (job_name, started_at DESC);

CREATE TABLE IF NOT EXISTS pipeline_run_steps (
    id BIGSERIAL PRIMARY KEY,
    run_id BIGINT NOT NULL REFERENCES pipeline_runs (id) ON DELETE CASCADE,
    step_order INT NOT NULL DEFAULT 0,
    step_name VARCHAR(120) NOT NULL,
    status VARCHAR(20) NOT NULL,
    read_count BIGINT NOT NULL DEFAULT 0,
    write_count BIGINT NOT NULL DEFAULT 0,
    skipped_count BIGINT NOT NULL DEFAULT 0,
    duration_ms BIGINT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    exit_message TEXT
);
CREATE INDEX IF NOT EXISTS idx_pipeline_run_steps_run ON pipeline_run_steps (run_id, step_order);

CREATE TABLE IF NOT EXISTS source_snapshots (
    id BIGSERIAL PRIMARY KEY,
    source VARCHAR(40) NOT NULL,
    mode VARCHAR(20) NOT NULL,
    fetched_at TIMESTAMPTZ NOT NULL,
    source_url TEXT,
    row_count BIGINT NOT NULL DEFAULT 0,
    skipped_count BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'RUNNING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_source_snapshots_source ON source_snapshots (source, id DESC);

CREATE TABLE IF NOT EXISTS raw_population (
    snapshot_id BIGINT NOT NULL REFERENCES source_snapshots (id) ON DELETE CASCADE,
    municipality_code CHAR(5) NOT NULL,
    municipality_name TEXT NOT NULL,
    year INT NOT NULL,
    population INT NOT NULL,
    PRIMARY KEY (snapshot_id, municipality_code)
);

CREATE TABLE IF NOT EXISTS raw_companies (
    snapshot_id BIGINT NOT NULL REFERENCES source_snapshots (id) ON DELETE CASCADE,
    municipality_code CHAR(5) NOT NULL,
    municipality_name TEXT NOT NULL,
    province TEXT NOT NULL,
    year INT NOT NULL,
    companies INT NOT NULL,
    PRIMARY KEY (snapshot_id, municipality_code)
);

CREATE TABLE IF NOT EXISTS raw_fuel_stations (
    snapshot_id BIGINT NOT NULL REFERENCES source_snapshots (id) ON DELETE CASCADE,
    station_id VARCHAR(40) NOT NULL,
    brand TEXT,
    address TEXT,
    town TEXT,
    municipality_name TEXT,
    municipality_code CHAR(5),
    province TEXT,
    province_code CHAR(2),
    postal_code VARCHAR(12),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    diesel_a NUMERIC(7,3),
    petrol_95 NUMERIC(7,3),
    sale_type VARCHAR(12),
    schedule TEXT,
    PRIMARY KEY (snapshot_id, station_id)
);
CREATE INDEX IF NOT EXISTS idx_raw_fuel_municipality ON raw_fuel_stations (snapshot_id, municipality_code);

CREATE TABLE IF NOT EXISTS mart_territory_profile (
    municipality_code CHAR(5) PRIMARY KEY,
    municipality_name TEXT NOT NULL,
    province VARCHAR(120) NOT NULL,
    province_code CHAR(2) NOT NULL,
    population INT NOT NULL,
    companies INT NOT NULL,
    fuel_station_count INT NOT NULL DEFAULT 0,
    avg_diesel_price NUMERIC(7,3),
    avg_petrol95_price NUMERIC(7,3),
    min_diesel_price NUMERIC(7,3),
    max_diesel_price NUMERIC(7,3),
    diesel_price_spread NUMERIC(7,3),
    stations_per_10k_population NUMERIC(12,4) NOT NULL DEFAULT 0,
    population_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    business_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    coverage_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    pricing_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    opportunity_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    eligible BOOLEAN NOT NULL DEFAULT FALSE,
    data_quality_flag VARCHAR(10) NOT NULL DEFAULT 'PASS',
    data_quality_notes TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_mart_opportunity ON mart_territory_profile (opportunity_score DESC);
CREATE INDEX IF NOT EXISTS idx_mart_province ON mart_territory_profile (province);
CREATE INDEX IF NOT EXISTS idx_mart_name ON mart_territory_profile (municipality_name);

CREATE TABLE IF NOT EXISTS mart_province_summary (
    province VARCHAR(120) PRIMARY KEY,
    province_code CHAR(2) NOT NULL,
    municipality_count INT NOT NULL,
    population BIGINT NOT NULL,
    companies BIGINT NOT NULL,
    fuel_station_count INT NOT NULL,
    avg_diesel_price NUMERIC(7,3),
    avg_petrol95_price NUMERIC(7,3),
    avg_opportunity_score NUMERIC(6,2) NOT NULL,
    top_municipality TEXT,
    top_municipality_code CHAR(5),
    top_opportunity_score NUMERIC(6,2),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS data_quality_results (
    id BIGSERIAL PRIMARY KEY,
    run_id BIGINT REFERENCES pipeline_runs (id) ON DELETE CASCADE,
    check_name VARCHAR(80) NOT NULL,
    dimension VARCHAR(40) NOT NULL,
    status VARCHAR(10) NOT NULL CHECK (status IN ('PASS', 'WARN', 'FAIL')),
    affected_count BIGINT NOT NULL DEFAULT 0,
    total_count BIGINT NOT NULL DEFAULT 0,
    pass_rate NUMERIC(6,2) NOT NULL DEFAULT 100,
    threshold VARCHAR(160),
    detail TEXT,
    checked_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_dq_run ON data_quality_results (run_id);
CREATE INDEX IF NOT EXISTS idx_dq_checked ON data_quality_results (checked_at DESC);
