# SwipeClean plan

Status: **milestones 0 to 6 built and checked on the emulator.** Phone testing is next.

## 1. Decisions

| Question | Answer |
|---|---|
| Swipe down in the viewer | Open the action bar, which includes back to album. There is no "keep" action |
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
| 1 | Difference hash of a thumbnail | Lowers the bar for pictures with the same outline |
| 2 | MobileNetV3-Small embedding, cosine similarity | Same scene, bursts, retakes |
| 3 | Colour check, flat-image check, pixel difference | Screenshots and documents: only near-identical copies |
| 4 | Sharpness (Laplacian variance) | Rules blurred shots out of "Keep"; then the larger file wins |

- Runs through MediaPipe Image Embedder on the CPU.
- Indexed from small thumbnails while the app is running; not after it is closed. Results
  are saved batch by batch and reused until the file changes.
- A photo joins a group only if it matches the group's first photo, so chains cannot form.
- Output is a list of groups, biggest saving first. **Nothing is selected or deleted
  without your action.**
- XGBoost could later rank "likely to delete" from your own swipe history.

### Measured thresholds

Photos whose colours differ (more than 8 on a coarse 4x4 colour grid) never match.
Similarity needed: 0.72 for shots within two minutes of each other, 0.82 otherwise, 0.70
when hashes match. Flat images must differ by at most 1.0 of 255 on average.

| Test set | True copies found | Wrong groups |
|---|---|---|
| 50 photographs with edited copies | 55 of 58 | 0 |
| 40 screenshots, chats, receipts, documents with 8 copies | 4 of 8 (resized resends missed) | 0 |
| 600 graphic-style images with retakes | 196 of 227 | 0 |

Limits: edited copies are easier than real retakes, and the set has no two different
photos of one place. Before the colour check, graphic-style images formed large wrong
groups, so it is still worth a glance at a group before using "Select the rest".

### Sort order in an album

| Sort | Order |
|---|---|
| Date | Newest or oldest first (default: newest) |
| Size | Largest first |
| Similarity | Look-alikes side by side, biggest groups first |
| Blur | Blurriest first |

The viewer follows the chosen order, so you can sort by similarity and then swipe through.
The order is fixed when the album opens: binning only removes photos from it.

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
| 6 alike, 18 MB                       |  | Bin, 214 MB     Delete all  |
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
| Swipe down | An action bar across the top: tag, like, share, bin, back to album. Swipe again, push up or press Back to put it away |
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

### Measured so far (emulator, 5,000 photos, release build)

| Measure | Result |
|---|---|
| Cold start to albums | 0.6 to 1.0 s |
| Frame times | median 48 ms, the same as Android's own Settings app on this emulator, so meaningless |
| Indexing and grouping 5,652 photos from nothing | about 110 s |
| Install size (arm64) | 28 MB |

### Measured on the Galaxy S22 Ultra (release build, 26,875 photos)

| Measure | Result |
|---|---|
| Cold start to albums | about 0.16 s |
| Flinging a grid of 20,762 photos | 1.9% janky frames, median 7 ms |
| Paging the viewer | 1.8% janky frames, median 5 ms |
| Memory (PSS) | about 300 MB |

Measured before the viewer layout changes. Swipe, bin, restore and liking work on Android 16.

### Changes after first use on the phone
- Viewer: fixed top bar, photo with margins, flat half-oval bin button. No Like button.
- Swipe up bins past half the photo area or on a flick; the photo reddens as it rises.
- Double tap likes. Liked photos move to `Pictures/SwipeClean Liked` when the album is left.
  Silent moving needs `ACCESS_MEDIA_LOCATION` as well as media management.

## 8. Milestones

Each is a `feature/...` branch, merged into `main` with a merge commit once its check
passes.

| # | Branch | Delivers | State |
|---|---|---|---|
| 0 | `feature/scaffold` | Project | Done |
| 1 | `feature/media-access` | Trash and delete tests | Done on emulator |
| 2 | `feature/albums` | Albums, grid, sorting | Done; scroll smoothness needs a phone |
| 3 | `feature/viewer` | Swipe, zoom, staging, undo | Done |
| 4 | `feature/bin` | Bin, timer, purge, settings | Done |
| 5 | `feature/similar` | Indexing, groups, bulk select | Done |
| 6 | `feature/themes` | Themes, large text | Done; TalkBack not tried |
| 7 | `feature/performance` | Baseline Profile, Macrobenchmark | **Not started**; needs the phone |

Not built: expiry notification.

Milestone 1 comes before the UI on purpose: if trash behaves differently from section 3,
the bin design changes while that is still cheap.

Tests: unit tests for timer, grouping and repository logic; UI tests for the swipe
gestures.

## People (face grouping)

A People tab: faces found and grouped on the phone, named and corrected by you. Albums to
scan are chosen by you; the scan runs in the background; only new photos are scanned.

Milestones: 1 model test, 2 scan and store, 3 grouping and People grid, 4 person page and
editing (all done and checked on the emulator), 5 phone run (waiting on your scan).

### Model test (2026-12-24)

Faces found with YuNet, lined up by their five points, then grouped by average linkage.
Precision: of the pairs put together, how many were the same person. Recall: of the pairs
that belong together, how many were put together.

| Set | SFace (38 MB) at 0.40 | MobileFaceNet (14 MB) at 0.35 |
|---|---|---|
| LFW, 3,639 faces, 817 people | 0.985 / 0.988 | 0.999 / 0.984 |
| Georgia Tech, 750 faces, 50 people | 1.000 / 1.000 | 1.000 / 1.000 |
| FG-NET, 993 faces, ages 0 to 69 | 0.731 / 0.638 | 0.949 / 0.622 |

**Chosen: MobileFaceNet, similarity 0.35.** The threshold was picked on these same sets, so
expect your own photos to do somewhat worse; it gets checked on the phone.

The device gives the same numbers as the desktop (four photos, similarity 1.000), about
60 ms a face on the emulator. The arm64 APK grew from 31 MB to 78 MB. No network permission.

### How it fits together

- `core/faces/`: `FaceModels` (OpenCV), `FaceScanner` and `FaceScanWorker` (background job),
  `Clustering` (grouping, plain Kotlin), `FaceStore` (storage and your corrections).
- `feature/people/`: the screens and their view model.
- Anything you name, move, merge or hide is fixed; regrouping leaves it alone.
- Speed on the phone is not measured yet.
- Only a face's box is stored. `FaceCrops` cuts the picture from the photo when shown, and
  caches it for the people listed. Compacting the database (`Compact`) hands back unused space.

### Review fixes (2026-12-24)

- A second detection pass at 400 px finds large faces; one pass missed almost all over 650 px.
- Smallest face kept: 32 px of the 1280 px picture. People shows faces from 4% of the long
  side by default (slider in Settings).
- Two faces in one photo are two people unless you merge them.
- At 30,000 faces on the desktop: placing 48 s over the whole scan, a full regroup 69 s. The
  phone will be slower; not measured.
- Checked on the emulator: three photos of three people each gave each person all three
  photos; the slider at maximum left only the large faces. 20 device tests passed.
- A person's **Photos** view shows whole photos; square crops hid people at the sides.
- Also checked on the emulator: only a newly added photo is scanned; rename, move, hide and
  binning from a person page work; an update over the old version keeps the bin.
- A move teaches the app: moving a face to the wrong person makes similar new faces follow.

### Split people (2026-12-25)

- On the phone, totals only: 476 faces, 124 people, none blocked by the same-photo rule, 21
  pairs of people just under the 0.35 threshold. Default is now 0.30, with a slider.
- Model test at 0.30: LFW 6 of 3639 faces in a wrong group (3 at 0.35), GT none; more mixing
  across ages (FG-NET).
- A full grouping runs for a first scan, a new choice of albums or a new slider value. Other
  new photos are only compared with the people already found.
- Settings has **Start People over**.

### Tags (2026-12-25)

- `tag(mediaId, personId)`, database version 4. A tag says who is in a photo and does not
  teach recognition. Unticking someone also removes their face found in that photo.

### Finding a tagged face, and favourites (database version 6)

- A tag makes the app look for that person's face in that photo (`core/faces/FaceFinder.kt`):
  first among faces already there that nobody has claimed, then by a harder detector pass
  (score 0.5, faces from 20 px, a 2560 px picture whole, shrunk and in quarters).
- The match must reach your grouping strictness minus 0.05. On the public adult face sets that
  picked the right face about 99% of the time and a stranger under 1%; much worse across
  childhood to adulthood. Someone with no known face gets one only if there is no doubt.
- Faces found this way that are fainter or smaller than a scan accepts are not used to
  judge other faces.
- Old tags are searched once when the app opens. **Find face** on a person searches again.
- Favourites: the star on a face, double tap, or the hold menu. They are listed first.

## Search

Plain words plus tagged people (any of them), dates and album names. All on the phone.

Model test (milestone 1), 5,000 public photos:

| Model (image + text) | Model files | Word | Caption | Licence |
|---|---|---|---|---|
| SigLIP base/16, int8 + int8 | 205 MB | 0.911 | 0.736 | Apache 2.0 |
| SigLIP base/16, fp16 + int8 | 297 MB | 0.917 | 0.741 | Apache 2.0 |
| MobileCLIP-S2, fp16 + int8 | 136 MB | 0.895 | 0.742 | Apple, research only |
| MobileCLIP-S0, fp16 + int8 | 66 MB | 0.865 | 0.657 | Apple, research only |
| CLIP B/32, int8 + int8 | 153 MB | 0.796 | 0.531 | MIT |

Chosen: **MobileCLIP-S2** (your choice; Apple's licence covers research use only, see
`licenses/mobileclip.txt`). Pictures are squashed to a square rather than cropped: same accuracy
on normal photos, and the ends of tall screenshots stay findable (about 0.62 against 0.10).

- [x] Milestone 1: model test.
- [x] Milestone 2: index (database v5, picture and text passes, background job that takes turns
  with the face scan, Settings section to start and pause).
- [x] Milestone 3: search. A field at the top of Albums; dates and album names become removable
  chips, people are picked from a face row; text matches first, then pictures within 0.10 of the
  best (at least 0.15). Videos are found by date, album and people only.
- [ ] Milestone 4: phone run; check ARM results against desktop values; tune the cut-off.
