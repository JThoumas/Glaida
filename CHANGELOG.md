# Changelog

All notable changes to this project are documented here. Versions follow [Semantic Versioning](https://semver.org).
## v1.5.0 - 2026-12-24

### Features
- **downloads:** Show clear progress, and a pop-up at start and finish (#28)
- **playlists:** Skip songs a folder already has, and sync from Home (#29)
- **folders:** Select, delete and arrange folders, songs and history (#30)
- **player:** Add Previous to the mini player, and swipe down to close it (#31)

### Fixes
- Keep previews working while yt-dlp updates itself (#27)
## v1.4.0 - 2026-12-23

### Build and CI
- Check for dependency updates monthly and skip major versions (#14)
- Update the download engine to youtubedl-android 0.18.1 (#23)
- Pack the source code of the bundled download engine (#24)

### Documentation
- Explain what Glaida connects to and stores (#26)

### Features
- **player:** Choose full screen or sheet for either style (#21)
- **settings:** Show the license texts in the app (#25)

### Fixes
- Update bundled libraries with known vulnerabilities (#17)
- Leave unknown artist, album and date tags empty instead of NA (#19)
- Keep uploader email addresses off the screen and out of files (#20)
- Keep sign-in cookies out of Android backups (#22)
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

