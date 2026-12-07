#!/usr/bin/env bash
set -euo pipefail
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STATE_DIR="${STUDIO_STATE_DIR:-$HOME/Library/Application Support/studio-crm}"
CACHE_DIR="$HOME/Library/Caches/studio-crm"
mkdir -p "$STATE_DIR/logs" "$STATE_DIR/run" "$CACHE_DIR"
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$(brew --prefix maven)/bin:$(brew --prefix postgresql@17)/bin:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$CACHE_DIR/gradle"
# Read dotenv as data, never execute user supplied values.
load_env() {
  [[ -f "$PROJECT_ROOT/.env" ]] || { printf '%s\n' '先运行 scripts/setup-local.sh'; exit 1; }
  while IFS='=' read -r config_key config_value || [[ -n "${config_key:-}" ]]; do
    case "$config_key" in STUDIO_*|DEEPSEEK_*|SILICONFLOW_*)
      if ! printenv "$config_key" >/dev/null; then export "$config_key=$config_value"; fi ;;
    esac
  done < "$PROJECT_ROOT/.env"
}
