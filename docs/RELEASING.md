# Releases and versions

Every successful deploy from `main` is a release.

- The deploy workflow works out the next version (`.github/scripts/next-version.sh`): the newest
  `vX.Y.Z` tag plus one. The first release is `v1.0.0`.
- The version is baked into the image, so the running system can say what it is:
  `GET /api/v1/public/version` returns the version, commit and build time.
- After the deploy succeeds, the workflow creates the tag `vX.Y.Z` on the deployed commit and a
  GitHub Release with generated notes (the pull requests merged since the previous release). A
  failed deploy creates no tag.
- The image is also pushed to the registry under its version, next to `latest` and the commit.

## Choosing the bump

| What you want | How |
| --- | --- |
| Patch (1.4.2 -> 1.4.3), the default | Nothing: just merge. |
| Minor (1.4.2 -> 1.5.0) | Put the label `release:minor` on the pull request before merging. |
| Major (1.4.2 -> 2.0.0) | Put the label `release:major` on the pull request before merging. |
| Decide at deploy time | Run the deploy workflow by hand and pick the bump. |

Re-running the deploy of a commit that is already released keeps its version and creates no new tag.
