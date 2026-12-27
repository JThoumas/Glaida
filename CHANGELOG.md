# Changelog

All notable changes to this project are documented here. Versions follow [Semantic Versioning](https://semver.org).
## v1.7.0 - 2026-12-27

### Build and CI
- **deps:** Move to Android Gradle Plugin 9 and SDK 37 (#52)
- **deps:** Update Compose, Room, WorkManager and other libraries (#53)
- **deps:** Put security fixes for libraries in one pull request (#54)

### Features
- **home:** Show the title from the file under recent downloads (#56)
- **player:** Edit the tags and covers of songs (#57)
- **settings:** Shorten the labels and descriptions
- **folders:** Show songs in the order of their playlists (#58)
- **folders:** Hold and drag to select several items (#59)

### Fixes
- **folders:** Save the order when an item is dragged again (#55)
## v1.6.0 - 2026-12-26

### Features
- **player:** Grow the bar into the full player, and swipe it to change songs (#33)
- **downloads:** Show one notification for all downloads, and one summary at the end (#35)
- **settings:** Hide linked playlists on Home, and show the navigation bar in folders (#37)
- **playlists:** Download deleted songs of a linked playlist again (#38)
- **playlists:** Use one button for the linked playlists of a folder (#39)
- **home:** Show directories in Recently downloaded, and add a switch to hide it (#42)
- **downloads:** Remember the options of the last download (#40)
- **history:** List what was played too, and play or share with fewer buttons (#41)
- **player:** Add a song menu, and queue, move or copy songs from a folder (#44)
- **history:** Move filters behind one button, and add sorting, time and folder (#45)
- **folders:** Add sorting, layout and view options (#48)
- **player:** Open the big player with a tap on a cover (#49)
- **folders:** Put songs in your own order (#50)
- **player:** Show all tags, the format and times played in Song info (#51)

### Fixes
- **player:** Keep the music playing after a short pull up and a flick down (#34)
- **downloads:** Keep the page still while scrolling the songs in a card (#36)
- **downloads:** Count only new songs when a playlist is started from Home (#46)
- **ui:** Keep the keyboard from autocorrecting links (#47)

### Performance
- **downloads:** Start downloads from YouTube much sooner (#43)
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

