# Glaida

An Android media downloader built on yt-dlp ([youtubedl-android](https://github.com/yausername/youtubedl-android)),
with Jetpack Compose UI. Share a link to Glaida or paste it in, pick a format and folder, and it downloads in
a foreground service.

Kotlin, Compose, Room, WorkManager. minSdk 26, targetSdk 36.

## Build

```sh
./gradlew assembleDebug                 # debug APKs in app/build/outputs/apk/debug
./gradlew lintDebug testDebugUnitTest
./gradlew assembleRelease               # signed if keystore.properties exists (not in git)
```

JDK 17 or later. On this Mac `~/.gradle/gradle.properties` points `org.gradle.java.home` at Android
Studio's bundled JBR.

## CI and releases

- `ci` runs on every push to `main` and every pull request: debug build, lint and unit tests. `ci-ok` is the
  single status to watch. Docs-only changes skip the build.
- PR titles must follow Conventional Commits (`fix(ui): ...`).
- To release: bump `appVersion` in `app/build.gradle.kts` (`versionCode` is derived from it), commit
  `chore: release vX.Y.Z`, then `git tag vX.Y.Z && git push origin main vX.Y.Z`. The `release` workflow
  checks the tag against `appVersion`, builds signed APKs (arm64-v8a and universal) with the key stored in
  the `RELEASE_*` repo secrets, and creates a draft GitHub release with `SHA256SUMS` to check and publish by hand. `vX.Y.Z-beta.1` style tags
  become prereleases.
