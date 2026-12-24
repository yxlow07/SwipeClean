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
