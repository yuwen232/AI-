#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
load_env
[[ -f "$STATE_DIR/postgres/PG_VERSION" ]] || { printf '%s\n' '先运行 setup-local.sh'; exit 1; }
if ! pg_ctl -D "$STATE_DIR/postgres" status >/dev/null 2>&1; then
  pg_ctl -D "$STATE_DIR/postgres" -l "$STATE_DIR/logs/postgres.log" -o "-p 5433 -h 127.0.0.1 -k \"$STATE_DIR/run\"" start > "$STATE_DIR/logs/postgres-start.log" 2>&1
fi
export PGPASSWORD="$STUDIO_DATABASE_PASSWORD"
if ! psql -h 127.0.0.1 -p 5433 -U "$STUDIO_DATABASE_USERNAME" -d postgres -Atc "SELECT 1 FROM pg_database WHERE datname='studio_crm'" | rg -q '^1$'; then
  createdb -h 127.0.0.1 -p 5433 -U "$STUDIO_DATABASE_USERNAME" studio_crm
fi
if [[ -f "$STATE_DIR/run/backend.pid" ]] && kill -0 "$(cat "$STATE_DIR/run/backend.pid")" 2>/dev/null; then
  printf '%s\n' '本项目后端已运行。'; exit 0
fi
"$PROJECT_ROOT/scripts/build-backend.sh"
cd "$PROJECT_ROOT"
if [[ "${1:-}" == "--foreground" ]]; then
  printf '%s\n' "$$" > "$STATE_DIR/run/backend.pid"
  exec "$JAVA_HOME/bin/java" -jar "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar"
fi
nohup "$JAVA_HOME/bin/java" -jar "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar" > "$STATE_DIR/logs/backend.log" 2>&1 &
backend_pid=$!
printf '%s\n' "$backend_pid" > "$STATE_DIR/run/backend.pid"
for attempt in {1..45}; do
  if curl -fsS "http://127.0.0.1:$STUDIO_SERVER_PORT/v1/health" >/dev/null 2>&1; then
    printf '%s\n' "后端已就绪：http://127.0.0.1:$STUDIO_SERVER_PORT"; exit 0
  fi
  kill -0 "$backend_pid" 2>/dev/null || { cat "$STATE_DIR/logs/backend.log"; exit 1; }
  sleep 1
done
printf '%s\n' "启动超时，请查看 $STATE_DIR/logs/backend.log"
exit 1
