#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
AVDMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager"
"$SDKMANAGER" emulator 'system-images;android-35;google_apis;arm64-v8a' > "$STATE_DIR/logs/emulator-install.log" 2>&1
if ! "$AVDMANAGER" list avd | rg -q 'Name: StudioCrm35'; then
  printf 'no\n' | "$AVDMANAGER" create avd --name StudioCrm35 --package 'system-images;android-35;google_apis;arm64-v8a' --device pixel_7 > "$STATE_DIR/logs/emulator-create.log" 2>&1
fi
printf '%s\n' '专用模拟器 StudioCrm35 已准备。'
