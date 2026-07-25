# Home Storage

An Android "home storage" file manager, inspired by Owlfiles, that is **self-contained**: it has
its own WebDAV client, a built-in video/audio player and built-in file transfer, so you can
configure WebDAV, play MP4 and sync files **without installing any other app**.

| Role | Built in as | Previously needed |
| --- | --- | --- |
| Configure & browse WebDAV / network storage | In-app encrypted WebDAV accounts + file browser | [DAVx5](https://www.davx5.com/) |
| Play video / audio | Built-in Media3 (ExoPlayer) player | [Just (Video) Player](https://github.com/moneytoo/Player) |
| Download / upload (sync) files | Built-in WebDAV transfer engine | [Round Sync](https://github.com/newhinton/Round-Sync) |

Those three apps are no longer required. They remain **optional** on the *Companion apps* screen
only for advanced extras (e.g. DAVx5 exposing your storage to other apps via a system account/SAF,
or Round Sync's full rclone feature set).

## Features

- **Multiple WebDAV accounts** — server URL, username and password. Credentials are stored with
  `EncryptedSharedPreferences` (Android Keystore-backed) and excluded from backups.
- **Unified file browser** — folder navigation with breadcrumbs, sorting (name / size / modified),
  search, and a file-details sheet. File-type icons for video, audio, images, documents, archives.
- **Basic file management** — create folders and, from each file's overflow menu, rename, move
  (with a folder picker) or delete files and folders. Works across every backend (WebDAV `MKCOL` /
  `MOVE` / `DELETE`, local SAF, and NFS).
- **Built-in playback** — tapping a media file (or its play button) opens the app's own Media3
  player. Audio files open a dedicated, polished **"Now Playing"** screen (album art, title/artist,
  scrubbable progress bar and transport controls) while video uses the full-screen player. The
  stream is fetched straight from WebDAV, with credentials attached as an `Authorization` header
  (never embedded in the URL).
- **Built-in photo viewer** — tapping an image opens it online in a pinch-to-zoom viewer that streams
  from any backend, or hand it to an external app with the *Open with…* action.
- **Play with another app** — each media file also offers a *Play with…* action that hands the
  stream to an external player of your choice via a system chooser, so you can let a specialised app
  handle formats or features the built-in player does not.
- **Built-in transfers / sync** — download a single file or a whole folder (recursively) to the
  device's `Downloads/HomeStorage`, and upload local files into the current WebDAV folder. A
  **multi-select** mode lets you pick any mix of files and folders and download them all at once
  (folders recurse). Progress (bytes transferred) is shown live in the browser and any in-flight
  transfer can be **cancelled**. On Android 10+ downloads use `MediaStore` so no storage permission
  is needed.
- **Optional companions** — the *Companion apps* screen can still detect and launch DAVx5, Just
  Player or Round Sync if you want their advanced features, but nothing here depends on them.
- **Polish** — Material 3 UI, dark mode, English and Simplified Chinese localization.

## How it works

1. **Add a WebDAV account** in Home Storage (server URL, username, password).
2. **Browse** your files with breadcrumbs, search and sorting.
3. **Play** any video/audio — it opens in the built-in player.
4. **Download/upload** files or whole folders with the toolbar actions; watch progress in the
   transfers bar.

## Tech stack

- Kotlin + Jetpack Compose (Material 3), Navigation Compose
- OkHttp for the internal WebDAV client (PROPFIND / GET / PUT / MKCOL)
- AndroidX Media3 (ExoPlayer + `media3-datasource-okhttp`) for the built-in player
- `androidx.security:security-crypto` for encrypted credential storage
- `minSdk 24`, `targetSdk 34`

## Building

```bash
./gradlew assembleDebug        # build the debug APK -> app/build/outputs/apk/debug/
./gradlew assembleRelease      # build the release APK -> app/build/outputs/apk/release/
./gradlew testDebugUnitTest    # run unit tests
```

### Release signing

By default the release build is signed with the debug key so the resulting APK is installable
without any extra setup. To sign with your own key, set these environment variables (locally or as
GitHub Actions secrets):

| Variable | Meaning |
| --- | --- |
| `RELEASE_KEYSTORE_FILE` | Path to the `.jks` / `.keystore` file |
| `RELEASE_KEYSTORE_PASSWORD` | Keystore password |
| `RELEASE_KEY_ALIAS` | Key alias |
| `RELEASE_KEY_PASSWORD` | Key password |

CI (GitHub Actions, `.github/workflows/android.yml`) runs the unit tests, builds **both the debug
and release APKs** and uploads each as a build artifact (`home-storage-debug-apk` /
`home-storage-release-apk`) on every push and pull request. To have CI sign the release build with
your own key, add repository secrets `RELEASE_KEYSTORE_BASE64` (the keystore base64-encoded),
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`.

## Project structure

```
app/src/main/java/com/mnlife/homestorage/
├─ data/           # Account model, encrypted AccountStore, WebDAV client (list/get/put) + parser
├─ integration/    # Built-in Playback launcher + optional CompanionApp helpers
├─ player/         # Built-in Media3 (ExoPlayer) PlayerActivity
├─ transfer/       # Built-in WebDAV download/upload/sync engine (TransferManager)
├─ ui/             # Compose screens: accounts, browser, companions + navigation & theme
└─ util/           # size/date formatters, file-type detection
```
