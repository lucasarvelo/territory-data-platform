#!/usr/bin/env bash
# Register the four task app names against Spring Cloud Data Flow 2.11.5.
# The same batch-runner jar is registered under ingest-population, ingest-companies,
# ingest-fuel-prices and build-marts; each task definition passes the Spring Batch job name.
set -euo pipefail

SCDF_URL="${SCDF_URL:-http://localhost:9393}"
APP_JAR="${APP_JAR:-/apps/batch-runner-1.0.0.jar}"
BOOT_VERSION="${BOOT_VERSION:-3}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

if [ ! -f "$REPO_ROOT/backend/batch-runner/target/batch-runner-1.0.0.jar" ]; then
  echo "batch-runner jar not found — building it first (Maven + Java 21)..."
  mvn -q -f "$REPO_ROOT/backend/pom.xml" -pl batch-runner -am -DskipTests package
fi

echo "Waiting for Spring Cloud Data Flow at $SCDF_URL ..."
ready=0
for _ in $(seq 1 60); do
  if curl -fsS "$SCDF_URL/" >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
if [ "$ready" != "1" ]; then
  echo "SCDF server did not become ready at $SCDF_URL" >&2
  exit 1
fi

register_task_app() {
  local name="$1"
  echo "→ registering task app '$name' (uri=file://$APP_JAR, bootVersion=$BOOT_VERSION)"
  curl -fsS -X POST "$SCDF_URL/apps/task/$name?uri=file://$APP_JAR&bootVersion=$BOOT_VERSION&force=true" >/dev/null
}

register_task_app ingest-population
register_task_app ingest-companies
register_task_app ingest-fuel-prices
register_task_app build-marts

echo
echo "Registered task apps (bootVersion 3 => SCDF uses BOOT3_TASK_* / BOOT3_BATCH_* metadata tables):"
curl -fsS "$SCDF_URL/apps?type=task" | python3 -c "
import json, sys
data = json.load(sys.stdin)
apps = data.get('_embedded', {}).get('appRegistrationResourceList', [])
for app in apps:
    print('  - {name:22s} uri={uri} bootVersion={bv}'.format(
        name=app.get('name', '?'), uri=app.get('uri', '?'), bv=app.get('bootVersion', '?')))
"
