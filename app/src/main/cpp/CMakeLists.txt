cmake_minimum_required(VERSION 3.22.1)
project(one C CXX)
set(CMAKE_CXX_STANDARD 20)

# libchdr reads squeezed disc images (.chd), so the library can tell what's on them. Decoders only, from LZMA SDK 24.05 and zstd 1.5.6.
add_library(chd STATIC chd/libchdr_bitstream.c chd/libchdr_cdrom.c chd/libchdr_chd.c chd/libchdr_flac.c chd/libchdr_huffman.c
    chd/lzma/LzmaDec.c chd/lzma/LzmaEnc.c chd/lzma/LzFind.c chd/lzma/CpuArch.c chd/zstd/zstddeclib.c)
target_include_directories(chd PUBLIC chd/include PRIVATE chd/lzma chd/zstd)
target_compile_definitions(chd PRIVATE Z7_ST)
target_compile_options(chd PRIVATE -O2 -fvisibility=hidden -ffunction-sections -w)

# rcheevos 12.5 (RetroAchievements' own library, MIT), without its Windows and editing parts.
file(GLOB RC rcheevos/src/api/*.c rcheevos/src/client/*.c rcheevos/src/hash/*.c rcheevos/src/libretro/*.c rcheevos/src/runtime/*.c rcheevos/src/util/*.c)
add_library(rcheevos STATIC ${RC})
target_include_directories(rcheevos PUBLIC rcheevos rcheevos/include PRIVATE rcheevos/src rcheevos/src/util rcheevos/src/hash rcheevos/src/client rcheevos/src/api rcheevos/src/runtime rcheevos/src/libretro ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_definitions(rcheevos PUBLIC RC_HASH_NO_ENCRYPTED RC_DISABLE_LUA RC_CLIENT_SUPPORTS_HASH)
target_compile_options(rcheevos PRIVATE -O2 -fvisibility=hidden -ffunction-sections -w)

add_library(one SHARED host.cpp jni.cpp disc.cpp trophies.cpp)
target_include_directories(one PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_options(one PRIVATE -O2 -fvisibility=hidden -Wall -Wno-unused-function)
target_link_libraries(one chd rcheevos log android EGL GLESv3 aaudio dl z)
target_link_options(one PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")
