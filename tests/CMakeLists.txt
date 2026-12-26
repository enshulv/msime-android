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

find_package(Python3 REQUIRED COMPONENTS Interpreter)
set(japanese_builder ${CMAKE_CURRENT_SOURCE_DIR}/../tools/build_japanese.py)
set(japanese_fixtures "")
foreach(fixture J L A)
    set(source_dir ${CMAKE_CURRENT_SOURCE_DIR}/japanese/fixtures/${fixture})
    set(packed ${CMAKE_CURRENT_BINARY_DIR}/japanese_fixtures/${fixture}.dat)
    file(GLOB fixture_files CONFIGURE_DEPENDS ${source_dir}/*)
    add_custom_command(OUTPUT ${packed}
        COMMAND ${Python3_EXECUTABLE} -B ${japanese_builder} build ${source_dir} ${packed}
        DEPENDS ${japanese_builder} ${fixture_files})
    list(APPEND japanese_fixtures ${packed})
endforeach()
add_custom_target(japanese_fixtures ALL DEPENDS ${japanese_fixtures})

file(GLOB test_sources CONFIGURE_DEPENDS */*_test.cpp)
foreach(source ${test_sources})
    if(NOT MSIME_KENLM)
        file(STRINGS ${source} builds_a_model REGEX "language_support\\.h|util/murmur_hash\\.hh")
        if(builds_a_model)
            continue()
        endif()
    elseif(source MATCHES "/without_kenlm_test\\.cpp$")
        continue()
    endif()
    get_filename_component(name ${source} NAME_WE)
    get_filename_component(module_dir ${source} DIRECTORY)
    get_filename_component(module ${module_dir} NAME)
    set(target ${module}.${name})
    add_executable(${target} ${source})
    target_include_directories(${target} PRIVATE ${CMAKE_CURRENT_SOURCE_DIR} ${CMAKE_CURRENT_SOURCE_DIR}/../engine/src)
    target_link_libraries(${target} PRIVATE msime_engine)
    if(MSIME_KENLM)
        target_link_libraries(${target} PRIVATE msime_kenlm)
    endif()
    target_compile_options(${target} PRIVATE -Wall -Wextra -Wpedantic -Werror)
    target_compile_definitions(${target} PRIVATE MSIME_FIXTURE_DIR="${CMAKE_CURRENT_SOURCE_DIR}/resources")
    if(module STREQUAL "japanese")
        add_dependencies(${target} japanese_fixtures)
        target_compile_definitions(${target} PRIVATE
            MSIME_JAPANESE_FIXTURES="${CMAKE_CURRENT_BINARY_DIR}/japanese_fixtures")
    endif()
    add_test(NAME ${target} COMMAND ${target} ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/dict)
endforeach()

add_executable(golden_replay golden/replay.cpp)
target_link_libraries(golden_replay PRIVATE msime_engine)
target_compile_options(golden_replay PRIVATE -Wall -Wextra -Wpedantic -Werror)
add_test(NAME golden
    COMMAND bash ${CMAKE_CURRENT_SOURCE_DIR}/golden/check.sh $<TARGET_FILE:golden_replay>
        ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/dict ${CMAKE_CURRENT_BINARY_DIR}/golden-out)

add_test(NAME options.generator_test
    COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/options/generator_test.py)

if(NOT MSIME_SANITIZE)
    add_test(NAME resources.dictionary_tools_test
        COMMAND ${Python3_EXECUTABLE} -B -m unittest discover -s ${CMAKE_CURRENT_SOURCE_DIR}/../tools/dictionary/tests
            -t ${CMAKE_CURRENT_SOURCE_DIR}/../tools/dictionary/tests)
endif()

if(MSIME_KENLM)
    add_test(NAME engine.works_without_kenlm
        COMMAND ${CMAKE_CTEST_COMMAND}
            --build-and-test ${CMAKE_CURRENT_SOURCE_DIR} ${CMAKE_CURRENT_BINARY_DIR}/without-kenlm
            --build-generator ${CMAKE_GENERATOR}
            --build-target resources.without_kenlm_test
            --build-options -DMSIME_KENLM=OFF -DMSIME_SANITIZE=${MSIME_SANITIZE}
                -DCMAKE_CXX_COMPILER_LAUNCHER=${CMAKE_CXX_COMPILER_LAUNCHER}
            --test-command ${CMAKE_CTEST_COMMAND} -R resources.without_kenlm_test --no-tests=error)
endif()
