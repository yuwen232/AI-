#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/common.sh"
mvn -f "$PROJECT_ROOT/backend/pom.xml" -DskipTests package > "$STATE_DIR/logs/backend-build.log" 2>&1 || { cat "$STATE_DIR/logs/backend-build.log"; exit 1; }
mkdir -p "$PROJECT_ROOT/deliverables"
cp "$CACHE_DIR/backend-build/crm-1.2.0.jar" "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar.next"
mv "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar.next" "$PROJECT_ROOT/deliverables/线索与跟进-backend.jar"
printf '%s\n' "JAR：$PROJECT_ROOT/deliverables/线索与跟进-backend.jar"
