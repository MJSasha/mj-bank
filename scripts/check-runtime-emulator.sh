#!/usr/bin/env bash
set -euo pipefail

started="${RUNNER_TEMP:?}/mjbank-runtime-started"
device_lost="$RUNNER_TEMP/mjbank-runtime-device-lost"
rm -f "$device_lost"
touch "$started"

record_runtime_exit() {
  [[ "$1" -ne 0 ]] || return 0
  # Ask ADB before the emulator action stops the device.
  [[ "$(adb get-state 2>/dev/null || true)" != device ]] || return 0
  if python3 - "$started" <<'PY'
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

start = Path(sys.argv[1]).stat().st_mtime
for report in Path("app/build/outputs/androidTest-results").rglob("TEST-*.xml"):
    if report.stat().st_mtime >= start and next(ET.parse(report).iter("failure"), None) is not None:
        sys.exit(1)
PY
  then
    touch "$device_lost"
  fi
}
trap 'record_runtime_exit "$?"' EXIT
./gradlew :app:connectedDebugAndroidTest --build-cache --stacktrace
