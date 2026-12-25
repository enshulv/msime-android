cmake_minimum_required(VERSION 3.18)
project(msime_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

file(GLOB_RECURSE msime_engine_sources CONFIGURE_DEPENDS src/*.cpp)

add_library(msime_engine STATIC ${msime_engine_sources})

target_include_directories(msime_engine PUBLIC include PRIVATE src)
find_package(Threads REQUIRED)
target_link_libraries(msime_engine PUBLIC Threads::Threads)
target_compile_options(msime_engine PRIVATE -Wall -Wextra -Wpedantic -Werror)

file(GLOB zinnia_sources CONFIGURE_DEPENDS src/handwriting/zinnia/*.cpp)
set_source_files_properties(${zinnia_sources} PROPERTIES COMPILE_OPTIONS "-w")
