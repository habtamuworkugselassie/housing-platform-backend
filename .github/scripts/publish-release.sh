#!/usr/bin/env bash
# Creates the tag vX.Y.Z on a commit and publishes its GitHub Release with generated notes.
# A failed attempt is retried: GitHub's API fails now and then, and a release that is not
# published must not be lost to one bad response.
#
# Usage: publish-release.sh <version> <commit-sha>
# Needs GH_TOKEN and GITHUB_REPOSITORY. RELEASE_ATTEMPTS (default 5) and RELEASE_WAIT_SECONDS
# (default 20, multiplied by the attempt number) set the retrying.
#
# Exit 0: published, or the release already exists. Exit 1: every attempt failed; the message
# says whether a newer commit has taken over (then its run releases and deploys instead).
set -uo pipefail

version="${1:?version}"
sha="${2:?commit sha}"
repo="${GITHUB_REPOSITORY:?GITHUB_REPOSITORY}"
attempts="${RELEASE_ATTEMPTS:-5}"
wait_seconds="${RELEASE_WAIT_SECONDS:-20}"
tag="v$version"

for attempt in $(seq 1 "$attempts"); do
    if gh release view "$tag" --repo "$repo" >/dev/null 2>&1; then
        if [ "$attempt" -gt 1 ]; then
            echo "Release $tag is published (an earlier attempt went through after all)."
        else
            echo "::warning::$tag already exists (two deploys ran at once); this build has no tag of its own."
        fi
        exit 0
    fi
    if out="$(gh release create "$tag" --repo "$repo" --target "$sha" --title "$tag" --generate-notes 2>&1)"; then
        echo "$out"
        echo "Published $tag on $sha (attempt $attempt)."
        exit 0
    fi
    echo "::warning::Attempt $attempt of $attempts to publish $tag failed: $out"
    if [ "$attempt" -lt "$attempts" ]; then
        sleep $((attempt * wait_seconds))
    fi
done

head="$(gh api "repos/$repo/commits/${DEFAULT_BRANCH:-main}" --jq .sha 2>/dev/null || true)"
if [ -n "$head" ] && [ "$head" != "$sha" ]; then
    echo "::error::$tag could not be published after $attempts attempts. A newer commit ($head) is on ${DEFAULT_BRANCH:-main} now: its run publishes the release that covers this change and deploys it. Nothing is deployed from this run."
else
    echo "::error::$tag could not be published after $attempts attempts. Nothing is deployed. Use 'Re-run failed jobs' on this run to try again."
fi
exit 1
