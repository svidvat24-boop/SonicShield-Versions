cmake_minimum_required(VERSION 3.22.1)
project("sonicshield_audio" LANGUAGES CXX)

add_library(
    sonicshield_audio
    SHARED
    native_aaudio_engine.cpp
)

target_compile_features(sonicshield_audio PRIVATE cxx_std_17)
target_compile_options(sonicshield_audio PRIVATE -O3 -ffast-math -Wall -Wextra)

find_library(log-lib log)
target_link_libraries(sonicshield_audio ${log-lib} dl)
