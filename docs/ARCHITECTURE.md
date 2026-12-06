# Architecture

## Layers

```
 New UI (Compose, package vault.ui)             <- from BerKetKet/ui.thing
        |  VaultRepository (interface)
        v
 Repository implementation (to be written)      <- adapts KeePassDX's database
        |
 KeePassDX engine: database module (KDBX), crypto module, services, biometrics, autofill
        |
 sync package: KoofrSync -> SyncProvider -> KoofrRestProvider -> Koofr REST API
```

Planned automation sits beside the repository and feeds `VaultRepository.incoming`: SMS receiver, notification listener, Gmail IMAP fetcher, accessibility service, root helper.

## Sync package (`app/src/main/java/com/kunzisoft/keepass/sync/`)

| File | Role |
|---|---|
| `SyncProvider.kt` | interface (`create`, `remoteVersion`, `download`, `upload`), `SyncException` (AlreadyExists, BadLogin, Conflict, RateLimited), WebDAV and FileProvider stubs |
| `KoofrRestProvider.kt` | Retrofit API; maps HTTP 401 / 409 / 429 to exceptions; `remoteVersion` returns null on 404; `create()` ensures the folder first |
| `KoofrCredentialStore.kt` | Keystore-backed `KoofrCredentials(email, appPassword, mountId)` |
| `KoofrLogin.kt` | `koofrLogin(email, appPassword)` returns credentials with the primary mount |
| `KoofrLoginActivity.kt` | programmatic login screen, shown once per run |
| `DefaultDatabase.kt` | `PATH = "/keepass/master.keepass.kdbx"` |
| `KoofrBootstrap.kt` | find-or-create flow, KDBX magic-byte check when importing from the phone |
| `KoofrSync.kt` | FileObserver watcher, three-way MD5 compare, upload / pull / merge request, conflict copies, single-merge lock |

Other touched files:

- `activities/FileDatabaseSelectActivity.kt`: launcher; calls `KoofrBootstrap`, `koofr.check()` in `onResume`, `uploadPending()` after database creation, `KoofrLoginActivity.maybeShow`.
- `activities/legacy/DatabaseLockActivity.kt`: `KoofrSync.attach` in `onPostResume`, `koofrCanMerge`, `koofrMerge` (`mergeDatabase(save = true, fromDatabaseUri = from, mainCredential = null)`; a null credential reuses the open database's key).
- `services/DatabaseTaskNotificationService.kt`: after a merge task saves, calls `KoofrSync.merged(...)`.
- `viewmodels/DeviceUnlockViewModel.kt`: biometric "IV already used" fix (reset order in `encryptCredential`).
- `res/values/donottranslate.xml`: education hints off, biometric unlock on by default.
- `AndroidManifest.xml`: INTERNET permission and `KoofrLoginActivity`.

## Koofr REST API notes

- Base `https://app.koofr.net/`, Basic auth (account email + app password).
- `GET api/v2/mounts`: list mounts, the primary one is used.
- `GET api/v2/mounts/{mount}/files/list?path=`: directory listing, includes the file `hash` (MD5).
- `GET content/api/v2/mounts/{mount}/files/get?path=`: download.
- `POST content/api/v2/mounts/{mount}/files/put?path=&filename=&info=true&autorename=false&overwrite=false&overwriteIfHash=`: upload. `overwriteIfHash` gives **409** when the remote hash differs. Creating over an existing file with `overwrite=false` gives **400**.
- `POST api/v2/mounts/{mount}/files/folder`: create a folder.
- Too many failed logins gives **429** (a penalty timeout); a wrong password gives **401**.

## Why the merge is trusted

KeePassDX already ships KDBX merge (`DatabaseKDBXMerger`, `MergeDatabaseRunnable`). The sync layer only decides when to merge and guarantees the upload cannot clobber a newer remote (server-side `overwriteIfHash`). The one data-loss incident (near-simultaneous commits) was a race in when merge started, fixed with the single-merge lock.

## UI module (`vault.ui`, from `ui.thing`)

Files: `VaultRoot`, `HomeScreen`, `EntryPanel`, `EditPanel`, `IncomingChips`, `SettingsScreen`, `VaultPrimitives`, `VaultClipboard`, `Colors`, `VaultRepository`, `FakeVaultRepository`.

- `VaultRoot` owns the overlay state (`None`, `Viewing(id)`, `Editing(id?)`), the incoming chip list (capped at 3), and the Settings route.
- Panels are in-window layers over a semi-transparent scrim, not `Dialog`s, so `FLAG_SECURE` always applies and there are no system window animations.
- External actions are lambdas: `onOpenLink`, `onCopyLink`, `onFill`, and `SettingsCallbacks`.
- Dependencies: Compose foundation, ui, runtime, activity-compose, coroutines. No Material.

## Build facts

- KeePassDX: Kotlin 2.0.0, KSP 2.0.0-1.0.21, AGP 8.13.2, Room 2.6.1, JDK 17 target, flavors `libre` and `free` (build `libre`).
- Compose pinned to the Kotlin 2.0 era (BOM 2024.09.03). Do not bump Compose without bumping Kotlin.
- `activity-compose` 1.9.x brings `androidx.activity` 1.9.x, which made `Intent` non-null in `onNewIntent` and `ActivityResultLauncher`; the old sources were adapted (see `HANDOFF.md`).
