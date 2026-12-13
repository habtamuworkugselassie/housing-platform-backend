#!/usr/bin/env bash
# Works out the version of the build being deployed and prints it as `version=X.Y.Z` and
# `tagged=true|false` (GitHub Actions output format).
#
#   - The commit already carries a version tag (a re-run of the same deploy): that version, tagged=true.
#   - Otherwise the newest vX.Y.Z tag plus one, bumped by $BUMP: patch (default), minor or major.
#   - No tag yet: 1.0.0.
#
# Usage: next-version.sh <commit-sha> [patch|minor|major]
# Reads tags from the `origin` remote, so a shallow checkout is enough.
set -euo pipefail

sha="${1:?commit sha}"
bump="${2:-patch}"

tags="$(git ls-remote --tags --refs origin 'v[0-9]*.[0-9]*.[0-9]*' || true)"

here="$(printf '%s\n' "$tags" | awk -v s="$sha" '$1 == s { sub("refs/tags/v", "", $2); print $2 }' \
    | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -t. -k1,1n -k2,2n -k3,3n | tail -n1 || true)"
if [ -n "$here" ]; then
    echo "version=$here"
    echo "tagged=true"
    exit 0
fi

latest="$(printf '%s\n' "$tags" | sed -n 's#.*refs/tags/v##p' \
    | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -t. -k1,1n -k2,2n -k3,3n | tail -n1 || true)"
if [ -z "$latest" ]; then
    echo "version=1.0.0"
    echo "tagged=false"
    exit 0
fi

IFS=. read -r major minor patch <<<"$latest"
case "$bump" in
    major) major=$((major + 1)); minor=0; patch=0 ;;
    minor) minor=$((minor + 1)); patch=0 ;;
    patch | "") patch=$((patch + 1)) ;;
    *) echo "Unknown bump '$bump' (use patch, minor or major)" >&2; exit 1 ;;
esac
echo "version=$major.$minor.$patch"
echo "tagged=false"
