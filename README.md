# Glaida

Glaida is an Android app for downloading audio and video. It uses [yt-dlp](https://github.com/yt-dlp/yt-dlp) and has a
built-in player.

Only download content you have the right to save.

## Install

Download an APK from [Releases](https://github.com/JThoumas/Glaida/releases). Most phones need `arm64-v8a`;
`universal` works on all. Android 8.0 or later.

Glaida can update itself. This can be changed in Settings > App updates.

## Languages

Glaida is available in Chinese (Simplified and Traditional), English, French, German, Indonesian, Italian, Japanese,
Korean, Portuguese (Brazil), Russian, Spanish and Turkish. It follows the language of the phone, which can be changed in
Settings > Appearance.

The translations were made with AI (Claude), not by native speakers. Corrections are welcome as an issue or a pull
request. The texts are in `app/src/main/res/values-*/`.

## Privacy

Glaida has no ads, accounts or analytics, and its developer receives no data from it. It connects to:

- the sites you open, download from or sign in to, and the servers they use
- GitHub, to update yt-dlp and Glaida (automatic checks can be turned off in Settings)
- SponsorBlock, if you turn it on
- LRCLIB, with the title and artist of a song, when you search for its lyrics or, only with "Get lyrics" on, when you
  open its download options or download it (for a playlist, this is done for each selected song)

Cookies from signing in stay in the app's private storage, are used for lookups and downloads, and are left out of
Android backups. Other app data, such as settings, folders, linked playlists and history, can be part of those backups.

## Build

```sh
./gradlew assembleDebug                 # debug APKs in app/build/outputs/apk/debug
./gradlew lintDebug testDebugUnitTest
./gradlew assembleRelease               # signed if keystore.properties exists (not in git)
```

Needs JDK 17 or later.

## CI and releases

- Every pull request and push to `main` is built, linted and tested, unless it only changes documentation. Pull request
  titles follow Conventional Commits.
- A `vX.Y.Z` tag that matches `appVersion` in `app/build.gradle.kts` builds the signed APKs and a draft release.
- After updating youtubedl-android, update `engine-source/`, run the `engine-source` workflow and publish its release
  first.

## Credits

Glaida is inspired by [Seal](https://github.com/JunkFood02/Seal), and its file name templates follow Seal's. It is a
separate project, not a fork.

Glaida isn't affiliated with or endorsed by Seal, yt-dlp, YouTube, Google or any other project or site it works with.
Names and trademarks belong to their owners.

The included libraries and programs are listed in [NOTICES](NOTICES).

## AI disclosure

Parts of the code and documentation were made with AI tools.

## License

Copyright (C) 2026 JThoumas

Glaida is free software under the [GNU General Public License, version 3 only](LICENSE). It comes with no warranty.
Third-party parts keep their own licenses.
