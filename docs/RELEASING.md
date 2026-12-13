# Releases and versions

Every successful deploy from `main` is a release.

- The deploy workflow works out the next version (`.github/scripts/next-version.sh`): the newest
  `vX.Y.Z` tag plus one. The first release is `v1.0.0`.
- The version is baked into the image, so the running system can say what it is:
  `GET /api/v1/public/version` returns the version, commit and build time.
- Once the image is built, and before anything is deployed, the workflow creates the tag
  `vX.Y.Z` on the commit and a GitHub Release with generated notes (the pull requests merged since
  the previous release). Only then does it deploy.
- Publishing the tag and release is retried (five attempts, with a growing pause) when GitHub's
  API fails. If every attempt fails, nothing is deployed and the run is red: use "Re-run failed
  jobs" to try again. The one case a retry cannot fix is a newer commit landing on main in the
  meantime; the message says so, and that commit's run releases and deploys both changes.
- If the deploy fails, the tag and release stay. Re-run the workflow for that commit: it keeps the
  same version, creates nothing new and deploys again. A release whose deploy never succeeded is
  therefore a version that was published but is not live; check the workflow run to tell.
- The image is also pushed to the registry under its version, next to `latest` and the commit.

## Choosing the bump

| What you want | How |
| --- | --- |
| Patch (1.4.2 -> 1.4.3), the default | Nothing: just merge. |
| Minor (1.4.2 -> 1.5.0) | Put the label `release:minor` on the pull request before merging. |
| Major (1.4.2 -> 2.0.0) | Put the label `release:major` on the pull request before merging. |
| Decide at deploy time | Run the deploy workflow by hand and pick the bump. |

Re-running the workflow for a commit that is already released keeps its version, creates no new tag and deploys it again.
