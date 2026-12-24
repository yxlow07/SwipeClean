# Mistakes

Read this before starting work. Add an entry when something goes wrong.

Format: what happened, why, how to avoid it.

## 2026-12-24: A search summary stated a platform rule wrongly
- **What happened:** a web search summary said third-party apps generally cannot hold
  `MANAGE_MEDIA`. The official reference does not say that: the permission has `appop`
  protection and there is a Settings screen for granting it.
- **Why:** a generated summary drew a conclusion from the protection level alone.
- **Avoid:** check Android behaviour in the official reference, and test it on a device
  before the design depends on it.

## 2026-12-24: Committed and merged a failing build
- **What happened:** the release build failed, but the same command went on to commit and
  merge into `main`.
- **Why:** the build output was piped into `grep`, so the failure exit code was lost, and
  the steps were joined in one command.
- **Avoid:** use `set -o pipefail` or check the exit code, and commit in a separate step
  after seeing the result.

## 2026-12-24: Command-line builds fought with Android Studio over `build/`
- **What happened:** Gradle failed with `AccessDeniedException` while Android Studio had
  the project open.
- **Why:** both were writing to the same output folder.
- **Avoid:** send command-line builds to `.cli-build/` with an init script. KSP needs that
  folder on the same drive as the project.

## 2026-12-24: Test results taken while an old dialog was still open
- **What happened:** the system confirmation dialog ignores Back, so later test steps ran
  behind it and their results were meaningless.
- **Why:** the script assumed the dialog had closed.
- **Avoid:** check the foreground activity and the file's real state after every step.
  After force-stopping the media provider, wait a few seconds before writing files.

## 2026-12-24: The separate output folder did not fully stop the file locks
- **What happened:** `Unable to delete directory` errors came back inside `.cli-build/`.
- **Why:** not confirmed. A file watcher (Android Studio is open) or an old Gradle daemon
  is the likely holder.
- **Avoid:** run `./gradlew --stop`, delete the output folder and rebuild.
