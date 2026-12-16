#!/bin/bash
# Everything the project must pass. Usage: scripts/check.sh [--no-ui]  (--no-ui skips the emulator tests)
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/env.sh
echo "== web: lint, unit, bdd =="; (cd web && npm run lint && npm test)
if [ -f web/tests/playwright.t3.config.ts ]; then echo "== web: T3 against the demo server =="; (cd web && npm run test:t3); fi
if [ -f web/tests/playwright.t4.config.ts ]; then echo "== web: T4 against the demo server =="; (cd web && npm run test:t4); fi
if [ -f web/tests/playwright.t5.config.ts ]; then echo "== web: T5 against the demo server =="; (cd web && npm run test:t5); fi
if [ -f web/tests/playwright.gaps2.config.ts ]; then echo "== web: browser gaps 2 against the demo server =="; (cd web && npm run test:gaps2); fi
if [ -f web/tests/playwright.phonecolours.config.ts ]; then echo "== web: phone bar colours against the demo server =="; (cd web && npm run test:phonecolours); fi
echo "== design tokens: tokens.json, Compose theme and tokens.css coincide =="; python3 scripts/check-tokens.py
echo "== translations: web and Android have every text in English and Italian =="
(cd web && npm run check:i18n) && python3 scripts/check-android-strings.py
echo "== android: build, lint, domain/server tests =="; (cd android && ./gradlew check --console=plain)
if [ "${1:-}" != "--no-ui" ]; then
  echo "== android: @ui on emulator =="; (cd android && ./gradlew connectedCheck --console=plain)
fi
echo "ALL CHECKS PASSED"
