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

## 2026-12-24: Guessed the cause of locked build folders, twice
- **What happened:** `AccessDeniedException` and `Unable to delete directory` errors. I
  blamed Android Studio and moved the output folder, and the errors came back.
- **Why:** I changed things without confirming the cause. A long-lived Gradle daemon on
  Windows holding files is the likeliest culprit.
- **Avoid:** run command-line builds with `--no-daemon`, and confirm a cause before
  writing it down as fact.
