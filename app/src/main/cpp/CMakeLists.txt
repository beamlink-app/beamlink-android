cmake_minimum_required(VERSION 3.22.1)

project(beamlink_msquic LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(MSQUIC_ROOT "${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/msquic")
set(MSQUIC_ANDROID_DIR "${MSQUIC_ROOT}/android/${ANDROID_ABI}")
set(MSQUIC_INCLUDE_DIR "${MSQUIC_ROOT}/src/src/inc")
set(MSQUIC_LIBRARY "${MSQUIC_ANDROID_DIR}/lib/libmsquic.so")

if(NOT DEFINED MSQUIC_VERSION)
    set(MSQUIC_VERSION "2.5.7")
endif()

add_library(beamlink_msquic SHARED msquic_jni.cpp)
target_compile_definitions(beamlink_msquic PRIVATE MSQUIC_VERSION="${MSQUIC_VERSION}")
target_include_directories(beamlink_msquic PRIVATE "${MSQUIC_INCLUDE_DIR}")
target_link_libraries(beamlink_msquic PRIVATE log)
target_link_options(beamlink_msquic PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,-z,common-page-size=16384")

if(EXISTS "${MSQUIC_LIBRARY}")
    add_library(msquic SHARED IMPORTED)
    set_target_properties(msquic PROPERTIES IMPORTED_LOCATION "${MSQUIC_LIBRARY}")
    target_link_libraries(beamlink_msquic PRIVATE msquic)
else()
    message(FATAL_ERROR "libmsquic.so not found for ${ANDROID_ABI} at ${MSQUIC_LIBRARY}; run AndroidApp/scripts/build-msquic-android.sh")
endif()
