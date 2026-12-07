#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
exec "$ANDROID_HOME/emulator/emulator" -avd StudioCrm35 -no-snapshot -no-boot-anim -gpu auto "$@"
