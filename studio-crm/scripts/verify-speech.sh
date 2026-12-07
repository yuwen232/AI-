#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
load_env
if [[ -z "${SILICONFLOW_API_KEY:-}" ]]; then
  printf '%s\n' '跳过真实硅基流动验收：请先填写 .env 的 SILICONFLOW_API_KEY。实现已接入，未把跳过算作转写通过。'
  exit 0
fi
[[ $# == 1 && -f "$1" ]] || { printf '%s\n' '用法：./scripts/verify-speech.sh <真实说话的16kHz单声道PCM16 WAV文件>';exit 1; }
export CRM_SPEECH_WAV="$1"
TEST_DIR="$(mktemp -d "${TMPDIR:-/tmp/}studio-speech-test.XXXXXX")"
TEST_PORT="${CRM_SPEECH_TEST_PORT:-55436}"
cleanup() {
  if [[ -n "${test_backend_pid:-}" ]]; then kill "$test_backend_pid" 2>/dev/null || true; fi
  pg_ctl -D "$TEST_DIR/db" stop -m fast > "$STATE_DIR/logs/speech-test-db-stop.log" 2>&1 || true
  rm -rf "$TEST_DIR"
}
trap cleanup EXIT
initdb -D "$TEST_DIR/db" --username=crm_speech_test --auth=trust --encoding=UTF8 > "$STATE_DIR/logs/speech-test-initdb.log" 2>&1
pg_ctl -D "$TEST_DIR/db" -l "$STATE_DIR/logs/speech-test-postgres.log" -o "-h 127.0.0.1 -p $TEST_PORT -k $TEST_DIR" start > "$STATE_DIR/logs/speech-test-db-start.log" 2>&1
createdb -h 127.0.0.1 -p "$TEST_PORT" -U crm_speech_test crm_speech_test
export STUDIO_DATABASE_URL="jdbc:postgresql://127.0.0.1:$TEST_PORT/crm_speech_test"
export STUDIO_DATABASE_USERNAME=crm_speech_test STUDIO_DATABASE_PASSWORD=test-only
export STUDIO_ID=1d513625-4d92-4b6b-a756-540d0ed2655a STUDIO_ACCESS_TOKEN=speech-test-isolated-studio-token-at-least-32
export STUDIO_NAME=语音隔离验收工作室 STUDIO_SERVER_PORT=4322
java -jar "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar" > "$STATE_DIR/logs/speech-test-backend.log" 2>&1 &
test_backend_pid=$!
for attempt in {1..45}; do
  if curl -fsS http://127.0.0.1:4322/v1/health >/dev/null 2>&1; then break; fi
  kill -0 "$test_backend_pid" 2>/dev/null || { cat "$STATE_DIR/logs/speech-test-backend.log"; exit 1; }
  sleep 1
done
export CRM_SPEECH_RESULT_FILE="$STATE_DIR/logs/speech-verification.json"
python3 "$PROJECT_ROOT/scripts/verify-speech.py"
