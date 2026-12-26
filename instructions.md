# Instructions

What the owner asked for. Update this file when an instruction is added or changed.

## Product
- Android app called **SwipeClean**.
- Performant. This is a hard requirement: "ensure that".
- Takes in types of media. Images first; other types later.
- Gallery with albums. Opening an album lets you browse its photos.
- **Swipe up to delete.** (Stated twice.)
- Swipe down in the viewer first meant going back to the album (2026-12-24); it now opens the action bar, see below.
- Bin timer: 14 days by default; choices 3, 7, 14, 28.
- For personal use, not the Play Store.
- The owner will connect their phone for testing later.
- Advanced sorting: a lightweight, fast AI model (XGBoost or something else) that sorts
  by similarity, so unwanted photos can be mass deleted.
- Deleted items go to a dedicated bin and are deleted after a set timer.

## Design
- Clean and minimal.
- Themeable.
- Likes https://composables.com/
- Use the frontend-design skill for the aesthetic.

## Code and process
- Keep code simple and clean.
- Use libraries where needed; do not recreate common things.
- Use git with appropriate branches.
- Keep `plan.md` with a modular plan.
- Keep `mistakes.md`: mistakes made and how to avoid them.
- Keep `instructions.md`: what the owner said.
- Write a `README.md`.
- Plan first and let the owner read it before building.

## Added 2026-12-24
- Double tap likes a photo and **moves** it into its own album ("SwipeClean Liked").
- Album titles and photo counts must never be covered by rounded corners.
- The bin control is a red half circle with a trash icon, at the bottom of the viewer where
  the "Bin" button was. Only at the bottom, none at the top. No Like button (double tap likes).
- The photo keeps a margin and never runs into the top or bottom bar.
- A red tint on the photo grows as it is swiped up.
- After binning, the next photo is shown.
- Swipe up moves the photo straight up, and bins it once half of it is gone.
- The bin control is a flat half oval, 60% of the width and not tall, with a 20dp trash icon only:
  no words or numbers.
- While similar photos or a similarity or blur sort are loading, blur the screen, block touch and
  show a loading spinner.
- Album grid: hold to select, drag to select a range, pinch to change thumbnail size.
- Screen transitions, including back, are a short fade. The owner disliked the default.
- One app on the phone only: never install the debug copy there.
- The plain spinning-icon loader looked bad to the owner; use the progress ring.
- Videos belong in the app too, and motion ("live") photos should play.
- Holding an album or a photo opens a menu of actions ("right click"); holding and dragging
  still selects.
- Videos need the basic controls: play/pause, a timeline that can be scrubbed, times, sound.
- People page: faces found by an AI model and grouped as Face 1, Face 2, ...; names and
  corrections are saved; a grid shows whole photos or face crops; only new photos are
  scanned. You choose which albums; the scan runs in the background.
- When anything runs on a timer, check it every 2 minutes: errors, and is the output expected.
- A photo with several faces belongs to each of those people, unless a face is too small to
  see. The smallest size is a visual slider in Settings.
- New photos are matched against the people already found, without reshuffling them.
- When asked to test on the phone, do that; do not add emulator rounds first.
- Merge picker is a grid of faces; holding a face and dragging it onto another merges them, after asking.
- People has a "Name faces" page for naming unnamed faces one at a time; name suggestions scroll.
- Photos can be tagged with people, several at once, from the viewer or a hold menu. "Name faces" covers Others too.
- Swipe down on a photo drops an action bar across the top, not a popup menu (this replaces going straight back to the album).
- A hold selects; tapping more photos adds them.
- Albums can be sorted by People, with names in small grey text under each photo.
- On Name faces, naming the first face names the whole group; a tapped face is named alone.
- "Delete all" and "Restore all" in the bin ask first, with a button held for 3 seconds.
- Search uses MobileCLIP (your choice). Plain words plus tagged people (any of them), dates and albums; picture contents and text in images.
- Text in images: Latin script is enough.
- Every button must look like a button in every theme (use Theme.colors.control). Settings is a bottom tab.
- The bottom tabs are icons without words. Indexing shows its speed in photos/s.
- When you tag someone in a photo, the app looks for their face there, using their other faces.
- Favourite people have a little star and are pinned first; double tapping the face also toggles it.
- Selection looks the same everywhere: a border and a small round tick at the top right.
- People: remember whether you view photos or faces. A button on each photo removes the person, with Undo.
- No star on a face unless it is a favourite; favourite by double tap or the hold menu.
- The remove-person buttons on photos show only in quick remove mode.
- "Not this person" moves the face to an unnamed person that waits to be renamed or hidden; grouping must not move it.
- The action bar sits below the back button and photo info, and shows the album and full file path.
- The People page does not show single faces as groups; a face you removed from someone still waits there.
- Search indexing keeps going while faces are being grouped.
- In a person’s photos, the pull-down bar also offers Not this person, Move to and Use as cover.
- An option to rescan unnamed faces (see the 2026-12-26 rule below: it only merges unnamed groups).
- Mark what is new on a person (see the last rule). A person's photos sort like the album, and by when they were added.
- Separate significant stretches of time with faded red lines.
- Always install new builds on the phone, without asking.
- From 2026-12-26: a rescan only merges unnamed groups, and never adds faces to people with names.
- Face grouping defaults to 35% alike (stricter). Every slider in Settings shows its number.
- "New" on a person means photos that joined them since you last looked; leaving their page clears it.
- A group can be destroyed by breaking it up: each face becomes its own unnamed face.
- A like can be taken back (double tap, or Unlike); the photo returns to the folder it came from.
- Rescan sits in a menu at the top right of People, and its result message goes away by itself.
- Store only where a face is, not pictures of it. Cut hidden and other faces when they are opened.
- Settings can clear the Similar and search indexes; people, names, tags, likes and the bin are never cleared by it.
- The pull-down bar has an Info button that shows the file's metadata.
- Pull-down bar buttons are plain icons with no text, boxes or borders, like Samsung Gallery.
