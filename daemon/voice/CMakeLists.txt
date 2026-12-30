cmake_minimum_required(VERSION 3.22)
project(p26dictation C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF)
set(WHISPER_BUILD_EXAMPLES OFF)
set(WHISPER_BUILD_TESTS OFF)
set(WHISPER_BUILD_SERVER OFF)
set(GGML_NATIVE OFF)
set(GGML_OPENMP OFF)
set(GGML_CPU_ARM_ARCH armv8-a)
set(GGML_CCACHE OFF)
# An archive has no upstream Git checkout. Do not bind it to a parent
# repository or embed the absolute path of the machine that built the APK.
set(GIT_EXE OFF CACHE FILEPATH "Disable parent repository lookup" FORCE)
set(GGML_BUILD_COMMIT "whisper-v1.9.6")
set(WHISPER_BUILD_COMMIT "v1.9.6")
add_compile_options("$<$<CONFIG:Release>:-g0>"
                    "-ffile-prefix-map=${WHISPER_SRC}=whisper.cpp"
                    "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=daemon/voice")
add_subdirectory("${WHISPER_SRC}" whisper EXCLUDE_FROM_ALL)
add_library(p26dictation SHARED speech.cpp)
target_link_libraries(p26dictation PRIVATE whisper log)
target_link_options(p26dictation PRIVATE -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
