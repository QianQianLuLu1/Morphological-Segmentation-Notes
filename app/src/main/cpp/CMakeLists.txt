cmake_minimum_required(VERSION 3.22.1)
project(pronunciada_jni LANGUAGES C CXX)

# Pinned, local sources only. See tools/pronunciada.md for provenance.
file(GLOB CORE CONFIGURE_DEPENDS "third_party/pronunciada/csrc/pronunciation-*.cc")
file(GLOB FBANK CONFIGURE_DEPENDS "third_party/kaldi-native-fbank/csrc/*.cc")
add_library(pronunciada_jni SHARED
    pronunciation-jni.cc
    ${CORE} ${FBANK}
    third_party/kissfft/kiss_fft.c
    third_party/kissfft/kiss_fftr.c)

target_compile_features(pronunciada_jni PRIVATE cxx_std_17)
target_include_directories(pronunciada_jni PRIVATE
    third_party third_party/kissfft third_party/onnxruntime)
# Resolve the API from the same ORT Android AAR that Kokoro uses.
target_compile_definitions(pronunciada_jni PRIVATE ORT_API_MANUAL_INIT)
target_compile_options(pronunciada_jni PRIVATE
    -ffp-contract=off -fvisibility=hidden
    $<$<CONFIG:Debug>:-O1> $<$<CONFIG:Debug>:-gline-tables-only>)
target_precompile_headers(pronunciada_jni PRIVATE
    "$<$<COMPILE_LANGUAGE:CXX>:<algorithm$<ANGLE-R>>"
    "$<$<COMPILE_LANGUAGE:CXX>:<cmath$<ANGLE-R>>"
    "$<$<COMPILE_LANGUAGE:CXX>:<memory$<ANGLE-R>>"
    "$<$<COMPILE_LANGUAGE:CXX>:<string$<ANGLE-R>>"
    "$<$<COMPILE_LANGUAGE:CXX>:<unordered_map$<ANGLE-R>>"
    "$<$<COMPILE_LANGUAGE:CXX>:<vector$<ANGLE-R>>"
    "$<$<COMPILE_LANGUAGE:CXX>:<onnxruntime_cxx_api.h$<ANGLE-R>>")
target_link_options(pronunciada_jni PRIVATE -Wl,-z,max-page-size=16384 -Wl,--exclude-libs,ALL)
target_link_libraries(pronunciada_jni PRIVATE dl log)
