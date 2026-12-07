#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
TEST_DIR="$(mktemp -d "${TMPDIR:-/tmp/}studio-crm-test.XXXXXX")"
TEST_PORT="${CRM_TEST_PORT:-55433}"
cleanup() {
  pg_ctl -D "$TEST_DIR/db" stop -m fast > "$STATE_DIR/logs/test-postgres-stop.log" 2>&1 || true
  rm -rf "$TEST_DIR"
}
trap cleanup EXIT
initdb -D "$TEST_DIR/db" --username=crm_test --auth=trust --encoding=UTF8 > "$STATE_DIR/logs/test-initdb.log" 2>&1
pg_ctl -D "$TEST_DIR/db" -l "$STATE_DIR/logs/test-postgres.log" -o "-h 127.0.0.1 -p $TEST_PORT -k $TEST_DIR" start > "$STATE_DIR/logs/test-postgres-start.log" 2>&1
createdb -h 127.0.0.1 -p "$TEST_PORT" -U crm_test crm_test
export STUDIO_DATABASE_URL="jdbc:postgresql://127.0.0.1:$TEST_PORT/crm_test"
export STUDIO_DATABASE_USERNAME=crm_test STUDIO_DATABASE_PASSWORD=test-only
export STUDIO_ID=36e670cc-0093-4a70-921b-dff5a3a504d3
export STUDIO_ACCESS_TOKEN=isolated-test-only-access-token-at-least-32
export STUDIO_NAME=隔离验收工作室 DEEPSEEK_API_KEY= SILICONFLOW_API_KEY=
mvn -f "$PROJECT_ROOT/backend/pom.xml" test > "$STATE_DIR/logs/backend-tests.log" 2>&1 || { cat "$STATE_DIR/logs/backend-tests.log"; exit 1; }
printf '%s\n' "真实 PostgreSQL/HTTP 验收通过，日志：$STATE_DIR/logs/backend-tests.log"
