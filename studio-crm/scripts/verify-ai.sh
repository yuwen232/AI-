#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
load_env
if [[ -z "${DEEPSEEK_API_KEY:-}" ]]; then
  printf '%s\n' '未配置 DeepSeek 密钥，不能执行真实模型验收。'
  exit 1
fi
TEST_DIR="$(mktemp -d "${TMPDIR:-/tmp/}studio-ai-test.XXXXXX")"
TEST_PORT="${CRM_AI_TEST_PORT:-55435}"
cleanup() {
  if [[ -n "${test_backend_pid:-}" ]]; then kill "$test_backend_pid" 2>/dev/null || true; fi
  pg_ctl -D "$TEST_DIR/db" stop -m fast > "$STATE_DIR/logs/ai-test-db-stop.log" 2>&1 || true
  rm -rf "$TEST_DIR"
}
trap cleanup EXIT
initdb -D "$TEST_DIR/db" --username=crm_ai_test --auth=trust --encoding=UTF8 > "$STATE_DIR/logs/ai-test-initdb.log" 2>&1
pg_ctl -D "$TEST_DIR/db" -l "$STATE_DIR/logs/ai-test-postgres.log" -o "-h 127.0.0.1 -p $TEST_PORT -k $TEST_DIR" start > "$STATE_DIR/logs/ai-test-db-start.log" 2>&1
createdb -h 127.0.0.1 -p "$TEST_PORT" -U crm_ai_test crm_ai_test
export STUDIO_DATABASE_URL="jdbc:postgresql://127.0.0.1:$TEST_PORT/crm_ai_test"
export STUDIO_DATABASE_USERNAME=crm_ai_test STUDIO_DATABASE_PASSWORD=test-only
export STUDIO_ID=286b4543-f481-4aa0-ace2-a8302f1538a9 STUDIO_ACCESS_TOKEN=ai-test-isolated-studio-token-at-least-32
export STUDIO_NAME=模型隔离验收工作室 STUDIO_SERVER_PORT=4321
java -jar "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar" > "$STATE_DIR/logs/ai-test-backend.log" 2>&1 &
test_backend_pid=$!
for attempt in {1..45}; do
  if curl -fsS http://127.0.0.1:4321/v1/health >/dev/null 2>&1; then break; fi
  kill -0 "$test_backend_pid" 2>/dev/null || { cat "$STATE_DIR/logs/ai-test-backend.log"; exit 1; }
  sleep 1
done
export CRM_AI_RESULT_FILE="$STATE_DIR/logs/ai-verification.json"
VERIFY_PYTHON="$CACHE_DIR/verification-python/bin/python"
if [[ ! -x "$VERIFY_PYTHON" ]]; then
  python3 -m venv "$CACHE_DIR/verification-python"
  "$VERIFY_PYTHON" -m pip install --index-url https://pypi.tuna.tsinghua.edu.cn/simple Pillow > "$STATE_DIR/logs/image-test-install.log" 2>&1
fi
"$VERIFY_PYTHON" "$PROJECT_ROOT/scripts/verify-ai.py"
