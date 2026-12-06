> **Moved (2026-12-06):** active work continues in `BerKetKet/ui.thing` (Digitalis), which vendors this fork's engine modules and ports the Koofr sync from branch `koofr-sync`. See `docs/HANDOFF.md`.

# KeePassDX fork: Koofr sync + a new vault UI + automation

A personal, single-user fork of [KeePassDX](https://github.com/Kunzisoft/KeePassDX) (upstream README kept as `README.upstream.md`).
It is built for one person and one phone: a rooted Pixel 7 Pro. It is not a product, and "supports other users" is a non-goal.

The fork keeps KeePassDX's engine (KDBX parsing, crypto, merge, biometrics, passkeys, autofill) and adds three things:

1. **Koofr sync built in.** One default database, `/keepass/master.keepass.kdbx` on Koofr, found or created on first launch, uploaded on save, merged when it changes elsewhere.
2. **A new UI.** One flat list, floating panels, near-black with an amber accent, no animation. Developed separately as a UI-only Compose app (`BerKetKet/ui.thing`) against fake data, then married to the engine.
3. **Automation for chained logins.** Built-in TOTP (plus Aegis import), SMS / Gmail / notification code capture, magic-link chips, and a root-assisted autofill fallback. The goal is to remove "logging into A needs a code from B, which needs a confirmation from C".

## Status (2026-12-06)

| Area | State |
|---|---|
| Koofr REST client, login, Keystore credential storage | done, tested on device |
| Find-or-create default database, restore after wiping app data | done, tested |
| Sync on save (file watcher), automatic merge, conflict copies, merge race lock | done, tested |
| Fingerprint "IV has already been used" bug, biometrics on by default, tutorial hints off | done |
| New UI (`ui.thing`, branch `de-google`) | done against fake data, builds and runs on device |
| Compose + minSdk 23 enabled in this repo | **in progress**, see `docs/HANDOFF.md` |
| Real `VaultRepository` over KeePassDX | not started |
| TOTP display, Aegis import, SMS / Gmail / notification capture, magic links | not started |
| Accessibility autofill fallback, root helper | not started |

## Where to look

- `docs/HANDOFF.md`: start here when picking the project up in a new session. Exact current state, the pending fix, next steps, gotchas.
- `docs/PLAN.md`: roadmap, every decision made so far with its reasoning.
- `docs/ARCHITECTURE.md`: how the engine, the Koofr sync and the planned automation fit together; file map; Koofr API notes.
- `docs/UI-SPEC.md`: the UI specification and the `VaultRepository` contract.
- `docs/ai-studio-prompt.md`: the exact prompt used to generate the UI in Google AI Studio.

## Build

```
./gradlew assembleLibreDebug
./gradlew installLibreDebug      # phone connected, USB debugging on
```

JDK 21 and the Android SDK (compileSdk 36) are needed. On a slow connection, Gradle downloads can time out; rerunning resumes from the cache.

## Secrets

Nothing secret is committed, and nothing secret should ever be. The Koofr app password is typed into the app once and stored with the Android Keystore. Keep real vaults out of debug builds until sync is trusted, and keep a separate backup of the real `.kdbx`.

## License

GPL-3.0 like upstream (see `LICENSE`).
