# Working in this repo

- Start every change from the latest `main`. Open the pull request against `main`, never against another branch.
- If an earlier pull request is still open, ask whether to merge it first. Do not build on top of an unmerged branch.
- Release only from `main`. Bump `versionCode` and `versionName` in the pull request, merge it, then push tag `vX.Y` on that `main` commit. The Build APK workflow publishes it and refuses a commit that is not on `main`.
