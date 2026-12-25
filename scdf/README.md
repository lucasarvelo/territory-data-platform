# Spring Cloud Data Flow orchestration (2.11.5)

This directory is the **orchestration showcase** for the Territory Data Platform. The
same `batch-runner` jar that runs as a Spring Cloud Task app is registered four times in
Apache-compatible Spring Cloud Data Flow 2.11.5, and the four Spring Batch jobs are
launched as individual SCDF task executions:

```
ingest-population-task   → ingest-population   → ingestPopulationJob
ingest-companies-task    → ingest-companies    → ingestCompaniesJob
ingest-fuel-prices-task  → ingest-fuel-prices  → ingestFuelPricesJob
build-marts-task         → build-marts         → buildMartsJob
```

The live single-container demo (`docker compose up --build` at the repo root) runs the
same four jobs in-process through `POST /api/pipeline/refresh`. SCDF is **not required**
for the live demo; it is documented and scripted here as the production-style batch
orchestration path.

## Files

| File | Purpose |
| --- | --- |
| `Dockerfile` | SCDF 2.11.5 server plus a copied Java 21 JRE, with the local task platform `default` account pointed at Java 21. |
| `docker-compose.yml` | One PostgreSQL 16 database shared by the SCDF server and task apps, plus the Data Flow server on `:9393`. Mounts `../backend/batch-runner/target` at `/apps:ro`. |
| `register-apps.sh` | Waits for SCDF, builds the runner jar if missing, and registers the four task apps with `bootVersion=3`. |
| `run-pipeline.sh` | Creates the four task definitions and launches them sequentially through the Boot 3 launch endpoint, polling until each execution reaches `COMPLETE`. |

## Why a custom SCDF image + Java 21?

The upstream `springcloud/spring-cloud-dataflow-server:2.11.5` image runs **Java 11**.
Boot 3 / Spring Batch 5 task apps need Java 17+ (this project targets Java 21), and the
SCDF **local** task platform launches tasks as child processes inside the server
container. `scdf/Dockerfile` therefore copies the Temurin 21 JRE to
`/opt/java/openjdk21` and configures the local platform account:

```json
{
  "spring.cloud.dataflow.task.platform.local.accounts.default": {
    "javaCmd": "/opt/java/openjdk21/bin/java",
    "javaOpts": "-Xmx512m"
  }
}
```

SCDF itself stays on its bundled JRE; only task launches use Java 21. Streams are
disabled and **Skipper is not required** for task-only orchestration.

## Shared metadata schema (important)

For tasks, SCDF and the task app must point at the **same database**. SCDF 2.11.5
creates two sets of metadata tables; for apps registered with `bootVersion=3` it creates
and uses the `BOOT3_` prefixed set:

- `BOOT3_TASK_EXECUTION`, `BOOT3_TASK_EXECUTION_PARAMS`, `BOOT3_TASK_TASK_BATCH`,
  `BOOT3_TASK_LOCK`, `BOOT3_TASK_SEQ`, …
- `BOOT3_BATCH_JOB_INSTANCE`, `BOOT3_BATCH_JOB_EXECUTION`,
  `BOOT3_BATCH_JOB_EXECUTION_PARAMS`, `BOOT3_BATCH_STEP_EXECUTION`, … (Spring Batch 5 schema)

The backend is aligned with that:

- `batch-runner` defaults to `spring.batch.jdbc.table-prefix=BOOT3_BATCH_` and
  `spring.cloud.task.table-prefix=BOOT3_TASK_`.
- Flyway migrations `V2__spring_batch_schema.sql` and `V3__spring_cloud_task_schema.sql`
  create `IF NOT EXISTS` versions of the same `BOOT3_*` tables, so the jar also works
  standalone on an empty database.
- Flyway runs with `baseline-on-migrate=true` and `baseline-version=0` so the app can
  start against the non-empty SCDF database. SCDF uses its own
  `flyway_schema_history_dataflow` table, so there is no Flyway history conflict.
- SCDF passes `--spring.cloud.task.executionid=<id>` at launch; the task app updates
  that existing `BOOT3_TASK_EXECUTION` row, so SCDF shows status, exit code and linked
  job execution IDs.

## Run it

Prerequisites: Docker + Docker Compose, Maven 3.9 with Java 21+, `curl`, `python3`.

```bash
# 1. Build the task app jar (mounted into the SCDF server container at /apps)
mvn -q -f ../backend/pom.xml -pl batch-runner -am -DskipTests package

# 2. Start PostgreSQL + SCDF server (builds scdf/Dockerfile, pulls SCDF 2.11.5)
docker compose up -d --build

# 3. Register the four task apps (same jar, bootVersion 3)
./register-apps.sh

# 4. Define and launch the four tasks in order, waiting for each to complete
./run-pipeline.sh
```

Then open:

- SCDF dashboard: <http://localhost:9393/dashboard> (Tasks / Executions; use the
  `boot3` schema target where prompted)
- REST task executions: <http://localhost:9393/tasks/executions?schemaTarget=boot3>
- REST job executions: <http://localhost:9393/jobs/executions?schemaTarget=boot3>

Stop everything with `docker compose down -v` (the `-v` removes the `scdf_pgdata` volume).

### Equivalent Data Flow shell commands

If you use the SCDF shell CLI against the same server (`dataflow:>`) rather than the
scripts:

```text
app register --name ingest-population  --type task --uri file:///apps/batch-runner-1.0.0.jar --bootVersion 3
app register --name ingest-companies   --type task --uri file:///apps/batch-runner-1.0.0.jar --bootVersion 3
app register --name ingest-fuel-prices --type task --uri file:///apps/batch-runner-1.0.0.jar --bootVersion 3
app register --name build-marts        --type task --uri file:///apps/batch-runner-1.0.0.jar --bootVersion 3

task create ingest-population-task --definition "ingest-population --spring.batch.job.name=ingestPopulationJob --pipeline.trigger=SCDF"
task create ingest-companies-task --definition "ingest-companies --spring.batch.job.name=ingestCompaniesJob --pipeline.trigger=SCDF"
task create ingest-fuel-prices-task --definition "ingest-fuel-prices --spring.batch.job.name=ingestFuelPricesJob --pipeline.trigger=SCDF"
task create build-marts-task --definition "build-marts --spring.batch.job.name=buildMartsJob --pipeline.trigger=SCDF"

task launch ingest-population-task
task launch ingest-companies-task
task launch ingest-fuel-prices-task
task launch build-marts-task
```

> Boot 3 tasks are launched through the version-aware REST endpoint
> `POST /tasks/executions/launch?name=<task>` (the legacy `POST /tasks/executions`
> endpoint rejects Boot 3 task definitions). The scripts use the Boot 3 endpoint and pass
> `schemaTarget=boot3` when polling `/tasks/executions/{id}`.

## What was verified locally

Verified on 25 Dec 2026 with Docker 29, `springcloud/spring-cloud-dataflow-server:2.11.5`,
PostgreSQL 16 and the `batch-runner-1.0.0.jar` built from this repository:

- SCDF 2.11.5 server starts against PostgreSQL with streams disabled and no Skipper.
- `register-apps.sh` registers the task apps with `bootVersion=3` (HTTP 201).
- `run-pipeline.sh` creates the four task definitions and launches them through
  `POST /tasks/executions/launch`; each execution reports `taskExecutionStatus: COMPLETE`,
  `exitCode: 0` and a linked `jobExecutionIds` entry.
- The task app executes the selected Spring Batch job with trigger `SCDF`, writes
  `pipeline_runs` / `raw_population` rows into the shared `territory` database, and
  records its `BOOT3_TASK_EXECUTION` / `BOOT3_TASK_TASK_BATCH` rows where SCDF reads them.
- A deliberately failing task (unknown `--spring.batch.job.name`) is reported by SCDF as
  `taskExecutionStatus: ERROR` with `exitCode: 1` — the runner publishes an
  `ExitCodeEvent` before `ApplicationReadyEvent` so Spring Cloud Task records the real
  exit code in `BOOT3_TASK_EXECUTION`.
- With the snapshot files bundled on 25 Dec 2026, the clean SCDF run produced
  `mart_territory_profile` = 8,132 rows, `mart_province_summary` = 52 rows,
  `data_quality_results` = 12 checks, and four `pipeline_runs` with trigger `SCDF`
  (ingest jobs `SUCCESS`, `buildMartsJob` `WARN`: 9 PASS / 3 WARN / 0 FAIL).
- Task logs are available through SCDF
  (`GET /tasks/logs/<externalExecutionId>?schemaTarget=boot3`) or inside the server
  container under `/tmp/<id>/<task-name>-<uuid>/stdout.log`.

Not covered by this local setup: Kubernetes/Cloud Foundry task platforms, scheduled task
launches, streams/Skipper, and production hardening (TLS, auth, secrets management).
This is a portfolio demo, not a production reference architecture.
