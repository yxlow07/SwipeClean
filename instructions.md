# Instructions

What the owner asked for. Update this file when an instruction is added or changed.

## Product
- Android app called **SwipeClean**.
- Performant. This is a hard requirement: "ensure that".
- Takes in types of media. Images first; other types later.
- Gallery with albums. Opening an album lets you browse its photos.
- **Swipe up to delete.** (Stated twice.)
- "Swipe down to clean" (meaning not yet confirmed, see plan.md, Open questions).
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
- No attribution lines in commit messages or PR descriptions.
