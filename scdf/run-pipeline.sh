#!/usr/bin/env bash
# Create task definitions for the four pipeline jobs and launch them sequentially in SCDF.
# Requires register-apps.sh to have been run first, plus bash, curl and python3.
set -euo pipefail

SCDF_URL="${SCDF_URL:-http://localhost:9393}"

# The task apps share the SCDF PostgreSQL database. SCDF also propagates its own datasource
# properties to launched tasks; these DB_* values keep standalone-style configuration explicit.
DB_HOST="${SCDF_DB_HOST:-postgres}"
DB_PORT="${SCDF_DB_PORT:-5432}"
DB_NAME="${SCDF_DB_NAME:-territory}"
DB_USER="${SCDF_DB_USER:-territory}"
DB_PASSWORD="${SCDF_DB_PASSWORD:-territory}"
TIMEOUT_SECONDS="${TIMEOUT_SECONDS:-180}"

json_get() {
  python3 -c "
import json, sys
data = json.load(sys.stdin)
value = data
for key in sys.argv[1:]:
    value = value[key] if isinstance(value, dict) else None
print('' if value is None else value)
" "$@"
}

create_task_definition() {
  local name="$1" app="$2" job="$3"
  local definition="$app --spring.batch.job.name=$job --pipeline.trigger=SCDF --pipeline.sources.mode=snapshot --DB_HOST=$DB_HOST --DB_PORT=$DB_PORT --DB_NAME=$DB_NAME --DB_USER=$DB_USER --DB_PASSWORD=$DB_PASSWORD"
  echo "→ task definition '$name' -> $app ($job)"
  curl -fsS -X POST "$SCDF_URL/tasks/definitions" \
    --data-urlencode "name=$name" \
    --data-urlencode "definition=$definition" >/dev/null
}

launch_task() {
  local name="$1"
  local response execution_id schema_target status deadline
  response="$(curl -fsS -X POST "$SCDF_URL/tasks/executions/launch?name=$name")"
  execution_id="$(printf '%s' "$response" | json_get executionId)"
  schema_target="$(printf '%s' "$response" | json_get schemaTarget)"
  schema_target="${schema_target:-boot3}"
  echo "→ launched '$name' (execution $execution_id, schemaTarget=$schema_target)"
  deadline=$(( $(date +%s) + TIMEOUT_SECONDS ))
  while true; do
    status="$(curl -fsS "$SCDF_URL/tasks/executions/$execution_id?schemaTarget=$schema_target" | json_get taskExecutionStatus)"
    status="${status:-UNKNOWN}"
    case "$status" in
      COMPLETE)
        echo "  ✓ '$name' COMPLETE (execution $execution_id)"
        return 0
        ;;
      ERROR|FAILED|ABORTED|CANCELED)
        echo "  ✗ '$name' finished with status $status (execution $execution_id)" >&2
        curl -fsS "$SCDF_URL/tasks/executions/$execution_id?schemaTarget=$schema_target" >&2 || true
        echo >&2
        return 1
        ;;
    esac
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "  ✗ '$name' timed out after ${TIMEOUT_SECONDS}s (last status: $status)" >&2
      return 1
    fi
    sleep 2
  done
}

create_task_definition ingest-population-task ingest-population ingestPopulationJob
create_task_definition ingest-companies-task ingest-companies ingestCompaniesJob
create_task_definition ingest-fuel-prices-task ingest-fuel-prices ingestFuelPricesJob
create_task_definition build-marts-task build-marts buildMartsJob

for task in ingest-population-task ingest-companies-task ingest-fuel-prices-task build-marts-task; do
  launch_task "$task"
done

echo
echo "SCDF pipeline complete. Recent task executions:"
curl -fsS "$SCDF_URL/tasks/executions?page=0&size=10&schemaTarget=boot3" | python3 -c "
import json, sys
data = json.load(sys.stdin)
items = data.get('_embedded', {}).get('taskExecutionResourceList', [])
for item in items:
    print('  - execution {id}  {name:24s} status={status} exitCode={code} jobExecutions={jobs}'.format(
        id=item.get('executionId'), name=item.get('taskName'),
        status=item.get('taskExecutionStatus'), code=item.get('exitCode'),
        jobs=item.get('jobExecutionIds')))
"
