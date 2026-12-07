#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
export SILICONFLOW_API_KEY=
if [[ "${CRM_VERIFY_ANDROID_VISION:-0}" == "1" ]]; then
  load_env
  [[ -n "${DEEPSEEK_API_KEY:-}" ]] || { printf '%s\n' '图片设备验收需要后端DeepSeek密钥';exit 1; }
else
  export DEEPSEEK_API_KEY=
fi
TEST_DIR="$(mktemp -d "${TMPDIR:-/tmp/}studio-android-test.XXXXXX")"
TEST_PORT="${CRM_TEST_PORT:-55434}"
cleanup() {
  if [[ -n "${test_backend_pid:-}" ]]; then kill "$test_backend_pid" 2>/dev/null || true; fi
  pg_ctl -D "$TEST_DIR/db" stop -m fast > "$STATE_DIR/logs/android-test-db-stop.log" 2>&1 || true
  rm -rf "$TEST_DIR"
}
trap cleanup EXIT
initdb -D "$TEST_DIR/db" --username=crm_android_test --auth=trust --encoding=UTF8 > "$STATE_DIR/logs/android-test-initdb.log" 2>&1
pg_ctl -D "$TEST_DIR/db" -l "$STATE_DIR/logs/android-test-postgres.log" -o "-h 127.0.0.1 -p $TEST_PORT -k $TEST_DIR" start > "$STATE_DIR/logs/android-test-db-start.log" 2>&1
createdb -h 127.0.0.1 -p "$TEST_PORT" -U crm_android_test crm_android_test
export STUDIO_DATABASE_URL="jdbc:postgresql://127.0.0.1:$TEST_PORT/crm_android_test"
export STUDIO_DATABASE_USERNAME=crm_android_test STUDIO_DATABASE_PASSWORD=test-only
export STUDIO_ID=271fffe4-2bda-4f77-91eb-fab34a6509c4 STUDIO_ACCESS_TOKEN=android-test-isolated-studio-token-at-least-32
export STUDIO_NAME=安卓隔离验收工作室 STUDIO_SERVER_PORT=4320
java -jar "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar" > "$STATE_DIR/logs/android-test-backend.log" 2>&1 &
test_backend_pid=$!
for attempt in {1..45}; do
  if curl -fsS http://127.0.0.1:4320/v1/health >/dev/null 2>&1; then break; fi
  kill -0 "$test_backend_pid" 2>/dev/null || { cat "$STATE_DIR/logs/android-test-backend.log"; exit 1; }
  sleep 1
done
cd "$PROJECT_ROOT/android"
set --
test_log="$STATE_DIR/logs/android-tests.log"
if [[ -n "${CRM_ANDROID_TEST_CLASS:-}" ]]; then
  set -- "-Pandroid.testInstrumentationRunnerArguments.class=$CRM_ANDROID_TEST_CLASS"
  test_log="$STATE_DIR/logs/android-selected-tests.log"
fi
./gradlew --no-daemon --project-cache-dir "$CACHE_DIR/android-project" connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.studioToken="$STUDIO_ACCESS_TOKEN" \
  -Pandroid.testInstrumentationRunnerArguments.baseUrl=http://10.0.2.2:4320 \
  "$@" \
  > "$test_log" 2>&1 || { cat "$test_log"; exit 1; }
printf '%s\n' "安卓所选真实设备验收通过，日志：$test_log"
