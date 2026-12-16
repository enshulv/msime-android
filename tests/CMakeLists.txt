cmake_minimum_required(VERSION 3.18)
project(msime_host_tests LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_subdirectory(../engine engine)

add_executable(test_engine test_engine.cpp)
target_link_libraries(test_engine PRIVATE msime_engine)
if(NOT WIN32)
    target_compile_options(test_engine PRIVATE -Wall -Wextra -Wpedantic)
endif()
