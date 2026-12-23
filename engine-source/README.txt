Source code of Glaida's download engine
=======================================

Glaida contains youtubedl-android 0.18.1, which brings FFmpeg, aria2, Python, QuickJS, yt-dlp and the
libraries they use. This archive holds the source code of those programs and the scripts that built them.
Glaida's own source code is at https://github.com/JThoumas/Glaida.

What is where
-------------

sources/                 The original source code, one folder for each Termux package. The projects that
                         aren't Termux packages are the .tar.gz files next to those folders.
recipes/                 The Termux recipe of each package: build options, patches and, for libandroid-glob,
                         libandroid-posix-semaphore and libcrypt, the source code itself.
recipes/COMMITS.txt      The commit of https://github.com/termux/termux-packages each recipe comes from.
termux-packages.tar.xz   Termux's build system.
SOURCES.tsv              Where each file was downloaded, with its hash or commit.
SHA256SUMS               The hash of every file in this archive.
NOTICES, licenses/       The copyright notices and licenses.

How to build it
---------------

The programs were built by Termux in July to September 2025 with Android NDK r28c, which isn't included here.

1. Unpack termux-packages.tar.xz. On Linux with Docker, start the build environment from that folder with
   ./scripts/run-docker.sh
2. For a package you want to build, replace its folder in packages/ with the one in recipes/.
3. Run ./build-package.sh -a aarch64 ffmpeg (or aria2, python, quickjs). The other values for -a are arm, i686
   and x86_64. The recipe downloads the source again; if an address no longer works, use the copy in sources/.
4. BUILD_FFMPEG.md and BUILD_PYTHON.md in the youtubedl-android source describe how the resulting packages
   are packed into the files that the app loads (libffmpeg.zip.so, libpython.zip.so, libaria2c.zip.so).
