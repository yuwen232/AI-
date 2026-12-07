#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
python3 "$PROJECT_ROOT/scripts/verify-deliverables.py"
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose "$PROJECT_ROOT/deliverables/线索与跟进-debug.apk" > "$STATE_DIR/logs/apk-metadata.log" 2>&1 || { cat "$STATE_DIR/logs/apk-metadata.log";exit 1; }
"$ANDROID_HOME/build-tools/35.0.0/aapt" dump badging "$PROJECT_ROOT/deliverables/线索与跟进-debug.apk" >> "$STATE_DIR/logs/apk-metadata.log" 2>&1
printf '%s\n' "交付物扫描与APK验签通过，日志：$STATE_DIR/logs/apk-metadata.log"
