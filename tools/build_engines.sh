#!/bin/bash
# Builds the game engines (libretro cores) for arm64-v8a and puts them in app/src/main/jniLibs/arm64-v8a/libcore_<name>.so.
#
#   ANDROID_NDK_HOME=/path/to/ndk/30.0.16248370 ENGINES_SRC=/path/to/sources tools/build_engines.sh [name...]
#
# Needs git, cmake and ninja. Sources are fetched at the exact revisions in tools/engines.txt.
# Every engine is linked with tools/vfs/one_vfs.c, which lets it open games straight from a folder the player picked.
set -u
cd "$(dirname "$0")/.."
ROOT=$PWD
NDK=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the NDK folder (30.0.16248370)}
SRC=${ENGINES_SRC:-$ROOT/engines-src}
OUT=$ROOT/app/src/main/jniLibs/arm64-v8a
LOG=$SRC/logs
J=${JOBS:-2}
ABI=arm64-v8a
API=29
TC=$NDK/toolchains/llvm/prebuilt/$(ls "$NDK/toolchains/llvm/prebuilt" | head -1)/bin
mkdir -p "$SRC" "$LOG" "$OUT"

want() { [ ${#ONLY[@]} -eq 0 ] && return 0; for w in "${ONLY[@]}"; do [ "$w" = "$1" ] && return 0; done; return 1; }
ONLY=("$@")

while read -r dir url rev; do
  [ -z "$dir" ] || [ "${dir:0:1}" = "#" ] && continue
  [ -d "$SRC/$dir/.git" ] && continue
  git init -q "$SRC/$dir" && git -C "$SRC/$dir" remote add origin "$url" && git -C "$SRC/$dir" fetch -q --depth 1 origin "$rev" \
    && git -C "$SRC/$dir" checkout -q FETCH_HEAD && git -C "$SRC/$dir" submodule update -q --init --recursive --depth 1
done < tools/engines.txt

# Our own fixes to an engine: tools/patches/<folder>-<what>.patch, put in once.
for f in tools/patches/*.patch; do
  d=; while read -r x _; do case "$(basename "$f")" in "$x"-*) d=$SRC/$x;; esac; done < tools/engines.txt; [ -n "$d" ] && [ -d "$d" ] || continue
  git -C "$d" apply --reverse --check "$ROOT/$f" 2>/dev/null || git -C "$d" apply "$ROOT/$f" || { echo "$f doesn't fit"; exit 1; }
done

VFS=$SRC/one_vfs.o
"$TC/aarch64-linux-android$API-clang" -O2 -fPIC -c tools/vfs/one_vfs.c -o "$VFS" || exit 1
WRAP=""
for f in fopen fopen64 open open64 openat __open_2 stat lstat stat64 lstat64 fstatat access faccessat opendir realpath; do WRAP="$WRAP -Wl,--wrap=$f"; done
LINK="$VFS $WRAP -Wl,-z,max-page-size=16384"

# Source file names that engines keep for their error messages carry the build folder: swap it for a neutral one of
# the same length, so the libraries don't name the machine they were built on.
scrub() { python3 - "$1" "$SRC" <<'PY'
import sys
f, src = sys.argv[1], sys.argv[2].rstrip('/') + '/'
neutral = ('/src/' + 'x' * len(src))[:len(src) - 1] + '/'
d = open(f, 'rb').read(); open(f, 'wb').write(d.replace(src.encode(), neutral.encode()))
PY
}
put() { # built file, name
  cp "$1" "$OUT/libcore_$2.so" && "$TC/llvm-strip" "$OUT/libcore_$2.so" && scrub "$OUT/libcore_$2.so"
  "$TC/llvm-nm" -D --defined-only "$OUT/libcore_$2.so" | grep -q retro_one_vfs_set && echo "   ok $(du -h "$OUT/libcore_$2.so" | cut -f1)" || echo "   NO FILE SHIM in $2"
}
ndk() { # name dir(parent of jni) extra-args...
  local name=$1 dir=$2; shift 2; want "$name" || return
  echo "[$(date +%T)] $name"
  ( cd "$SRC/$dir/jni" && { [ "${FRESH:-1}" = 0 ] || rm -rf ../obj ../libs; } && "$NDK/ndk-build" -j"$J" APP_ABI=$ABI APP_PLATFORM=android-$API "APP_LDFLAGS=$LINK" "$@" ) > "$LOG/$name.log" 2>&1
  local so; so=$(find "$SRC/$dir/libs/$ABI" "$SRC/$dir/../libs/$ABI" -name '*.so' ! -name 'libc++*' 2>/dev/null | head -1)
  if [ -n "$so" ]; then put "$so" "$name"; else echo "   FAILED (see $LOG/$name.log)"; fi
}
cm() { # name dir target pattern extra-args...
  local name=$1 dir=$2 target=$3 pat=$4; shift 4; want "$name" || return
  echo "[$(date +%T)] $name"
  local B=$SRC/$dir/build-one
  [ "${FRESH:-1}" = 1 ] && rm -rf "$B"
  ( cmake -S "$SRC/$dir" -B "$B" -G Ninja -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=$ABI -DANDROID_PLATFORM=android-$API \
      -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 "-DCMAKE_SHARED_LINKER_FLAGS=$LINK" "-DCMAKE_MODULE_LINKER_FLAGS=$LINK" "$@" \
    && cmake --build "$B" -j"$J" --target "$target" ) > "$LOG/$name.log" 2>&1
  local so; so=$(find "$B" -name "$pat" | head -1)
  if [ -n "$so" ]; then put "$so" "$name"; else echo "   FAILED (see $LOG/$name.log)"; fi
}

ndk fceumm   libretro-fceumm
ndk snes9x   snes9x/libretro
ndk gpgx     Genesis-Plus-GX/libretro
ndk pcsx     pcsx_rearmed
ndk fuse     fuse-libretro/build
ndk puae     libretro-uae
cm  mgba     mgba mgba_libretro 'mgba_libretro*.so' -DBUILD_LIBRETRO=ON -DBUILD_SHARED=OFF -DBUILD_STATIC=OFF -DBUILD_QT=OFF -DBUILD_SDL=OFF -DBUILD_GL=OFF \
    -DBUILD_GLES2=OFF -DBUILD_GLES3=OFF -DUSE_FFMPEG=OFF -DUSE_ZLIB=ON -DUSE_PNG=OFF -DUSE_LIBZIP=OFF -DUSE_MINIZIP=OFF -DUSE_SQLITE3=OFF -DUSE_ELF=OFF \
    -DUSE_LUA=OFF -DUSE_EDITLINE=OFF -DUSE_DISCORD_RPC=OFF -DUSE_EPOXY=OFF -DENABLE_SCRIPTING=OFF -DSKIP_LIBRARY=ON
ndk pico     picodrive
ndk pce      beetle-pce-fast-libretro USE_CHEATS=1       # its phone build leaves them out
ndk ngp      beetle-ngp-libretro
ndk wswan    beetle-wswan-libretro
ndk stella   stella2014-libretro
ndk prosys   prosystem-libretro
ndk handy    libretro-handy
ndk vice     vice-libretro
ndk mupen    mupen64plus-libretro-nx/libretro GLES3=1 HAVE_PARALLEL_RDP=0 HAVE_PARALLEL_RSP=0 HAVE_THR_AL=0
ndk ppsspp   ppsspp/libretro "APP_CPPFLAGS=-frtti -fexceptions" "APP_CFLAGS=-DPNG_ARM_NEON_OPT=0"
cm  melonds  melonds-ds melondsds_libretro 'melondsds_libretro*.so' -DENABLE_OPENGL=OFF
cm  flycast  flycast flycast_libretro 'flycast_libretro*.so' -DLIBRETRO=ON -DUSE_OPENMP=OFF
want fbneo && python3 tools/fbneo_arcade.py "$SRC/FBNeo"      # arcade games only
ndk fbneo    FBNeo/src/burner/libretro

if want ppsspp; then
  # The PSP engine's own data files (fonts, firmware stand-ins, compatibility lists), unpacked on first PSP game.
  ( cd "$SRC/ppsspp/assets" && rm -f "$ROOT/app/src/main/assets/engines/ppsspp.dat" && mkdir -p "$ROOT/app/src/main/assets/engines" && \
    zip -qr -9 "$ROOT/app/src/main/assets/engines/ppsspp.dat" flash0 compat.ini compatvr.ini knownfuncs.ini langregion.ini vfpu \
      ppge_atlas.zim ppge_atlas.meta font_atlas.zim font_atlas.meta asciifont_atlas.zim asciifont_atlas.meta lang/en_US.ini ) && echo "   PSP data ok"
fi
echo "[$(date +%T)] done"
