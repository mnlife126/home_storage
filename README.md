# Home Storage

An Android "home storage" file manager, inspired by Owlfiles, that **orchestrates** three
mature, best-of-breed apps instead of reinventing them:

| Role | Companion app | Package |
| --- | --- | --- |
| Mount WebDAV / network storage | [DAVx5](https://www.davx5.com/) | `at.bitfire.davdroid` |
| Play video / audio | [Just (Video) Player](https://github.com/moneytoo/Player) | `com.brouken.player` |
| Sync folders (rclone) | [Round Sync](https://github.com/newhinton/Round-Sync) | `io.github.x0b.rs` |

Home Storage itself provides a **unified WebDAV file browser** and acts as the launcher/hub that
hands work off to the companion apps via Android `Intent`s.

## Features

- **Multiple WebDAV accounts** — server URL, username and password. Credentials are stored with
  `EncryptedSharedPreferences` (Android Keystore-backed) and excluded from backups.
- **Unified file browser** — folder navigation with breadcrumbs, sorting (name / size / modified),
  search, and a file-details sheet. File-type icons for video, audio, images, documents, archives.
- **Playback** — tapping a media file (or its play button) launches **Just Player** when installed,
  otherwise falls back to a system chooser. Because external players can't see the in-app
  WebDAV credentials, the stream URL is handed over with encoded basic-auth userinfo.
- **Storage mapping** — the *Companion apps* screen detects whether DAVx5 is installed and opens
  it (or its store page) so you can mount your network storage as a device account.
- **Sync** — the sync action and the *Companion apps* screen launch Round Sync (installing it
  first if needed) to run your rclone tasks.
- **Polish** — Material 3 UI, dark mode, English and Simplified Chinese localization.

## How it works together

1. **Mount** your storage in **DAVx5** (or point Home Storage's WebDAV account straight at your
   server — both work; DAVx5 additionally exposes the mount to other apps/SAF).
2. **Browse** files in Home Storage.
3. **Play** media — Home Storage forwards the authenticated URL to **Just Player**.
4. **Sync** — Home Storage launches **Round Sync** for rclone-based synchronization.

> Note on Round Sync: it does not expose a broadly documented, stable public deep-link API for
> triggering an arbitrary folder sync, so the integration launches the app for the user to pick
> the remote/task. If a stable intent contract becomes available it can be wired into
> `integration/Sync.kt`.

## Tech stack

- Kotlin + Jetpack Compose (Material 3), Navigation Compose
- OkHttp for the internal WebDAV (`PROPFIND`) client
- `androidx.security:security-crypto` for encrypted credential storage
- `minSdk 24`, `targetSdk 34`

## Building

```bash
./gradlew assembleDebug        # build the debug APK -> app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # run unit tests
```

CI (GitHub Actions, `.github/workflows/android.yml`) runs the unit tests, builds the debug APK
and uploads it as a build artifact on every push and pull request.

## Project structure

```
app/src/main/java/com/mnlife/homestorage/
├─ data/           # Account model, encrypted AccountStore, WebDAV client + PROPFIND parser
├─ integration/    # CompanionApp launcher, Playback (Just Player), Sync (Round Sync)
├─ ui/             # Compose screens: accounts, browser, companions + navigation & theme
└─ util/           # size/date formatters, file-type detection
```
