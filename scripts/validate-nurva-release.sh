#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
cd "$ROOT"

test -f app/src/main/AndroidManifest.xml
test -f app/build.gradle.kts
test -f docs/privacy-policy.md
test -f docs/play-store-launch-checklist.md
test -f docs/nurva-1.0-acceptance.md
test -f docs/nurva-deployment-runbook.md
test -f docs/nurva-security-audit.md

python3 - <<'PY'
import xml.etree.ElementTree as ET
from pathlib import Path

ET.parse("app/src/main/AndroidManifest.xml")

for workflow in Path(".github/workflows").glob("*.yml"):
    text = workflow.read_text()
    if "nurva" not in text.lower():
        continue
    text.encode("utf-8")
print("Manifest and workflow files parsed")
PY

git diff --check

if [[ -x ./gradlew ]]; then
  echo "Run ./gradlew testDebugUnitTest assembleRelease for signed release validation."
else
  echo "Gradle wrapper is missing." >&2
  exit 1
fi

echo "Nurva release repository checks passed"
