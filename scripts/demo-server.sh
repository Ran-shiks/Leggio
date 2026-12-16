#!/bin/bash
# Starts the demo server for @web T3 tests: builds the web pages, makes the fixture books if missing, runs
# `:server:run --args="--demo"` in the foreground on DEMO_PORT (default 18080). Stop it with Ctrl+C / SIGTERM.
# Usage: scripts/demo-server.sh [--no-build]
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/env.sh
PORT="${LEGGIO_DEMO_PORT:-18080}"
if [ "${1:-}" != "--no-build" ]; then
  (cd web && npm run build:all)
fi
[ -d features/fixtures/generated ] || python3 features/fixtures/make_fixtures.py
cd android
exec ./gradlew --console=plain -q :server:run --args="--demo --port $PORT --web-root $(cd ../web && pwd)"
