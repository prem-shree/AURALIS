cmake_minimum_required(VERSION 3.22.1)
project(auralis_bridge C CXX)

# XZ Embedded, by Lasse Collin and Igor Pavlov, 0BSD. Unmodified.
add_library(xz STATIC xz/xz_crc32.c xz/xz_crc64.c xz/xz_sha256.c xz/xz_dec_stream.c xz/xz_dec_lzma2.c xz/xz_dec_bcj.c)
target_include_directories(xz PUBLIC xz)
target_compile_definitions(xz PUBLIC
        XZ_DEC_ARM64 XZ_DEC_ANY_CHECK XZ_USE_CRC64 XZ_USE_SHA256)
target_compile_options(xz PRIVATE -O2 -fvisibility=hidden)

add_library(auralis_bridge SHARED bridge.cpp)
target_compile_features(auralis_bridge PRIVATE cxx_std_20)
target_compile_options(auralis_bridge PRIVATE -O2 -Wall -Wextra -Werror -fvisibility=hidden)
target_link_libraries(auralis_bridge PRIVATE xz log)
