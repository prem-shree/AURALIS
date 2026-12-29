cmake_minimum_required(VERSION 3.22.1)
project(auralis_unlock CXX)

add_library(auralis_unlock SHARED unlock.cpp)
target_compile_features(auralis_unlock PRIVATE cxx_std_17)
target_compile_options(auralis_unlock PRIVATE -Os -Wall -Wextra -Werror -fvisibility=hidden -fno-exceptions -fno-rtti)
target_link_options(auralis_unlock PRIVATE -Wl,--gc-sections)
