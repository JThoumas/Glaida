# Glaida

An Android media downloader built on [yt-dlp](https://github.com/yt-dlp/yt-dlp) and
[youtubedl-android](https://github.com/yausername/youtubedl-android), with Jetpack Compose UI. Share a link to
Glaida or paste it in, pick a format and folder, and it downloads in a foreground service. A built-in player
plays what you've downloaded, in one of two styles, full screen or as a sheet (Settings > Player).

Kotlin, Compose, Room, WorkManager. minSdk 26, targetSdk 36.

Only download content you have the right to save.

## Install

Download an APK from [Releases](https://github.com/JThoumas/Glaida/releases): `arm64-v8a` for most phones,
`universal` if you aren't sure. Android 8.0 or later. `SHA256SUMS` has the checksums.

Glaida asks GitHub for a newer version when you open it, at most once an hour, and by default downloads it on Wi-Fi.
Installing always needs your OK. Change this or turn it off in Settings > App updates.

## Privacy

Glaida has no ads, accounts or analytics, and its developer receives no data from it. It connects to:

- the sites whose links you open, or whose sign-in page you use, and the servers they load media and images from
- GitHub, to look for new versions of Glaida and yt-dlp (the automatic checks can be turned off in Settings)
- SponsorBlock, only if you turn it on

If you sign in to a site, its cookies are stored in the app's private storage and used for lookups and downloads.
They are left out of Android backups. Settings, download history and the list of songs you played can be part of those backups.

## Build

```sh
./gradlew assembleDebug                 # debug APKs in app/build/outputs/apk/debug
./gradlew lintDebug testDebugUnitTest
./gradlew assembleRelease               # signed if keystore.properties exists (not in git)
```

JDK 17 or later, for example Android Studio's bundled JBR.

## CI and releases

- `ci` runs on every push to `main` and every pull request: debug build, lint and unit tests. `ci-ok` is the
  single status to watch. Docs-only changes skip the build.
- PR titles must follow Conventional Commits (`fix(ui): ...`).
- To release: bump `appVersion` in `app/build.gradle.kts` (`versionCode` is derived from it), commit
  `chore: release vX.Y.Z`, then `git tag vX.Y.Z && git push origin main vX.Y.Z`. The `release` workflow
  checks the tag against `appVersion`, builds signed APKs (arm64-v8a and universal) with the key stored in
  the `RELEASE_*` repo secrets, and creates a draft GitHub release with `SHA256SUMS` to check and publish by hand. `vX.Y.Z-beta.1` style tags
  become prereleases.
- `engine-source` packs the source code of the bundled programs (FFmpeg, aria2, Python and others) for the
  GPL. After updating youtubedl-android, update `engine-source/`, run this workflow on `main` and publish its
  draft release. `release` stops if the source of the current version isn't published.

## Credits

Glaida is inspired by [Seal](https://github.com/JunkFood02/Seal), a yt-dlp app for Android by JunkFood02. Its
file name templates follow Seal's. Glaida is a separate project, not a fork.

Glaida isn't affiliated with or endorsed by Seal, yt-dlp, YouTube, Google or any other project or site it works
with. Their names and trademarks belong to their owners.

The libraries and programs Glaida ships with are listed in [NOTICES](NOTICES).

## AI disclosure

Parts of this project, including code and documentation, were made with the help of AI tools. It may contain
mistakes, so please open an issue if you find one.

## License

Copyright (C) 2026 JThoumas

Glaida is free software under the [GNU General Public License, version 3](LICENSE). It comes with no warranty.
The third-party parts keep their own licenses.
