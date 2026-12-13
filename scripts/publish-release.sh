#!/usr/bin/env bash
set -euo pipefail

bundle="${1:?Path to release bundle}"
scripts/verify-release.sh "$bundle"
tag="$(python3 scripts/release.py check-previous "$bundle")"
remote="${GITHUB_REPOSITORY:-MJSasha/jm-bank}"
# Checking the ref also protects tags with no published release.
if git ls-remote --exit-code "https://github.com/$remote.git" "refs/tags/$tag" >/dev/null; then
  echo "Tag $tag already exists" >&2
  exit 1
else
  test "$?" -eq 2
fi
gh release create "$tag" --repo "$remote" --target "${GITHUB_SHA:?Commit SHA required}" --latest   --title "MJ Bank ${tag#v}" --notes-file "$bundle/release-notes.md"   "$bundle/MJBank.apk" "$bundle/update.json" "$bundle/SHA256SUMS.txt"
