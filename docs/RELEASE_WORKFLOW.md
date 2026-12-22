# Releasing from GitHub

`.github/workflows/release.yml` tests, builds, signs and publishes the version in
`android/app/build.gradle.kts`. It only starts by hand, on `main`: Actions, "release", Run workflow.

## Setup, once (the owner only)

1. Settings, Environments, New environment, name it `Ace app`.
2. In it, turn on "Required reviewers" and pick yourself, so nobody can sign a release without your OK.
   Under "Deployment branches", allow `main` only.
3. Add four environment secrets. Never put these values in a file in the repo, in chat or in an issue.

| Secret | Value |
|---|---|
| `KEY_ACE` (or `ACE_KEYSTORE_BASE64`, `ACE_KEYSTORE_B64`) | the output of `base64 -w0 prism-release.keystore` (Mac: `base64 -i prism-release.keystore`) |
| `ACE_STORE_PASSWORD` | `storePassword` from `keystore.properties` |
| `ACE_KEY_ALIAS` | `keyAlias` from `keystore.properties` |
| `ACE_KEY_PASSWORD` | `keyPassword` from `keystore.properties` |

If `main` is a protected branch, let GitHub Actions push to it, or the last step fails.

## Each release

1. Raise `versionCode` and `versionName`, and add the version at the top of
   `android/app/src/main/java/dev/prism/android/tour/Changelog.kt` (a test fails without it).
2. Merge to `main`, then run the workflow with the update notes.

The workflow stops if a test fails, if the version isn't newer, or if the signature isn't Ace's own.
