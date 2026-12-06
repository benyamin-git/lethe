cmake_minimum_required(VERSION 3.22.1)

project(lethe_tags LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# NDK r28 defaults to 16 KB page alignment, but keep this explicit for the
# shared TagLib library and the JNI wrapper.
set(CMAKE_SHARED_LINKER_FLAGS
    "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")

set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_BINDINGS OFF CACHE BOOL "" FORCE)
set(WITH_ZLIB ON CACHE BOOL "" FORCE)

set(TAGLIB_SOURCE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/taglib")
add_subdirectory(
    "${TAGLIB_SOURCE_DIR}"
    "${CMAKE_CURRENT_BINARY_DIR}/taglib"
)

# Android does not use versioned shared-library names; keep the packaged file
# exactly libtag.so so libtaglib_jni.so can find it.
set_target_properties(tag PROPERTIES VERSION "" SOVERSION "")

add_library(taglib_jni SHARED taglib_jni.cpp)
target_include_directories(taglib_jni PRIVATE
    "${TAGLIB_SOURCE_DIR}"
    "${TAGLIB_SOURCE_DIR}/taglib"
    "${TAGLIB_SOURCE_DIR}/taglib/toolkit"
    "${CMAKE_CURRENT_BINARY_DIR}/taglib"
)
target_compile_options(taglib_jni PRIVATE -Wall -Wextra -Werror)
target_link_libraries(taglib_jni PRIVATE tag)
target_link_options(taglib_jni PRIVATE "-Wl,-z,max-page-size=16384")
