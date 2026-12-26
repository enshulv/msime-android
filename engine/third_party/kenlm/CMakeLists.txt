file(GLOB msime_kenlm_sources CONFIGURE_DEPENDS lm/*.cc util/*.cc util/double-conversion/*.cc)
list(FILTER msime_kenlm_sources EXCLUDE REGEX "_main\\.cc$")

add_library(msime_kenlm STATIC ${msime_kenlm_sources})
target_include_directories(msime_kenlm SYSTEM PUBLIC ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_definitions(msime_kenlm
    PUBLIC KENLM_MAX_ORDER=6 _LIBCPP_ENABLE_CXX17_REMOVED_UNARY_BINARY_FUNCTION
    PRIVATE NDEBUG)
target_compile_options(msime_kenlm PRIVATE -w)
set_target_properties(msime_kenlm PROPERTIES POSITION_INDEPENDENT_CODE ON)

add_executable(msime_build_binary EXCLUDE_FROM_ALL lm/build_binary_main.cc)
target_link_libraries(msime_build_binary PRIVATE msime_kenlm)
target_compile_options(msime_build_binary PRIVATE -w)
