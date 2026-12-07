#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
if [[ -f "$STATE_DIR/run/backend.pid" ]]; then
  backend_pid="$(cat "$STATE_DIR/run/backend.pid")"
  if ps -p "$backend_pid" -o command= | rg -q '线索与跟进-backend.jar'; then kill "$backend_pid"; fi
  rm -f "$STATE_DIR/run/backend.pid"
fi
if pg_ctl -D "$STATE_DIR/postgres" status >/dev/null 2>&1; then pg_ctl -D "$STATE_DIR/postgres" stop -m fast; fi
printf '%s\n' '本项目服务已停止，业务数据保留。'
