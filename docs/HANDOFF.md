> **SUPERSEDED (2026-12-06).** The project moved to `BerKetKet/ui.thing` (branch `de-google`), now called Digitalis. Read `docs/HANDOFF.md` there. This branch is kept as a record of the KeePassDX-graft approach and because `koofr-sync` here is the reference for the Koofr sync code.
> Correction: in a local clone of this repo `origin` is upstream Kunzisoft and the fork remote is named `mine`, so fetch this branch with `git fetch mine handoff`.

# Handoff: read this first

Written 2026-12-06 (Africa/Addis_Ababa) so any session can continue where the last one stopped.

## The person and how to work with them

- Goes by Devops / Bereket, Addis Ababa. Linux (CachyOS), zsh, JDK 21, Gradle via `./gradlew`.
- Everything here is an experiment: the point is proving it can be done and learning. Do not over-engineer, do not stress.
- Wants minimal-investment solutions, clever workarounds first, and to do it ourselves only when there is no clever way.
- Friendly, a bit humorous tone. Plain copy-pasteable shell commands (not step-cards).
- Wants decisions walked through one step at a time, with the reasoning for each choice. No arbitrary defaults, no running ahead and building unprompted.
- For large audits or bulk checks: one thorough, systematic, verified pass, not many reactive rounds.
- Never ask them to paste secrets. They pasted the Koofr app password into chat several times; make sure it has been revoked and regenerated.
- Google AI Studio ignores instructions, so its output is always inspected before use, and it gets only a spec, never the repo.

## Hardware

- Test phone: rooted (Magisk) TrebleDroid, Android 13, minSdk irrelevant. `su` gives uid 0.
- Target phone: Pixel 7 Pro, arriving 2026-12-07, will be rooted, tops out at Android 16 (API 36).

## Repos and paths

- This repo: `BerKetKet/KeePassDX` (public fork). Local: `~/projects/keepass.app.workshop/KeePassDX`. Working branch `koofr-sync`. This `handoff` branch only adds docs and moves the upstream README to `README.upstream.md`.
- UI repo: `BerKetKet/ui.thing` (public). `main` = AI Studio's original output, kept pristine so AI Studio can do more work. `de-google` = cleaned (Firebase, secrets plugin, KSP and signing scaffolding removed), the branch to build from.
- Local UI checkout: `~/projects/keepass.app.workshop/ui-gemini-repo` (on `de-google`).
- Gradle network timeouts were raised in `~/.gradle/gradle.properties` because the connection is slow.

## Current state (the in-flight step)

**Step 1 of the marriage: enable Compose and raise minSdk to 23 in this repo.** Applied locally, not committed, build currently failing.

What was changed (uncommitted, on `koofr-sync`):

- `gradle/libs.versions.toml`: added `compose-bom = "2024.09.03"`, `activity-compose = "1.9.3"`, the libraries `androidx-compose-bom/foundation/ui/runtime` and `androidx-activity-compose`, and the plugin `kotlin-compose` (version = Kotlin, 2.0.0).
- `build.gradle.kts`: `alias(libs.plugins.kotlin.compose) apply false`.
- `app/build.gradle.kts`: the `kotlin.compose` plugin, `minSdk = 23` (the app module only; libraries stay at 19), `buildFeatures { compose = true }`, and the five Compose dependencies.

Why those versions: KeePassDX is on Kotlin 2.0.0, so Compose must be a version built in the Kotlin 2.0 era. BOM 2024.09.03 is Compose 1.7.3.

The build failed with 8 compile errors, all from `activity-compose` pulling in `androidx.activity` 1.9.x, which made `onNewIntent` and `ActivityResultLauncher` use non-null `Intent`. We keep the new activity (the UI uses `enableEdgeToEdge`, introduced in activity 1.8) and adapt the old sources. Run from the repo root:

```
F=app/src/main/java/com/kunzisoft/keepass
sed -i 's/override fun onNewIntent(intent: Intent?)/override fun onNewIntent(intent: Intent)/' $F/activities/GroupActivity.kt $F/activities/MainCredentialActivity.kt
sed -i 's/^            input: Intent?,$/            input: Intent,/' $F/activities/legacy/DatabaseActivity.kt
sed -i '/override fun getContract(): ActivityResultContract<Intent?, \*> {/,/^        }$/c\        override val contract: ActivityResultContract<Intent, *>\n            get() = builder.contract' $F/activities/legacy/DatabaseActivity.kt
python3 -I docs/fix_device_unlock.py $F/biometric/DeviceUnlockFragment.kt
./gradlew assembleLibreDebug
```

`docs/fix_device_unlock.py` should print `replaced 1`. It rewrites the nullable `launch(...createConfirmDeviceCredentialIntent(...))` call in `DeviceUnlockFragment.kt` into a `?.let`. These edits were tested on a scratch clone for exact matches, but not compiled. If more errors appear, they are the same class of nullability change and are fixed the same way. Once it builds, run the app, confirm Koofr login, sync and fingerprint still work, then commit.

## Next steps, in order (one at a time, with the person)

1. Finish step 1 above and commit.
2. Copy `vault/ui/*.kt` from `ui.thing` (`de-google`) into a new package in this repo's `app` module, plus a temporary launcher activity hosting `VaultRoot` with `FakeVaultRepository`. Expect theme friction: KeePassDX uses AppCompat themes, the new activity extends `ComponentActivity`. Do not delete the old activities; the engine's services still run through them.
3. Write the real `VaultRepository` over KeePassDX's database: entries, then save/delete, then TOTP, generatePassword, syncState (from `KoofrSync`), lock. Replace the launcher. Remove the "friends" machinery in the Koofr code (skip buttons, WebDAV and FileProvider stubs, browse and custom-path features). Hardcode non-secret values; never hardcode the app password.
4. Cleanup: remove debug `Log.i("KoofrSync", ...)` lines, calm the toasts, set `allowBackup` off.
5. Automation features, each its own step (see `docs/PLAN.md`).

## Known gotchas

- Koofr: too many wrong logins gives HTTP 429 for a while; a wrong app password gives 401. Wait it out. Typing 16 characters by hand fails often; use `read -s`.
- The UI's clipboard auto-clear uses a main-thread `Handler`, which dies with the process. The engine must own clipboard clearing eventually.
- `VaultRoot` swaps to Settings with a plain `return`, so Home state (search text, selected group) resets when Settings opens. Minor.
- The UI app has `FLAG_SECURE`, so screenshots and screen recording are blocked; describe the UI in words when asking for feedback.
- Android 15+ may redact OTP text from notification listeners. Unverified; check on the Pixel.
- Not yet checked: Proton Mail forwarding options, and the Aegis license (believed GPL-3).
