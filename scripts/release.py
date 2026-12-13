"""Build and validate the same release metadata consumed by the Android updater."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys

REPOSITORY = "MJSasha/mj-bank"
VERSION = re.compile(r"(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})")


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def version_parts(value):
    require(isinstance(value, str) and VERSION.fullmatch(value), f"Invalid release version {value}")
    return tuple(map(int, value.split(".")))

def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def apk_manifest(apk, name, code):
    version_parts(name)
    require(isinstance(code, int) and 0 < code <= 2_147_483_647, "Invalid Android versionCode")
    base = f"https://github.com/{REPOSITORY}/releases"
    size = apk.stat().st_size
    require(0 < size <= 150 * 1024 * 1024, "APK size is outside the supported range")
    return {
        "schemaVersion": 1,
        "channel": "stable",
        "versionCode": code,
        "versionName": name,
        "releaseUrl": f"{base}/tag/v{name}",
        "packages": {"mobile": {
            "packageName": "dev.mjbank",
            "url": f"{base}/download/v{name}/MJBank.apk",
            "size": size,
            "sha256": sha256(apk),
        }},
    }


def checksums(bundle):
    return "".join(f"{sha256(bundle / name)}  {name}\n" for name in ("MJBank.apk", "update.json"))


def prepare(bundle, name, code):
    metadata = apk_manifest(bundle / "MJBank.apk", name, code)
    changelog = Path("CHANGELOG.md").read_text()
    section = re.search(rf"^## (?:\[)?{re.escape(name)}(?:\])?(?:[ \t]+[^\n]*)?\n(.*?)(?=^## |\Z)",
                        changelog, re.MULTILINE | re.DOTALL)
    require(section is not None and section.group(1).strip(), f"Missing CHANGELOG section for {name}")
    (bundle / "update.json").write_text(json.dumps(metadata, indent=2) + "\n")
    (bundle / "SHA256SUMS.txt").write_text(checksums(bundle))
    (bundle / "release-notes.md").write_text(section.group(1).strip() + "\n")


def verify(bundle):
    metadata = json.loads((bundle / "update.json").read_text())
    expected = apk_manifest(bundle / "MJBank.apk", metadata["versionName"], metadata["versionCode"])
    require(metadata == expected, "APK and update.json differ")
    require((bundle / "SHA256SUMS.txt").read_text() == checksums(bundle), "SHA256SUMS.txt differs")
    fingerprint = os.environ["MJ_BANK_CERT_SHA256"].lower().replace(":", "").strip()
    require(re.fullmatch(r"[0-9a-f]{64}", fingerprint), "Invalid reference fingerprint")
    certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]+)$",
                       (bundle / "certs.tmp").read_text(), re.MULTILINE)
    require([cert.lower() for cert in certs] == [fingerprint], "APK certificate differs from the release key")
    label = (bundle / "badging.tmp").read_text().splitlines()[0]
    require(label.startswith(f"package: name='dev.mjbank' versionCode='{metadata['versionCode']}' "
                             f"versionName='{metadata['versionName']}'"), "APK package or version differs")


def check_previous(bundle):
    metadata = json.loads((bundle / "update.json").read_text())
    name, code = metadata["versionName"], metadata["versionCode"]
    # Check repository access independently so private/auth failures cannot look like a first release.
    subprocess.run(["gh", "api", f"repos/{REPOSITORY}", "--silent"], check=True)
    latest = subprocess.run(["gh", "api", f"repos/{REPOSITORY}/releases/latest"], capture_output=True, text=True)
    if latest.returncode:
        require("HTTP 404" in latest.stderr, latest.stderr.strip() or "Latest release could not be read")
    else:
        release = json.loads(latest.stdout)
        tag = release["tag_name"]
        require(tag.startswith("v") and version_parts(name) > version_parts(tag[1:]), "SemVer must increase")
        manifest = subprocess.check_output(["gh", "release", "download", tag, "--repo", REPOSITORY,
                                            "--pattern", "update.json", "--output", "-"], text=True)
        previous = json.loads(manifest)
        require(previous["versionName"] == tag[1:] and previous["channel"] == "stable", "Invalid published manifest")
        require(isinstance(previous["versionCode"], int) and code > previous["versionCode"], "versionCode must increase")
    print(f"v{name}")


if __name__ == "__main__":
    mode, directory, *args = sys.argv[1:]
    bundle = Path(directory)
    if mode == "prepare":
        prepare(bundle, args[0], int(args[1]))
    elif mode == "verify":
        verify(bundle)
    elif mode == "check-previous":
        check_previous(bundle)
    else:
        raise SystemExit(f"Unknown command {mode}")
