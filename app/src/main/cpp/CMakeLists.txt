cmake_minimum_required(VERSION 3.22.1)
project(il2cppnative CXX)

# Kotlin port of Metadata.kt / Elf.kt (dump_game.py core) callable via JNI.
# Native parser helpers: symbol search, relocations, metadata + ELF fingerprints.
add_library(il2cppnative SHARED
    elf.cpp
    metadata.cpp
    sha256.cpp
    utf8.cpp
    specs.cpp
    context.cpp
    sectionhelper.cpp
    json.cpp
    buildscript.cpp
    dumpcs.cpp
    parser.cpp
    jni_wrapper.cpp
)

target_compile_features(il2cppnative PRIVATE cxx_std_17)
target_compile_options(il2cppnative PRIVATE -Wall -Wextra -Wno-unused-parameter)
