cmake_minimum_required(VERSION 3.22.1)
project("zcore")

# Performance & Obfuscation Optimizations
if(CMAKE_BUILD_TYPE STREQUAL "Release")
    set(OPT_FLAGS "-Os -flto -fvisibility=hidden -fdata-sections -ffunction-sections")
    # Strong Strip: Remove all symbols and debugging info
    set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,--gc-sections -Wl,--strip-all")
else()
    set(OPT_FLAGS "-O2")
endif()

if(ANDROID_ABI STREQUAL "arm64-v8a")
    add_definitions(-DANDROID_ARM_NEON=ON)
    # Hardware Crypto & NEON
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} ${OPT_FLAGS} -march=armv8-a+crypto")
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} ${OPT_FLAGS} -march=armv8-a+crypto")
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} ${OPT_FLAGS} -mfpu=neon -mfloat-abi=softfp")
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} ${OPT_FLAGS} -mfpu=neon -mfloat-abi=softfp")
else()
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} ${OPT_FLAGS}")
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} ${OPT_FLAGS}")
endif()

add_library(zcore SHARED
        zcore.cpp
        zcore_archive.cpp
        search_engine.cpp
        recovery_engine.cpp
        arsc_scanner.cpp
        analysis_engine.cpp
        7z/7z_bridge.cpp
        unrar/unrar_bridge.cpp
        libarchive/libarchive_bridge.cpp)

include_directories(. 7z unrar libarchive)

# Support 16 KB page sizes for Android 15+
target_link_options(zcore PRIVATE "-Wl,-z,max-page-size=16384")

find_library(log-lib log)
find_library(z-lib z)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(zcore
        ${log-lib}
        ${z-lib}
        ${jnigraphics-lib})
