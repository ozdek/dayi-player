# Dayı Player

IPTV player for Android TV, phones and tablets: Kotlin, Compose for TV, media3. No DI framework: `AppGraph.kt` wires everything.

## Where things are

`app/src/main/java/app/dayiplayer/`:
- `ui/AppRoot.kt` shows the screens of `ui/Navigator.kt`; each screen has its folder (`guide`, `player`, `library`, `search`, `home`, `radio`, `organise`…). Phone-only parts: `ui/phone`. Shared rows, buttons and dialogs: `ui/components`. Colours and sizes: `ui/theme`.
- `ui/settings/`: categories and pages are listed in `SettingsSections.kt`; the rows are in `AppearancePages`, `ViewingPages`, `ContentPages`, `PlaylistPages`, `ProfilePages`, `AiPages`, `SyncSection`, `SystemPages`, `BackupPages`, `AboutPage`; row kinds in `SettingsRows.kt`.
- `data/`: `Settings.kt` (every setting), repositories, `db` (Room; schemas in `app/schemas`), `sync` (playlist and guide loading), `backup` (backup and device sync), `record`, `ai`, `update`.
- `player/`: `PlayerController.kt`, and the ExoPlayer engine in `Media3Engine.kt`.

`core/`: parsers and rules without Android (M3U, XMLTV, Xtream, Stalker, sports). `sync-relay/`, `report-relay/`: Cloudflare Workers.
Source sets: `lite` is the released build. `vlc`, `legacy` and `fdroid` are no longer released, but their code stays (CI does not build or test them).

## Read little

Search first, then read only the part you need. Never read these whole: `README.md`, `CHANGELOG-ARCHIVE.md`, `assets/i18n/*.json`, `SettingsCatalogue.kt` (generated), `Media3Engine.kt`, `Settings.kt`. Send Gradle's output to a file and look at its errors only.

## Build and test

Needs JDK 17 and Android SDK 36.
- One test class: `./gradlew :app:testLiteDebugUnitTest --tests '*SettingsHomeTest'`
- What CI runs on a pull request: `./gradlew :core:test :app:testLiteDebugUnitTest` and the release lint. The release APK (R8) is built only on main.
- Workers: `npm test` in their folder.
- `androidTest` needs an emulator and is not in CI: compile it with `:app:compileLiteDebugAndroidTestKotlin` after changing something it uses.
- As root, `RecordingWorkerTest`'s read-only-file test fails; that is the sandbox, not the code.

## Rules

- **A new setting:** in `Settings.kt` a field in `AppSettings`, its key, its read and its write; a row with a `setting_…` tag on its page; an icon in `SettingIcons.kt`; then run `python3 tools/ai/settings_catalogue.py` (the settings search and the assistant read its list).
- **Texts:** `t("English")` or `tf("… %s", value)`. Translations are in `app/src/main/assets/i18n/<language>.json`, keyed by the English text, one per line. Add them to all languages with one script, not file by file.
- **New screens** must fit every theme: `Tokens.corners()`, `Tokens.Cell`, `pageBackground()`, and `ui/components/Text` (not tv-material3's). Channel and group names use `NameText`.
- Everything works with only D-pad, OK and Back, also with an empty list. Keep it light: TV sticks are slow.
- Never put channels, playlists, server addresses or logins in code, tests or screenshots.
- **CHANGELOG.md:** write for viewers, under `## Unreleased`. The release notes are the section named after the version, so keep the `## <version> — <date>` form. A release also raises `versionCode` and `versionName` in `app/build.gradle.kts`.
- **"What's new" window:** a few lines for the version in `app/src/main/assets/whats_new.json`, keyed by the exact `versionName` (no entry: no window), with translations like any other text.
- More on testing and pull requests: `CONTRIBUTING.md`.
