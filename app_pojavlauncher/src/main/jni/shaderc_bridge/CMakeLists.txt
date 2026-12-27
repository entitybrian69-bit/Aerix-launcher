# The shaderc bridge for Minecraft 26.4's pipeline validation.
#
# This is its own CMake project on purpose: the launcher's top-level CMakeLists never calls
# project() (its libraries each do), and without a project() or enable_language() in scope
# ${CMAKE_C_COMPILER} expands to nothing - the first version of this block ran the custom command
# below as `-shared -fPIC ...` and the build died with "/bin/sh: 1: -shared: not found".
project(aerix_shaderc_bridge_lib LANGUAGES C)

set(AERIX_SHADERC_STUB_DIR "${CMAKE_CURRENT_BINARY_DIR}/link_stub")
set(AERIX_SHADERC_STUB "${AERIX_SHADERC_STUB_DIR}/libshaderc.so")
file(MAKE_DIRECTORY "${AERIX_SHADERC_STUB_DIR}")

# The stub has to be built by the *NDK* compiler for this ABI, with the target and sysroot CMake
# normally adds. Invoking ${CMAKE_C_COMPILER} on its own produced a host x86-64 object and the
# build failed with "libshaderc.so is incompatible with aarch64linux", so the two flags are
# reconstructed here: CMAKE_C_COMPILER_TARGET and CMAKE_SYSROOT are exactly what CMake turns into
# --target=/--sysroot=, and the ABI mapping is the fallback for toolchains that only set ANDROID_ABI.
set(AERIX_SHADERC_CC ${CMAKE_C_COMPILER})
set(AERIX_SHADERC_TARGET "${CMAKE_C_COMPILER_TARGET}")
if(NOT AERIX_SHADERC_TARGET AND ANDROID_ABI)
    if(ANDROID_ABI STREQUAL "arm64-v8a")
        set(AERIX_SHADERC_TRIPLE "aarch64-linux-android")
    elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
        set(AERIX_SHADERC_TRIPLE "armv7a-linux-androideabi")
    elseif(ANDROID_ABI STREQUAL "x86")
        set(AERIX_SHADERC_TRIPLE "i686-linux-android")
    elseif(ANDROID_ABI STREQUAL "x86_64")
        set(AERIX_SHADERC_TRIPLE "x86_64-linux-android")
    endif()
    if(AERIX_SHADERC_TRIPLE)
        if(ANDROID_PLATFORM_LEVEL)
            set(AERIX_SHADERC_TARGET "${AERIX_SHADERC_TRIPLE}${ANDROID_PLATFORM_LEVEL}")
        else()
            set(AERIX_SHADERC_TARGET "${AERIX_SHADERC_TRIPLE}21")
        endif()
    endif()
endif()
if(AERIX_SHADERC_TARGET)
    list(APPEND AERIX_SHADERC_CC "--target=${AERIX_SHADERC_TARGET}")
endif()
if(CMAKE_SYSROOT)
    list(APPEND AERIX_SHADERC_CC "--sysroot=${CMAKE_SYSROOT}")
endif()

# DT_NEEDED is taken from the SONAME of what the bridge links against, so the stub is built with
# the name the runtime loader will look up. See shaderc_link_stub.c.
add_custom_command(
    OUTPUT "${AERIX_SHADERC_STUB}"
    # -nostdlib: the stub is a link-time artefact that is never loaded, so it needs neither the
    # target's crt objects nor its libc - and it stays free of dependencies the device would have
    # to resolve.
    COMMAND ${AERIX_SHADERC_CC} -shared -nostdlib -fPIC -Wl,-soname,libshaderc.so
            -o "${AERIX_SHADERC_STUB}" "${CMAKE_CURRENT_SOURCE_DIR}/shaderc_link_stub.c"
    # A stub for the wrong machine is useless and the linker only says "incompatible with
    # <abi>linux" much later, so the file's ELF header is checked where it is produced.
    COMMAND ${CMAKE_COMMAND} -DSTUB=${AERIX_SHADERC_STUB} -DABI=${ANDROID_ABI}
            -DCOMMAND_LINE=${AERIX_SHADERC_CC} -P "${CMAKE_CURRENT_SOURCE_DIR}/verify_stub.cmake"
    DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/shaderc_link_stub.c"
            "${CMAKE_CURRENT_SOURCE_DIR}/verify_stub.cmake"
    COMMENT "Building the link-only libshaderc.so stub for aerix_shaderc_bridge"
    VERBATIM)
add_custom_target(aerix_shaderc_link_stub DEPENDS "${AERIX_SHADERC_STUB}")

add_library(aerix_shaderc_bridge SHARED aerix_shaderc_bridge.c)
set_target_properties(aerix_shaderc_bridge PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON)
add_dependencies(aerix_shaderc_bridge aerix_shaderc_link_stub)
# Never let --as-needed drop the dependency: reaching the real library through this handle is the
# entire point of the bridge.
target_link_options(aerix_shaderc_bridge PRIVATE "LINKER:--no-as-needed")
target_link_libraries(aerix_shaderc_bridge PRIVATE "${AERIX_SHADERC_STUB}")
