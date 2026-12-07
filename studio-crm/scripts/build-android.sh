#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
cd "$PROJECT_ROOT/android"
./gradlew --no-daemon --project-cache-dir "$CACHE_DIR/android-project" assembleDebug > "$STATE_DIR/logs/android-build.log" 2>&1 || { cat "$STATE_DIR/logs/android-build.log"; exit 1; }
mkdir -p "$PROJECT_ROOT/deliverables"
cp "$CACHE_DIR/android-build/app/outputs/apk/debug/app-debug.apk" "$PROJECT_ROOT/deliverables/线索与跟进-debug.apk"
printf '%s\n' "APK：$PROJECT_ROOT/deliverables/线索与跟进-debug.apk"
