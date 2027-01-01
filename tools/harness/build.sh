#!/bin/bash
# Builds the engine check for ARM Android, from the same files as the app's own host (app/src/main/cpp/CMakeLists.txt). Needs ANDROID_NDK_HOME.
set -e
H=$(cd "$(dirname "$0")" && pwd); CPP=$H/../../app/src/main/cpp; OUT=${1:-$H/out}; mkdir -p "$OUT/o"
BIN=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin; CC=$BIN/aarch64-linux-android29-clang; R=$CPP/rcheevos
for f in "$CPP"/chd/*.c "$CPP"/chd/lzma/*.c "$CPP"/chd/zstd/*.c; do o=$OUT/o/chd_$(basename "$f").o; [ "$o" -nt "$f" ] || $CC -O2 -w -DZ7_ST -I"$CPP/chd/include" -I"$CPP/chd/lzma" -I"$CPP/chd/zstd" -c "$f" -o "$o"; done
RC=(-I"$R" -I"$R/include" -I"$R/src" -I"$R/src/util" -I"$R/src/hash" -I"$R/src/client" -I"$R/src/api" -I"$R/src/runtime" -I"$R/src/libretro" -I"$CPP" -DRC_HASH_NO_ENCRYPTED -DRC_DISABLE_LUA -DRC_CLIENT_SUPPORTS_HASH)
for f in "$R"/src/*/*.c; do o=$OUT/o/rc_$(basename "$f").o; [ "$o" -nt "$f" ] || $CC -O2 -w "${RC[@]}" -c "$f" -o "$o"; done
$CC++ -std=c++20 -O2 -DONE_HARNESS -Wall -Wno-unused-function -I"$CPP/chd/include" "${RC[@]}" "$H/harness.cpp" "$CPP/host.cpp" "$CPP/disc.cpp" "$CPP/trophies.cpp" "$OUT"/o/*.o -o "$OUT/harness" -static-libstdc++ -ldl -lz -lEGL -lGLESv3
