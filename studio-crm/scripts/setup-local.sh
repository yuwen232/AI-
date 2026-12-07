#!/usr/bin/env bash
set -euo pipefail
command -v brew >/dev/null || { printf '%s\n' '请先安装 Homebrew'; exit 1; }
for formula in openjdk@17 maven postgresql@17; do
  brew list --versions "$formula" >/dev/null 2>&1 || HOMEBREW_NO_AUTO_UPDATE=1 brew install "$formula"
done
source "$(dirname "$0")/common.sh"
python3 "$PROJECT_ROOT/scripts/write-local-config.py" "$PROJECT_ROOT" "$STATE_DIR"
load_env
if [[ ! -f "$STATE_DIR/postgres/PG_VERSION" ]]; then
  chmod 600 "$STATE_DIR/run/db-password"
  initdb -D "$STATE_DIR/postgres" --username="$STUDIO_DATABASE_USERNAME" --pwfile="$STATE_DIR/run/db-password" --auth-local=scram-sha-256 --auth-host=scram-sha-256 --encoding=UTF8 > "$STATE_DIR/logs/initdb.log" 2>&1
fi
rm -f "$STATE_DIR/run/db-password"
if [[ "${1:-}" == "--backend-only" ]]; then
  printf '%s\n' '后端配置与专属数据库已准备。'; exit 0
fi
if [[ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
  curl -fL --retry 2 https://dl.google.com/android/repository/commandlinetools-mac-11076708_latest.zip -o "$CACHE_DIR/android-tools.zip"
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  unzip -q "$CACHE_DIR/android-tools.zip" -d "$ANDROID_HOME/cmdline-tools"
  mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
# Android licenses are accepted for this authorized local build.
set +o pipefail
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > "$STATE_DIR/logs/android-licenses.log" 2>&1
license_status=${PIPESTATUS[1]}
set -o pipefail
[[ "$license_status" -eq 0 ]]
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-35' 'build-tools;35.0.0' platform-tools > "$STATE_DIR/logs/android-sdk.log" 2>&1
printf '%s\n' '配置已准备；数据库与模型凭据保存在项目 .env。'
