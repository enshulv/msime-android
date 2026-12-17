cmake_minimum_required(VERSION 3.18)
project(msime_android LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(ENGINE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../engine)

add_library(msime SHARED
    jni_bridge.cpp
    ${ENGINE_DIR}/src/utf8.cpp
    ${ENGINE_DIR}/src/syllables.cpp
    ${ENGINE_DIR}/src/fuzzy.cpp
    ${ENGINE_DIR}/src/dictionary.cpp
    ${ENGINE_DIR}/src/shuangpin.cpp
    ${ENGINE_DIR}/src/lattice.cpp
    ${ENGINE_DIR}/src/nine_key.cpp
    ${ENGINE_DIR}/src/user_dictionary.cpp
    ${ENGINE_DIR}/src/punctuation.cpp
    ${ENGINE_DIR}/src/local_modes.cpp
    ${ENGINE_DIR}/src/japanese.cpp
    ${ENGINE_DIR}/src/zhuyin.cpp
    ${ENGINE_DIR}/src/helpcode.cpp
    ${ENGINE_DIR}/src/session.cpp
    ${ENGINE_DIR}/src/capi.cpp
)

target_include_directories(msime PRIVATE ${ENGINE_DIR}/include)

target_compile_options(msime PRIVATE -O2 -fvisibility=hidden -Wall -Wextra -Wno-unused-parameter)
target_link_libraries(msime log)
