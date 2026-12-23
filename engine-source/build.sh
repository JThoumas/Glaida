#!/usr/bin/env bash
# Packs the source code of the programs inside youtubedl-android into one archive, as the GPL and LGPL ask.
# It runs in the engine-source workflow on Linux (needs bash 5, curl, git, cargo and GNU tar).
#
# termux-packages.txt lists each Termux package in the engine with the commit of the recipe that built it.
# The recipe gives the download address and the SHA-256 of the original source; a wrong hash stops the script.
#
# Use: engine-source/build.sh <output directory>
set -euo pipefail

version=0.18.1 # youtubedl-android, same as in gradle/libs.versions.toml
newest_recipe=c855a09b4 # the most recent commit in termux-packages.txt

here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$1"
dist=$(cd "$1" && pwd)
work=$(mktemp -d)
name=glaida-engine-source-$version
out=$work/$name
termux=$work/termux-packages
mkdir -p "$out/sources" "$out/recipes"

grep -qx "youtubedl = \"$version\"" "$here/../gradle/libs.versions.toml" ||
  { echo "The app doesn't use youtubedl-android $version: update this script and termux-packages.txt" >&2; exit 1; }

# download <url> <sha256> <file>
download() {
  echo "$3 <- $1"
  mkdir -p "$(dirname "$3")"
  curl -fsSL --retry 5 --retry-all-errors --connect-timeout 30 -o "$3" "$1"
  echo "$2  $3" | sha256sum --check --quiet
  printf '%s\t%s\t%s\n' "${3#"$out"/}" "$2" "$1" >> "$out/SOURCES.tsv"
}

# from_git <name> <repository> <commit> [paths...]: for projects that aren't Termux packages
from_git() {
  local dir=$work/git-$1 file=$1-${3:0:10}.tar.gz url=$2 commit=$3
  echo "$file <- $url $commit"
  git init -q "$dir"
  git -C "$dir" fetch -q --depth 1 "$url" "$commit"
  git -C "$dir" archive --prefix="${file%.tar.gz}/" -o "$out/sources/$file" "$commit" -- "${@:4}"
  printf '%s\t%s\t%s\n' "sources/$file" "commit $commit" "$url" >> "$out/SOURCES.tsv"
}

# recipe_sources <package>: prints "url sha256" for each source of the recipe that is checked out
recipe_sources() (
  cd "$termux/packages/$1"
  export TERMUX_SCRIPTDIR=$termux TERMUX_PKG_BUILDER_DIR=$PWD TERMUX_PREFIX=/data/data/com.termux/files/usr
  set +eu
  # shellcheck disable=SC1091
  . ./build.sh > /dev/null
  for i in "${!TERMUX_PKG_SRCURL[@]}"; do
    echo "${TERMUX_PKG_SRCURL[i]} ${TERMUX_PKG_SHA256[i]}"
  done
)

printf 'file\tsha256 or commit\torigin\n' > "$out/SOURCES.tsv"

git clone -q --filter=blob:none --no-checkout https://github.com/termux/termux-packages "$termux"

# The build system those recipes run in, with every other recipe. The checkout comes first because it gets
# all the missing files at once; git archive would get them one by one.
git -C "$termux" checkout -q "$newest_recipe"
git -C "$termux" archive --prefix=termux-packages/ "$newest_recipe" | xz -T0 > "$out/termux-packages.tar.xz"

while read -r package commit; do
  git -C "$termux" checkout -q "$commit"
  cp -R "$termux/packages/$package" "$out/recipes/$package"
  sources=$(recipe_sources "$package")
  if [ -z "$sources" ]; then
    # These three have no download: their source code is in the recipe folder.
    case "$package" in
      libandroid-glob | libandroid-posix-semaphore | libcrypt) continue ;;
      *) echo "$package: no source found in its recipe" >&2; exit 1 ;;
    esac
  fi
  while read -r url sha256; do
    # The ncurses recipe takes a terminal description from foot. The engine doesn't contain those, and Codeberg
    # has packed this file again since, so its hash no longer matches.
    if [[ $url == https://codeberg.org/dnkl/foot/* ]]; then continue; fi
    file=${url%/download}
    download "$url" "$sha256" "$out/sources/$package/${file##*/}"
  done <<< "$sources"
done < "$here/termux-packages.txt"
cp "$here/termux-packages.txt" "$out/recipes/COMMITS.txt"

# Readline's recipe downloads this patch while it builds.
download https://mirrors.kernel.org/gnu/readline/readline-8.3-patches/readline83-001 \
  21f0a03106dbe697337cd25c70eb0edbaa2bdb6d595b45f83285cdd35bac84de "$out/sources/readline/readline83-001"

# The Rust libraries built into rav1e, at the versions in its Cargo.lock.
mkdir "$work/rav1e"
tar -xf "$out"/sources/librav1e/*.tar.gz -C "$work/rav1e" --strip-components=1
(cd "$work/rav1e" && cargo vendor --locked --versioned-dirs > /dev/null)
tar -C "$work/rav1e" --sort=name --owner=0 --group=0 --numeric-owner -cJf "$out/sources/librav1e/rust-libraries.tar.xz" vendor
printf '%s\t%s\t%s\n' sources/librav1e/rust-libraries.tar.xz "in rav1e's Cargo.lock" https://crates.io >> "$out/SOURCES.tsv"

# youtubedl-android itself, without the built programs that this archive has the source of.
from_git youtubedl-android https://github.com/yausername/youtubedl-android d725d5c9a18c3a99a13ee0308bf78275dc310760 \
  . ':(exclude)*.so' ':(exclude)*/res/raw/ytdlp'
from_git yt-dlp https://github.com/yt-dlp/yt-dlp 5977782142ca7e41240f07202cc9b8dcc087b401
from_git yt-dlp-ejs https://github.com/yt-dlp/ejs 4b4ac2b896d32e7f74e9135e1c35cbf6f0739a4c
from_git mutagen https://github.com/quodlibet/mutagen e38a475b4e00e248e04c50901d75b526464550d3
from_git pycryptodomex https://github.com/Legrandin/pycryptodome 38ce5293685dea957f4e7a77451351299a6ac0c2

cp "$here/README.txt" "$here/../NOTICES" "$out/"
cp -R "$here/../LICENSE" "$here/../licenses" "$out/"
(cd "$out" && find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS)

tar -C "$work" --sort=name --owner=0 --group=0 --numeric-owner -cf "$dist/$name.tar" "$name"
(cd "$dist" && sha256sum "$name.tar" > SHA256SUMS && ls -l)
