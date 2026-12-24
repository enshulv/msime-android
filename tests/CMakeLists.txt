cmake_minimum_required(VERSION 3.18)
project(msime_host_tests LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(MSIME_SANITIZE "Build with AddressSanitizer and UndefinedBehaviorSanitizer" OFF)
if(MSIME_SANITIZE)
    add_compile_options(-fsanitize=address,undefined -fno-sanitize-recover=all -fno-omit-frame-pointer -g)
    add_link_options(-fsanitize=address,undefined)
endif()

add_subdirectory(../engine engine)

enable_testing()

file(GLOB test_sources CONFIGURE_DEPENDS */*_test.cpp)
foreach(source ${test_sources})
    get_filename_component(name ${source} NAME_WE)
    get_filename_component(module_dir ${source} DIRECTORY)
    get_filename_component(module ${module_dir} NAME)
    set(target ${module}.${name})
    add_executable(${target} ${source})
    target_include_directories(${target} PRIVATE ${CMAKE_CURRENT_SOURCE_DIR} ${CMAKE_CURRENT_SOURCE_DIR}/../engine/src)
    target_link_libraries(${target} PRIVATE msime_engine)
    target_compile_options(${target} PRIVATE -Wall -Wextra -Wpedantic -Werror)
    add_test(NAME ${target} COMMAND ${target} ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/dict)
endforeach()

add_executable(golden_replay golden/replay.cpp)
target_link_libraries(golden_replay PRIVATE msime_engine)
target_compile_options(golden_replay PRIVATE -Wall -Wextra -Wpedantic -Werror)
add_test(NAME golden
    COMMAND bash ${CMAKE_CURRENT_SOURCE_DIR}/golden/check.sh $<TARGET_FILE:golden_replay>
        ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/dict ${CMAKE_CURRENT_BINARY_DIR}/golden-out)

find_package(Python3 REQUIRED COMPONENTS Interpreter)
add_test(NAME options.generator_test
    COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/options/generator_test.py)
