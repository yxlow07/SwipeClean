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

## 2026-12-24: Guessed the cause of locked build folders
- **What happened:** `AccessDeniedException` and `Unable to delete directory` errors. I
  blamed Android Studio, then the Gradle daemon. The errors came back both times.
- **Cause (tested):** something on this machine flags build folders read-only, and Java's
  `Files.delete` cannot remove a read-only folder on Windows.
- **Avoid:** test a theory before writing it down. To fix a stuck build, clear the flag:
  `attrib -R "<build folder>\*" /S /D`, or delete the build folder from PowerShell.

## 2026-12-24: The release build was broken for a whole milestone
- **What happened:** finding similar photos failed in the minified release while debug and
  all device tests passed.
- **Why:** the shrinker renamed MediaPipe's logger, and the tests only run on debug.
- **Avoid:** after adding or updating a library with native code or reflection, run its
  feature in the release build.

## 2026-12-24: A library added network access to a photo app
- **What happened:** the release APK requested `INTERNET`, though the app's own screen says
  nothing leaves the phone.
- **Why:** MediaPipe depends on Google's data-transport library, and manifest merging adds
  its permissions silently. I had not looked at the built APK.
- **Avoid:** after adding a dependency, list the APK's permissions with
  `aapt2 dump permissions`.

## 2026-12-24: Swipe and bin control did not match what the owner meant
- **What happened:** the photo shrank towards a corner while being swiped, and the bin half
  circle was put only at the top.
- **Why:** I added a decorative animation nobody asked for, and offered placement choices in
  words without showing them.
- **Avoid:** a dragged photo follows the finger. For placement questions, show a sketch.

## 2026-12-24: Test photos copied to the phone were invisible to apps
- **What happened:** 37 of 38 pushed photos did not show in the app.
- **Why:** they stayed "pending" in MediaStore; the old scan broadcast does not publish them.
- **Avoid:** after `adb push`, check `is_pending` before trusting a test on those files.

- Shipped video playback without a scrubbable timeline. **Avoid:** when adding a media type,
  include the controls any player has, not only playback.

- Trusted an upgrade test that had not upgraded: the branch switch failed, and the bin was
  empty anyway. **Avoid:** check the state before and after, not only that nothing crashed.
- Face covers could show blank because the row was saved before its picture file. **Avoid:**
  write the file first, then the row that points to it.

- Waited on long runs without looking: a deadlocked test (a test helper took a lock that the
  method had started taking itself) and a broken emulator each cost over 10 minutes.
  **Avoid:** check every 2 minutes; when a method starts locking, search its callers.
- Tested corrections only on named people, so edits to "Face N" were undone by regrouping.
  **Avoid:** test each edit on the default state first.
- Tuned face detection on small pictures only; selfie-sized faces were never found.
  **Avoid:** test both extremes of size.
- Called group photos working from counts, while square tiles cropped people out of them.
  **Avoid:** look at the screen for what the user will see, with someone off-centre.

- Told the user a cause for split people from reading code; the numbers showed it was the
  threshold. **Avoid:** measure on the device (totals only) before naming a cause.
- Similar never finished on a large library: every photo was compared with every other, and the
  test sets were too small to show it. **Avoid:** time anything pairwise at real library size.
- Buttons filled with the panel colour, or not filled at all, looked like plain text in dark mode. Check controls in every theme before calling a screen done.
- Started a second test run while the first was still going; they fought over files and overloaded the emulator. One run at a time.
- Answered "pull down to view actions" with the same popup menu as holding. It should have been a bar at the top. **Avoid:** a gesture from an edge opens something at that edge.
- Face grouping: the last step ran on one core with no progress, and held the lock that text indexing waited for, so both looked stuck. Time each step at the real library size, show progress for anything slow, and hold a shared lock only for the part that needs it.
- Text indexing: one image under 32 px made ML Kit throw and stopped the whole pass. Check a library’s input limits, and try tiny and odd-shaped images. Read the log for failures before explaining why a job is not running.
- Pull-down bar: it lacked the person actions its hold menu had. When a screen offers actions in one place, offer the same ones in the other.
- Likes: the Liked button ignored taps and a moved photo could never be unliked. Every action that changes something needs its way back, and a move must record where it came from.
- Saved a picture of every face although its box was already stored (149 MB on the phone). Before writing files, check whether they can be rebuilt from what is kept.
- Committed the AI models, which made the repository 122 MB. Keep large downloads out of git from the first commit: ignore them and fetch them by script, with checksums.
- Cut face pictures from full photos when shown to save space, and shipped it without timing it
  on the phone; People became slow. **Avoid:** time a change on the real device before trading speed for space.
