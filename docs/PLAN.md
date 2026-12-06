# Plan and decisions

Single-user project (see `README.md`). Each decision lists what was chosen and why, so a later session does not re-litigate it.

## Goals

1. Koofr sync that needs no hassle: log in once, one database, edits flow both ways.
2. A very simple, very light UI: one flat list, floating panels, everything within about two taps, no animation.
3. Kill the confirmation chain: logins that need a code from another login that needs its own confirmation. Capture codes and links automatically, and show them as chips.

## Decisions

### Product scope
- **Hardcoded for the owner.** Friends and multi-account support were dropped (2026-12-06). Hardcode non-secret values (database path, Koofr mount); never hardcode the app password.
- **Target hardware:** Pixel 7 Pro, rooted, Android 16 max. minSdk 23, targetSdk 36, edge-to-edge. The old test phone (Android 13) is secondary.
- **2FA secrets live in the same vault as passwords.** The owner accepted the tradeoff: the hassle of signing in everywhere costs more than the added risk.
- **Passkeys** stay supported (KeePassDX credential provider); they sidestep Google's new-device challenges.

### Sync
- **Koofr REST API first.** WebDAV and Android-file-provider providers exist only as stubs (`SyncProvider.kt`); they will probably be deleted in the single-user cleanup.
- **Retrofit + OkHttp + Gson.** Basic auth with email and a Koofr app password.
- **Credentials:** AES-GCM with the Android Keystore (`KoofrCredentialStore.kt`).
- **One default database:** `/keepass/master.keepass.kdbx` on Koofr. Found if present, otherwise offered creation ("Create empty" or "From phone"). A browsed database is copied, never moved, and an existing file at that path is never overwritten.
- **Sync trigger:** automatic, on save (FileObserver `CLOSE_WRITE`) and on open. Not a background poller.
- **Conflict policy:** three-way MD5 comparison (mine vs last-synced base vs remote). Upload uses `overwriteIfHash`, so the server answers 409 if the remote changed underneath us. On 409, download the remote copy and use KeePassDX's own merge (`DatabaseKDBXMerger`, via `mergeDatabaseFrom`), then upload again. Unmergeable cases write a `master.keepass.conflict-<ms>.kdbx` copy instead of losing data.
- **Merge race:** a near-simultaneous commit from two devices lost desktop edits once. Fixed with a single-merge lock (60 s wait, 61 s retry) and a cap of 2 attempts per remote hash.
- **Login UX:** set up once on first launch, pops up again by itself if credentials stop working, switch account by logging out in settings. First-boot screen offers "skip for now" and "don't bug me about Koofr"; this belongs to the "friends" machinery and may be removed.

### UI
- **Flat list home, floating panels over it.** Chosen over navigation stacks because the list is never replaced, which keeps everything within two taps.
- **No animation, no ripples.** Plain text countdown. Chosen for lightness and zero motion lag.
- **Compose, foundation only, no Material.** The owner wanted very light; bundled Material widgets add weight and ripples.
- **Palette: near-black plus amber** (`#0A0A0A`, `#161616`, `#262626`, `#E8E8E8`, `#8C8C8C`, accent `#FFB84D`, on-accent `#1A1200`, danger `#FF6B6B`). Amber has about 11:1 contrast on the background, is distinct from success green and danger red, and is gentle at night.
- **Built as a separate UI-only app first** (`ui.thing`) against a `VaultRepository` interface and a fake repository, then married to the engine. Reason: Gemini in AI Studio could produce it cheaply and the result could be inspected before touching the engine.
- **Decisions made when reviewing AI Studio's plan:** Settings opens from a button in the bottom bar; the password is tap-to-copy with a separate Show/Hide toggle; Delete lives in the Edit panel in danger red; Lock only calls `repository.lock()`; incoming chips stack above the bottom bar, are individually dismissable, and are capped at the 3 newest; the scrim is semi-transparent black (about 60%) so the list stays visible; the clipboard clear uses a main-thread `Handler` (UI-only for now).
- **Marry into the existing `app` module (option A),** not a separate Gradle module: smallest change, easy to undo, and the old activities keep working under the engine's services until retired one by one.

### Automation (planned, none built yet)
- **TOTP** built in (KeePassDX already supports HOTP/TOTP fields), plus importing Aegis exports (plain JSON and `otpauth://` links).
- **Code capture:** SMS (`RECEIVE_SMS`), notifications (`NotificationListenerService`), and Gmail.
- **Magic links:** a user-maintained list of sender addresses whose emails carry "press this link to log in". When such an email arrives, show a floating chip with the link's domain only. Tap opens the default browser; long tap copies the link; it never opens by itself. Gmail is read over IMAP with an app password as a one-shot fetch triggered by the notification, not a persistent connection. First version can be a heads-up notification with action buttons; a true overlay can follow.
- **Intent window:** the app only auto-fills or approves within about 60 s after it itself filled a login form. Otherwise codes and prompts are only displayed. This limits abuse by a stray notification or message.
- **Accessibility-service autofill fallback** so it works in apps and sites without being a keyboard (no Magikeyboard dependency), with root auto-granting what Android makes hard to grant.
- **Root helper (Magisk):** `pm grant` for runtime permissions, `appops` for restricted settings and overlay, and the battery whitelist. No cheap hacking: nothing that bypasses another app's security.
- **Proton Mail is deferred** (no IMAP without Bridge, and its logins are not currently a pain point). Options when needed: Bridge, forwarding to Gmail, or codes only.

## Roadmap

1. [x] Koofr REST client, login, credential storage
2. [x] Find-or-create default database, restore, sync on save, merge with race lock
3. [x] Biometric fix, hints off
4. [x] UI app (`ui.thing`), inspected, de-Googled, runs on device
5. [ ] Compose + minSdk 23 in this repo (in progress; see `HANDOFF.md`)
6. [ ] Drop in UI package with fake repository and temporary launcher
7. [ ] Real `VaultRepository` over KeePassDX; replace launcher
8. [ ] Single-user cleanup of Koofr code, debug logs, `allowBackup` off, log out / settings entry
9. [ ] TOTP display and Aegis import
10. [ ] SMS and notification code capture, intent window
11. [ ] Gmail IMAP fetch and magic-link chips
12. [ ] Accessibility autofill fallback and root helper
13. [ ] Proton Mail, if and when it becomes a headache

## Safety checklist

- Revoke and regenerate the Koofr app password (it was pasted in chat several times).
- Keep real passwords out of debug builds until sync is trusted.
- Keep a separate backup of the real vault.
- Never commit secrets, keystores, or `.env` files.

## Things to verify

- Android 15+ may redact OTP text from notification listeners.
- Proton Mail forwarding availability on the owner's plan.
- Aegis license (believed GPL-3, which is compatible with this fork).
