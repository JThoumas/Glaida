# Changelog

All notable changes to this project are documented here. Versions follow [Semantic Versioning](https://semver.org).
## v1.3.1 - 2026-12-22

### Fixes
- **player:** Make the waveform bar lower (#13)
## v1.3.0 - 2026-12-22

### Features
- **player:** Add a full-screen player with a waveform, play modes and two styles (#12)
## v1.2.1 - 2026-12-22

### Fixes
- Open shared links on any screen and make seeking work while paused (#6)
## v1.2.0 - 2026-12-22

### Build and CI
- **release:** Create releases as drafts

### Documentation
- Add GPL v3 license, notices, Seal credit and AI disclosure (#4)

### Features
- **playlists:** Sync linked playlists into folders, show quality in the player (#3)
- **update:** Check GitHub for new versions of Glaida and install them (#5)
## v1.1.0 - 2026-12-21

### Build and CI
- **deps:** Add Robolectric 4.18.1 for JVM database tests
- **deps:** Add media3-exoplayer and media3-session 1.11.2

### Features
- **folders:** Unique folder paths, history linked to folders, default folders
- **folders:** Default folder pickers, name template picker, move files on path edit
- **player:** Folder screen and background player

### Fixes
- Yt-dlp update messages, storage access on Android 8-10, download and folder bugs
- Offline detection, notification refresh, blocked storage permission
- **player:** Only Glaida can queue files; resolve paths before playing
- **folders:** Never move from a storage root, skip unfinished downloads, report leftover originals

### Maintenance
- **ui:** Consistent title bars, spacing and cards

### Tests
- Tokenizer, output template, default destination and fallback guard
## v1.0.1 - 2026-12-21

### Fixes
- **onboarding:** Readable headings in dark mode, neutral setup copy
## v1.0.0 - 2026-12-21

### Features
- Glaida

