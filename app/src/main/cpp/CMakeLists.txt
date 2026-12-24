cmake_minimum_required(VERSION 3.18)
project(msime_android LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
add_compile_options(-O2)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../engine engine)

file(GLOB jni_sources CONFIGURE_DEPENDS jni/*.cpp)

add_library(msime SHARED jni_bridge.cpp ${jni_sources})

target_include_directories(msime PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

target_compile_options(msime PRIVATE -Wall -Wextra -Wno-unused-parameter -Werror)
target_link_libraries(msime msime_engine log)
