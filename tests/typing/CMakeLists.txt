cmake_minimum_required(VERSION 3.18)
project(msime_typing_bench LANGUAGES CXX)

set(MSIME_ENGINE ${CMAKE_CURRENT_SOURCE_DIR}/../../engine CACHE PATH "engine source tree to score")
add_subdirectory(${MSIME_ENGINE} engine)

add_executable(typing_harness harness.cpp)
target_link_libraries(typing_harness PRIVATE msime_engine)
