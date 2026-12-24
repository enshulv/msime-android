cmake_minimum_required(VERSION 3.18)
project(msime_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(msime_engine STATIC
    src/utf8.cpp
    src/syllables.cpp
    src/fuzzy.cpp
    src/dictionary.cpp
    src/shuangpin.cpp
    src/lattice.cpp
    src/nine_key.cpp
    src/user_dictionary.cpp
    src/punctuation.cpp
    src/local_modes.cpp
    src/japanese.cpp
    src/zhuyin.cpp
    src/helpcode.cpp
    src/session.cpp
    src/capi.cpp
)

target_include_directories(msime_engine PUBLIC include)
target_compile_options(msime_engine PRIVATE -Wall -Wextra -Wpedantic -Werror)
