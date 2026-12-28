cmake_minimum_required(VERSION 3.18)
project(msime_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(EXISTS ${CMAKE_CURRENT_SOURCE_DIR}/third_party/kenlm/CMakeLists.txt)
    set(msime_kenlm_present ON)
else()
    set(msime_kenlm_present OFF)
endif()
option(MSIME_KENLM "Link KenLM and load language models" ${msime_kenlm_present})

file(GLOB_RECURSE msime_engine_sources CONFIGURE_DEPENDS src/*.cpp)

add_library(msime_engine STATIC ${msime_engine_sources})

if(MSIME_KENLM)
    add_subdirectory(third_party/kenlm)
    target_link_libraries(msime_engine PRIVATE msime_kenlm)
else()
    target_compile_definitions(msime_engine PRIVATE MSIME_WITHOUT_KENLM)
endif()

target_include_directories(msime_engine PUBLIC include PRIVATE src)
find_package(Threads REQUIRED)
target_link_libraries(msime_engine PUBLIC Threads::Threads)
add_library(msime_warnings INTERFACE)
target_compile_options(msime_warnings INTERFACE -Wall -Wextra -Wpedantic -Werror
    $<$<CXX_COMPILER_ID:GNU>:-Wunused-const-variable=1>)
target_link_libraries(msime_engine PRIVATE msime_warnings)

file(GLOB zinnia_sources CONFIGURE_DEPENDS src/handwriting/zinnia/*.cpp)
set_source_files_properties(${zinnia_sources} PROPERTIES COMPILE_OPTIONS "-w")
