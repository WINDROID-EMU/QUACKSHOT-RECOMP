cmake_minimum_required(VERSION 3.18.1)
project(quackshot_native)

add_library(quackshot_native SHARED
    native_renderer.cpp
    native_audio.c
)

find_library(log-lib log)
find_library(android-lib android)
find_library(sles-lib OpenSLES)

target_link_libraries(quackshot_native
    ${log-lib}
    ${android-lib}
    ${sles-lib}
)
