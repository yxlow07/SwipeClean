# SwipeClean plan

Status: **approved.** Building in milestone order.

## 1. Decisions

| Question | Answer |
|---|---|
| Swipe down in the viewer | Go back to the album. There is no "keep" action |
| Bin timer | 14 days by default; 3, 7, 14 or 28 |
| Distribution | Personal use, not the Play Store |
| Test device | The owner's phone, connected later |

**Phone safety:** destructive tests run only on the emulator. On the phone they use a
dedicated album of test images, after asking.

## 2. Scope of version 1

In: photos, albums, swipe viewer, bin with timer, similar-photo groups, themes.
Later: video, GIF, cloud sources, "likely to delete" ranking. No accounts, no network.

## 3. How the bin works

This is the part Android constrains the most.

- **Swipe up** records the photo in the app's database and hides it at once. There is no
  system dialog, and undo is instant. The photo file is not touched yet.
- **Commit:** when you leave the album (or tap "Move to bin"), all staged photos move to
  the **Android system trash** in one request (at most 2000 per request). They then
  disappear from other gallery apps too.
- **Dialogs:** without extra access, Android asks you to confirm each trash, restore and
  delete request. With the optional **media management** access (Settings) there is no
  dialog.
- **Timer:** starts when the move to system trash succeeds, not at the swipe. Staged photos
  never expire. Android's own expiry is read-only and typically 30 days, so app timers stay
  below that.
- **Expiry with media management:** a background job deletes expired photos, then checks
  they are gone. Timing is approximate (Android may delay jobs). Anything missed is
  retried, and also purged when you next open the app.
- **Expiry without it:** expired photos are offered as one "N photos expired, delete now"
  action, never as a dialog thrown at you on launch. Android removes them at about 30 days
  regardless.
- **If you decline a dialog**, the photos stay staged and the bin shows them as "not moved
  yet".
- **Restore** returns the photo from the trash. Nothing is copied into app storage, so
  uninstalling never loses a file that Android has not already expired.

### Test results (Android 17 emulator, 2026-12-24)

Test photos were created by `adb`, so the app did not own them.

| Operation | No extra access | Media management | All-files access |
|---|---|---|---|
| Trash, restore, delete request from screen | dialog | no dialog | no dialog |
| Direct change without a request | refused | refused | works |
| List and thumbnail others' trashed photos | works | works | works |
| Delete request from a background job | not tested | works when the job is forced; natural scheduling not observed | not tested |

So **all-files access is not needed** and the app does not ask for it. Media management
worked with only `READ_MEDIA_IMAGES`; without that permission nothing can be listed.

Later, through the finished app with media management on: emptying the bin deleted trashed
photos with no dialog, and a background job deleted expired, trashed photos with no screen
open (first scheduled run; the 6-hour repeat was not observed).

Not yet tested: your phone, a locked or dozing device, partial photo access.

### Purge safety rules

A mistake here permanently deletes the wrong photo.

1. Only delete photos the app itself recorded. Other apps' trash is never touched.
2. Before deleting, the media ID must be in the system trash now **and** its size and date
   must match what was recorded. On a mismatch, forget the record and delete nothing.
3. A request succeeding proves nothing: query again and update only confirmed items.
4. Reconcile on open and on library changes, so a photo restored or deleted elsewhere
   leaves the bin.
5. Background deletion goes in one batched request.

## 4. Similarity sorting

XGBoost learns from tables of labelled examples; it cannot tell that two pictures look
alike. So:

| Step | What | Catches |
|---|---|---|
| 1 | Perceptual hash (dHash) of a thumbnail | Exact and near-exact copies, resends |
| 2 | MobileNetV3-Small image embedding, cosine similarity | Same scene, bursts, retakes |
| 3 | Sharpness score (Laplacian variance) | Which shot in a group to keep; blurry photos |

- Runs through MediaPipe Image Embedder. Raw LiteRT only if profiling shows a need.
- Indexed in a resumable background job from small thumbnails. Results are cached by
  media ID and modified date, stored as compact quantized vectors.
- Comparison runs within an album or time window, not every photo against every other.
- Output is a list of groups, biggest saving first. Each suggests one photo to keep and a
  "Select the rest" action. **Nothing is ever deleted without your action.**
- XGBoost could later rank "likely to delete" from your own swipe history.

### Sort order in an album

| Sort | Order |
|---|---|
| Date | Newest or oldest first (default: newest) |
| Size | Largest first |
| Similarity | Look-alikes side by side, biggest groups first |
| Blur | Blurriest first |

The viewer follows the chosen order, so you can sort by similarity and then swipe through.

## 5. Design

The photos supply the colour, so the interface stays neutral. The one memorable element
is the swipe itself: the photo lifts, shrinks and drops into the bin counter, which shows
the space you are about to get back.

### Tokens

| Role | Light | Dark | Black (OLED) |
|---|---|---|---|
| Background | `#F6F7F9` | `#121316` | `#000000` |
| Surface | `#FFFFFF` | `#1C1E23` | `#121316` |
| Text | `#15171C` | `#ECEEF2` | `#ECEEF2` |
| Muted text | `#5F6571` | `#9BA1AD` | `#9BA1AD` |
| Accent | `#2F4BD8` | `#8C9EFF` | `#8C9EFF` |
| Bin | `#C92A3E` | `#FF7482` | `#FF7482` |
| Suggested keep | `#0C7A5B` | `#55D3AC` | `#55D3AC` |

- **Themes:** system, light, dark, black, wallpaper colours (Android 12+), plus a choice
  of accent. A theme is one data class of tokens, so adding one is a few lines.
- **Type:** Schibsted Grotesk, one family, bundled. 28/20/16/13 sp. Equal-width digits for
  counts and countdowns. Sentence case throughout.
- **Shape:** photos nearly square (2 dp in the grid), controls 12 dp.
- **Motion:** only in response to your actions. Reduced-motion setting respected.
- **Components:** Compose Unstyled from composables.com with our own theme, and Lucide
  icons.

### Screens

```
Albums                  Album grid              Viewer
+--------------------+  +--------------------+  +--------------------+
| Albums         (=) |  | < Camera     Sort  |  | <   12 of 340  bin3|
| +-------+ +-------+|  | +----+ +----+ +----+| |                    |
| |       | |       ||  | +----+ +----+ +----+| |                    |
| +-------+ +-------+|  | +----+ +----+ +----+| |       photo        |
| Camera    Screens  |  | +----+ +----+ +----+| |                    |
| 340, 1.2 GB  ...   |  | +----+ +----+ +----+| |                    |
| +-------+ +-------+|  |                    |  |    Bin      Undo    |
| Albums  Similar Bin|  | Find similar       |  +--------------------+
+--------------------+  +--------------------+

Similar                                   Bin
+--------------------------------------+  +----------------------------+
| 6 alike, 18 MB                       |  | Bin, 214 MB     Empty bin  |
| [keep*] [ x ] [ x ] [ x ] [ x ] [ x ]|  | +----+ +----+ +----+       |
| Select the rest                      |  | +----+ +----+ +----+       |
| ------------------------------------ |  | 14 days 14 days 3 days     |
| 3 alike, 7 MB                        |  | Restore          Delete    |
+--------------------------------------+  +----------------------------+
```

Titles and counts align left. Grids run edge to edge with 2 dp gaps.

Checked against generic defaults: no cream-and-terracotta or black-and-neon palette, no
card around every item, no decorative labels, gradients or entrance animations.

### Gestures in the viewer

| Gesture | Result |
|---|---|
| Swipe up | Bin, then next photo |
| Swipe down | Back to the album, scrolled to this photo. Staged photos stay staged |
| Swipe left or right | Browse |
| Pinch or double tap | Zoom. Swipe to bin or keep is off while zoomed |
| Tap | Show or hide controls |

Drags that start in the system gesture area at the bottom are ignored, so going home never
bins a photo. Back, Bin and Undo buttons do the same things for accessibility.

## 6. Architecture

Kotlin, Jetpack Compose, one-way data flow: screen, ViewModel, repository. One `app`
module split into packages, plus a `benchmark` module. Dependencies are wired by hand.

```
app/src/main/java/.../swipeclean/
  core/media/    MediaStore queries, MediaItem (type-aware), trash requests
  core/data/     Room database, DataStore settings
  ui/theme/      tokens and themes
  ui/component/  shared pieces
  feature/albums/  feature/grid/  feature/viewer/
  feature/bin/     feature/similar/  feature/settings/
```

| Need | Library | Version found |
|---|---|---|
| Build | Android Gradle plugin / Gradle | 9.5.3 / 9.9.4 |
| Language | Kotlin / KSP | 2.5.0 / 2.3.16 |
| UI | Compose BOM | 2026.12.00 |
| Components, icons | Compose Unstyled, Lucide | 2.11.0, 2.2.1 |
| Navigation | Navigation 3 | 1.2.2 |
| Images, zoom | Coil, Telephoto | 3.7.0, 0.19.0 |
| Database, settings | Room 3, DataStore | 3.0.3, 1.3.0 |
| Background work | WorkManager | 2.12.0 |
| Embeddings | MediaPipe tasks-vision | 1.5.0 |
| Benchmarks | Macrobenchmark | 1.5.0 |

These are the latest releases listed in the Maven repositories on 2026-12-24. They are
**not yet proven to work together**; milestone 0 settles that.

**Android versions:** minimum Android 12 (API 31), where media management access arrives. Compile and target API 37.

**Permissions:** `READ_MEDIA_IMAGES` (Android 13+), including partial access on 14+;
`READ_EXTERNAL_STORAGE` up to Android 12; optional `MANAGE_MEDIA`; notifications
(optional). No Play declarations are needed for personal use.

**Build machine:** the `java` on your PATH is 1.8, so Gradle will use Android Studio's
bundled JDK 25.

## 7. Performance targets

Measured on a release build on a physical phone, with a library of 5,000 photos.

| Measure | Target |
|---|---|
| Cold start to albums | under 700 ms |
| Frames during grid scroll and swipe | 99% within the display's frame time |
| Next photo after a swipe | already decoded, no spinner |
| First-time indexing of 1,000 photos | under 60 s, in the background |
| Install size | under 30 MB |

How: decode at display size only, preload neighbouring photos, stable list keys, no disk
or database work on the main thread, R8, Baseline Profile, Macrobenchmark.

## 8. Milestones

Each is a `feature/...` branch, merged into `main` with a merge commit once its check
passes.

| # | Branch | Delivers | Done when |
|---|---|---|---|
| 0 | `feature/scaffold` | Project, theme skeleton | Empty app builds and runs on the emulator |
| 1 | `feature/media-access` | Permissions; trash, restore, delete spike | Each works on a real file, with and without media management access. Recorded: background behaviour; whether trashed photos the app does not own can be listed and thumbnailed; whether media management works with only `READ_MEDIA_IMAGES` |
| 2 | `feature/albums` | Albums and grid, date and size sorting | 5,000 photos scroll smoothly |
| 3 | `feature/viewer` | Swipe, zoom, staging, undo | Staged photos survive the app being killed |
| 4 | `feature/bin` | Commit, countdown, restore, expiry | Expired items are purged on next open (tested with a fake clock) |
| 5 | `feature/similar` | Indexing, groups, bulk select, similarity and blur sorting | Known duplicates and bursts group correctly; indexing target measured |
| 6 | `feature/themes` | All themes, settings, accessibility | Every screen checked in every theme |
| 7 | `feature/performance` | Baseline Profile, benchmarks | Section 7 targets measured and reported |

Milestone 1 comes before the UI on purpose: if trash behaves differently from section 3,
the bin design changes while that is still cheap.

Tests: unit tests for timer, grouping and repository logic; UI tests for the swipe
gestures.
