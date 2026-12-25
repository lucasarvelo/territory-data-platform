# Territory Data Platform — Build Brief

Product: **Territory Data Platform** — a Spring Batch + Spring Cloud Data Flow pipeline that turns Spanish public open data into territory opportunity marts, plus an operations console to inspect sources, runs, data quality, and results.

Read `../ARCHITECTURE.md` and `../DESIGN_SYSTEM.md` first.

## Data sources (real, public, keyless)

- **INE population by municipality** — table 29005 CSV: `https://www.ine.es/jaxiT3/files/t/csv_bdsc/29005.csv` (27MB; columns `Municipios;Sexo;Periodo;Total`; municipality format `"44001 Ababuj"`; use latest year and `Sexo=Total`). License: INE, CC BY 4.0.
- **INE companies by municipality and activity** — table 4721 CSV: `https://www.ine.es/jaxiT3/files/t/csv_bdsc/4721.csv` (90MB, ~1.13M rows; columns `Totales Territoriales;Provincias;Municipios;Grupos CNAE;Periodo;Total`; filter `Municipios` non-empty, latest `Periodo`, `Grupos CNAE = Total`; handle one malformed row; municipality format `"01001 Alegría-Dulantzi"`; province `"01 Araba/Álava"`). License: INE, CC BY 4.0.
- **MITECO fuel station prices** — `https://energia.serviciosmin.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/` with `Accept: application/json` (12MB; `Fecha` + `ListaEESSPrecio` ~11,553 stations; fields include `IDEESS`, `Rótulo`, `Dirección`, `Horario`, `Localidad`, `Municipio`, `IDMunicipio`, `Provincia`, `IDProvincia`, `C.P.`, `Latitud`, `Longitud (WGS84)` with comma decimals, `Tipo Venta`, `Precio Gasoleo A`, `Precio Gasolina 95 E5`, and many other price fields). Reuse per Spanish public-sector reuse policy; attribute MITECO.
- **Other sources:** architecture should allow adding sources via plug-in job modules, but do not add extra integrations for MVP.

### Snapshot mode + live mode

- Default runtime mode: `snapshot` (fast, reproducible, cloud-demo friendly): jobs read bundled curated snapshots in `data/samples/` (gzip). Provide `scripts/refresh-sample-data.py` (Python stdlib only) that fetches live sources, filters/curates them, and writes the gzipped snapshots + `manifest.json` (fetchedAt, source URLs, original/filtered counts, attribution). Run it now to generate and commit the sample files:
  - `population.csv.gz`: `municipality_code,municipality_name,year,population` (~8,138 rows, latest year, Sexo=Total).
  - `companies.csv.gz`: `municipality_code,municipality_name,province,year,companies` (~7,319 rows, latest year, Total CNAE group).
  - `fuel-stations.json.gz`: normalized station array from the live JSON (id, brand, address, town, municipality, municipalityCode, province, provinceCode, postalCode, latitude, longitude, dieselA, petrol95, saleType, schedule; convert comma decimals; keep stations even when prices are blank), plus source `fecha`.
  - `manifest.json`.
- Config property `pipeline.sources.mode=snapshot|live` (env `PIPELINE_SOURCES_MODE`, default `snapshot`). Live mode must fetch the live URLs and process them with the same jobs (streaming/bounded memory; don't load 90MB into a List if avoidable). Tests use tiny fixture files in `src/test/resources`.
- Attribution must appear in the UI/README: INE (CC BY 4.0), MITECO (reuse policy).

## Architecture

Maven multi-module backend:

```text
backend/
  pom.xml (parent, java 21, Spring Boot 3.5.16)
  batch-jobs/       shared Spring Batch jobs, readers/processors/writers, source fetchers, scoring, DQ, run journaling
  batch-runner/     Spring Cloud Task/Spring Boot task entrypoint for SCDF (non-web, runs --spring.batch.job.name=...)
  platform-api/     Spring Boot REST API + standalone runner + SPA host
frontend/           Vite React 19 + TS ops console
data/samples/       committed curated snapshots (gzip) + manifest
scdf/               real SCDF local orchestration assets + README
scripts/            refresh-sample-data.py, helper scripts
```

Batch jobs (all in `batch-jobs`, each records a `pipeline_runs` row and `source_snapshots` row):

1. `ingestPopulationJob` → `raw_population` (snapshot_id, municipality_code, municipality_name, year, population)
2. `ingestCompaniesJob` → `raw_companies` (snapshot_id, municipality_code, municipality_name, province, year, companies)
3. `ingestFuelPricesJob` → `raw_fuel_stations` (snapshot_id, station_id, brand, address, town, municipality_name, municipality_code, province, province_code, postal_code, latitude, longitude, diesel_a, petrol_95, sale_type, schedule)
4. `buildMartsJob` → rebuilds `mart_territory_profile`, `mart_province_summary`, and writes `data_quality_results`.

Requirements:
- Chunk-oriented steps, transactional writers, idempotent re-runs (replace latest snapshot/mart data; no duplicate rows), skip/record malformed rows, record read/write/skip counts. Input streams closed.
- **Territory mart** (`mart_territory_profile`, PK municipality_code): municipality_name, province, population, companies, fuel_station_count, avg_diesel_price, avg_petrol95_price, min_diesel_price, max_diesel_price, diesel_price_spread, stations_per_10k_population, score components (population_score, business_score, coverage_score, pricing_score), opportunity_score 0–100, updated_at. Opportunity score formula (documented in code/README): percentile ranks over eligible municipalities (population > 0 and companies > 0) — 30% population, 35% companies, 20% coverage gap (1 − percentile rank of stations per 10k population), 15% price dispersion (percentile rank of diesel price spread); null price metrics when no stations; stations_per_10k = stations / population * 10000. Implement clearly and unit-test the formula.
- **Province mart** (`mart_province_summary`, PK province): province, municipality_count, population, companies, fuel_station_count, avg_diesel_price, avg_petrol95_price, avg_opportunity_score, top_municipality, updated_at.
- **Data quality** (`data_quality_results` per build run): checks such as required source rows > 0, municipality codes are 5 digits, no duplicate municipality codes, population > 0, companies >= 0, fuel price plausibility (0.5–5.0 €/L when present), latitude/longitude within Spain bounds (lat 27–44.5, lon -18.5–4.5), unmatched fuel stations vs population/companies, latest source years aligned. Each result: check_name, status PASS/WARN/FAIL, affected_count, detail, checked_at, run_id.
- **Run journal:** `pipeline_runs` (id, run_type/job name, trigger MANUAL|SCDF|STARTUP|SCHEDULED, status RUNNING|SUCCESS|WARN|FAILED, started_at, finished_at, duration_ms, read_count, write_count, skipped_count, message, job_execution_id). Update even on failure. `source_snapshots` records source, mode, fetched_at, source_url, row_count, skipped_count.

### Standalone vs SCDF

- `platform-api` is the standalone app: REST API + SPA + a `POST /api/pipeline/refresh` endpoint that runs `buildMartsJob` after the three ingest jobs sequentially in a guarded single-thread executor (409 if a refresh is already running; 202 accepted otherwise). `spring.batch.job.enabled=false` in the API profile, `pipeline.autorun-on-startup` property (default false; docker-compose sets true so a fresh demo database is populated on first start). It must not run jobs twice or deadlock on startup.
- `batch-runner` is the SCDF task app: spring-cloud-starter-task + batch-jobs; non-web mode; runs the job named by `--spring.batch.job.name=<job>`, accepts `--pipeline.trigger=SCDF` and source mode/snapshot path properties; returns proper exit code. Same DB config; update schema via Flyway on task startup. Test it locally: `java -jar batch-runner.jar --spring.batch.job.name=ingestPopulationJob --spring.main.web-application-type=none` etc. against Postgres.
- `scdf/`: document and provide real orchestration assets for Spring Cloud Data Flow 2.11.5 (SCDF supports Boot 3 task apps with `--bootVersion 3`): `docker-compose.yml` or documented local SCDF run, `register-apps.sh` (register task apps — same batch-runner jar registered under names `ingest-population`, `ingest-companies`, `ingest-fuel-prices`, `build-marts` with appropriate job-name args), `run-pipeline.sh` or SCDF task definitions/launch commands, and a README explaining SCDF is the orchestration showcase while the single container is the live-demo path. Ensure scripts are syntactically correct; if an SCDF local container platform cannot be fully verified in this environment, say so honestly in README and keep the task apps/registration scripts accurate.

## REST API (for the SPA)

- `GET /api/overview` — totals: municipalities, companies, population, fuel stations, avg diesel/petrol, latest source date, last refresh status/time, DQ summary (pass/warn/fail counts), top 8 municipalities by opportunity score, province highlights.
- `GET /api/territories?page=0&size=25&search=&province=&sort=opportunity|population|companies|stations|diesel|name&dir=asc|desc` — paged; returns `items,total,page,size`. Each item includes mart fields + score components.
- `GET /api/provinces` — province mart rows.
- `GET /api/runs?limit=20` and `GET /api/runs/{id}` (if useful).
- `GET /api/quality` — latest build's DQ results + run metadata.
- `GET /api/sources` — source metadata/attribution/mode + latest snapshot info.
- `POST /api/pipeline/refresh` — 202 `{accepted:true}` or 409 `{error:"refresh_in_progress"}`; guarded async refresh (only when standalone mode/trigger enabled).
- Consistent error JSON; max page size 100; input validation; no leaked stack traces.

## Frontend — Operations Console

Use `DESIGN_SYSTEM.md`. App shell: dark Obsidian sidebar with prism mark, product name "Territory Data Platform", subtitle "Open-data pipeline · Lucas Arvelo"; light stone workspace; footer attribution. Nav: Overview, Territories, Provinces, Pipeline, Data Quality.

- **Overview:** KPI cards (municipalities, population, companies, fuel stations, avg diesel/petrol, municipalities with DQ warnings); source status strip (INE population, INE companies, MITECO fuel — last snapshot/count); top opportunities table; province bar chart (top provinces by opportunity/avg diesel); pipeline CTA (Run refresh) with progress/status feedback; small architecture/lineage strip (Sources → Batch jobs → Marts → Console).
- **Territories:** search + province filter + sortable columns + pagination table; opportunity score pill; detail drawer/panel for a row showing score components and price metrics; formatting for Spain (EUR/liter with 3 decimals, thousands separators); empty/loading/error states.
- **Provinces:** cards/tables with population, companies, stations, avg prices, opportunity; Recharts bar chart comparing average diesel/petrol by province and opportunity score (palette per design guide).
- **Pipeline:** run history table (job, trigger, status, started/duration, read/write/skipped, message) auto-refresh after triggering; job flow explanation (4 jobs) and SCDF vs standalone note; manual refresh button with disabled/busy state.
- **Data Quality:** latest DQ run cards/table with PASS/WARN/FAIL badges, affected counts, details; status summary.
- Use React Router, accessible tables/buttons/forms, `aria-live` for async feedback, visible focus, skeleton/loading messages, responsive layout (tables horizontal scroll or cards on mobile), no overflow at 360–1440px.

## Tests & verification

- Backend tests: small fixture snapshot files in test resources; tests for each job's parsing/filtering/counters, score formula, mart/province aggregation, DQ checks, idempotent rerun, refresh conflict/acceptance, API overview/territories pagination+search+sort/provinces/quality/sources, batch-runner job selection if practical. Use Testcontainers PostgreSQL.
- Frontend tests: formatters, API client/search/filter behavior for TerritoryTable, KPIs/Overview rendering, Pipeline run status and refresh button disabled/busy state, empty/error states. Meaningful assertions (no snapshots-only).
- Run `mvn test`, `npm test`, `npm run build`. Run `docker compose up --build -d`, wait for `/actuator/health`, verify UI and API return real curated data; check logs; then `docker compose down -v`? Leave repo clean (no running containers required at handoff; if you leave it up, report it).
- README: clear architecture/tradeoffs/deploy/limitations + attribution. Commit on `main`.
