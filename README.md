# SwipeClean

An Android gallery for clearing out photos quickly: swipe up to bin a photo, group
look-alikes, and remove them in bulk. Binned photos are deleted after a timer. Everything
runs on the phone. The app does not have the network permission; a usage-statistics
uploader that comes with MediaPipe is blocked by removing it.

**Status:** version 0.1, checked on an Android 17 emulator and a Galaxy S22 Ultra (Android 16).
The bin timer's background deletion has not been tried on a phone. See [plan.md](plan.md).

## What it does
- People: faces grouped on the phone, which you can name, merge and correct
- Photos and videos, and motion photos that play when you land on them
- Albums and a photo grid, sorted by date, size, similarity or blur
- In the grid: hold and drag to select, pinch to resize thumbnails (album covers too)
- Hold a photo or an album for its menu: open, like, share, move to bin
- Full-screen viewer: swipe up to bin, down to go back, sideways to browse, pinch to zoom
- Double tap to like: the photo moves to the "SwipeClean Liked" folder when you leave the album
- **Similar:** groups look-alikes and suggests one to keep. Nothing is selected for you
- Bin with a countdown (3, 7, 14 or 28 days), restore, and undo
- Light, dark, black and wallpaper themes, four accents

Android 12 or newer.

## Build and install
Needs Android Studio (its bundled JDK) and Android SDK 37.1.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew :app:assembleRelease
adb install -r app\build\outputs\apk\release\app-arm64-v8a-release.apk
```

Always update with `install -r`. Uninstalling loses the bin's records; binned photos then
stay in Android's trash until it expires them.

To skip Android's confirmation dialogs and let expired photos be deleted in the
background, turn on **media management** from the app's Settings.

## Test
```powershell
.\gradlew :app:testDebugUnitTest
$env:ANDROID_SERIAL = "emulator-5554"   # device tests refuse to run on a real phone
.\gradlew :app:connectedDebugAndroidTest
```

Debug builds install as a separate app (`app.swipeclean.debug`) and offer a one-minute bin
timer. Check anything that uses a native library in the release build too.

If a build fails with `Unable to delete directory`, some folders under `app\build` have
been flagged read-only. Run `attrib -R "app\build\*" /S /D`, or delete `app\build`.

## Layout
```
app/src/main/java/app/swipeclean/
  core/media/    MediaStore access
  core/bin/      bin rules, repository, background purge
  core/similar/  indexing and grouping
  core/data/     Room database and settings
  ui/            theme and shared components
  feature/       one folder per screen
```

## Project files
| File | Purpose |
|---|---|
| `plan.md` | Design, decisions, test results and milestones |
| `instructions.md` | The owner's requirements |
| `mistakes.md` | Mistakes made and how to avoid them |

The Schibsted Grotesk font is under the SIL Open Font License (`licenses/`).

## Search index

Settings, then Search, prepares photos for searching: what they show and the Latin-script text in them.
It runs on the phone, in the background, and can be paused. The picture model is Apple's MobileCLIP-S2,
licensed for research use only (`licenses/mobileclip.txt`).

## Search

Tap "Search photos" on Albums. Describe what is in a photo or the text written on it. Dates ("2025",
"March", "last week") and album names turn into filters you can remove. Pick faces to show only
photos with any of those people.

Tag someone the scan missed and their face is searched for in that photo. Star a person, or double
tap their face, to pin them to the top of People.
