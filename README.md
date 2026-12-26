# SwipeClean

**A private Android gallery for clearing out your photos fast.** Flick up to bin what you don't
want, let it group the near-duplicates, and find the rest by who is in it or what it shows.

A phone fills up with bursts, screenshots and the same shot taken five times, and clearing them
one by one is slow. SwipeClean makes that quick and safe: one swipe bins a photo, look-alikes are
grouped so you can remove them together, and nothing is deleted until its timer runs out. It also
groups faces into people you can name, and searches your library in plain words. All of it, AI
models included, runs on the phone. The app has no network permission, so your photos never leave
it.

**Status:** version 0.1, for personal use. Checked on an Android 17 emulator and a Galaxy S22
Ultra (Android 16). Android 12 or newer.

## What it does

### Browse and clean
- Albums and a photo grid, sorted by date, size, similarity, blur or people
- Photos, videos with a scrubbable timeline, and motion photos that play when you land on them
- **Viewer:** swipe up (or tap the red button) to bin, sideways to browse, pinch to zoom
- **Swipe down** on a photo for a bar of actions: tag, like, info, share, bin. It also shows the
  album and full file path
- **Info:** name, dates, type, size, dimensions, and camera settings and coordinates when the
  file has them
- **Double tap** to like: the photo moves to "SwipeClean Liked" when you leave the album. Unlike
  moves it back
- **Grid:** hold to select, drag to select a range, pinch to resize thumbnails
- Hold a photo or an album for its menu

### Similar photos
Groups look-alikes and suggests one to keep. Nothing is selected for you.

### People
- Faces are found and grouped as Face 1, Face 2 and so on, in the albums you choose
- Name them one at a time, with name suggestions; drag one face onto another to merge
- Tag people in any photo, including ones the scan missed
- Remove a wrong photo from someone, move it to another person, or break a group up
- Favourites are pinned first, and "new" marks what joined someone since you last looked
- **Rescan unnamed faces** only merges groups without names

### Search
Tap "Search photos" on Albums and describe what is in a photo, or the text written on it. Dates
("2025", "March", "last week") and album names become filters you can remove. Pick faces to show
photos with any of those people.

Turn on indexing first, under Settings. It runs in the background, shows its progress and speed,
and can be paused. Text reading covers Latin script.

### Bin
Binned photos are deleted after a timer (3, 7, 14 or 28 days; 14 by default). Restore one, or
undo straight after binning. "Delete all" and "Restore all" need a three-second hold.

### Settings
- Light, dark, black and wallpaper themes, with four accent colours
- How alike two faces must be to group, and the smallest face People shows
- **Storage:** what the app is using. The Similar and search indexes can each be cleared and
  rebuilt; people, names, tags, likes and the bin are kept
- **Media management:** turn it on to skip Android's confirmation dialogs and let expired photos
  be deleted in the background

## Build and install

Needs Android Studio (its bundled JDK) and Android SDK 37.1.

The AI models are not in the repository. Download them once (about 150 MB, checked against
fixed checksums):

```powershell
powershell -ExecutionPolicy Bypass -File fetch-models.ps1
```

Then build:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew :app:assembleRelease
adb install -r app\build\outputs\apk\release\app-arm64-v8a-release.apk
```

Always update with `install -r`. Uninstalling loses your names, tags and the bin's records;
binned photos then stay in Android's trash until it expires them.

The app is about 270 MB, mostly the search and face models.

## Test

```powershell
.\gradlew :app:testDebugUnitTest
$env:ANDROID_SERIAL = "emulator-5554"   # device tests refuse to run on a real phone
.\gradlew :app:connectedDebugAndroidTest
```

Debug builds install as a separate app (`app.swipeclean.debug`) and offer a one-minute bin
timer. Check anything that uses a native library in the release build too.

If a build fails with `Unable to delete directory`, some folders under `app\build` have been
flagged read-only. Run `attrib -R "app\build\*" /S /D`, or delete `app\build`.

## Layout

```
app/src/main/java/app/swipeclean/
  core/media/    MediaStore access, file details, thumbnails
  core/bin/      bin rules, repository, background purge
  core/similar/  indexing and grouping look-alikes
  core/faces/    face finding, grouping, corrections
  core/search/   search indexing, queries and ranking
  core/data/     Room database and settings
  ui/            theme and shared components
  feature/       one folder per screen
```

## Known limits

- The app ran out of memory and closed a few times on the S22 Ultra with a large library. The
  cause has not been found.
- The bin timer's background deletion has not been tried on a phone.

## Models and licences

| Used for | Model | Licence |
|---|---|---|
| Finding faces | YuNet | MIT |
| Telling faces apart | MobileFaceNet (InsightFace) | **non-commercial research only** |
| Picture search | MobileCLIP-S2 (Apple) | **research only** |
| Similar photos | MobileNetV3 with MediaPipe | Apache-2.0 |
| Reading text | ML Kit | Google's ML Kit terms |

Because of the two research-only models, do not publish or sell the app with them. Details are in
`licenses/`, along with the Schibsted Grotesk font's SIL Open Font License. A usage-statistics
uploader that comes with MediaPipe is blocked by removing it.

## Project files

| File | Purpose |
|---|---|
| `plan.md` | Design, decisions, test results and milestones |
| `instructions.md` | The owner's requirements |
| `mistakes.md` | Mistakes made and how to avoid them |
