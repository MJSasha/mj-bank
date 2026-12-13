#!/usr/bin/env bash
set -euo pipefail

python3 - <<'PY' | pbcopy
import base64
import getpass
import json
from pathlib import Path
import subprocess

key = Path.home() / "Library/Application Support/MJ Bank/Signing/release.p12"
password = subprocess.check_output([
    "security", "find-generic-password", "-a", getpass.getuser(), "-s", "dev.mjbank.android.signing", "-w",
], text=True).rstrip("\n")
print(json.dumps({"keystore": base64.b64encode(key.read_bytes()).decode("ascii"), "password": password}))
PY
printf '%s\n' 'Paste the clipboard into the MJ_BANK_SIGNING environment secret in GitHub.'
