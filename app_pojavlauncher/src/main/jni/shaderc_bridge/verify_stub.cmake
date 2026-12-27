# Fails the build when the link-only libshaderc.so stub was built for the wrong machine.
#
# `ld.lld` only reports this minutes later, as "ld.lld: error: <path>/libshaderc.so is incompatible
# with aarch64linux", which says nothing about why (a compiler invoked without --target produces a
# host object). Checking the ELF header where the file is produced turns that into one line naming
# the command that was used.
#
# Run as: cmake -DSTUB=<path> -DABI=<android ABI> -DCOMMAND_LINE=<compiler command> -P verify_stub.cmake

if(NOT DEFINED STUB)
    message(FATAL_ERROR "verify_stub.cmake needs -DSTUB=<path>")
endif()

# e_machine, little-endian, as two hex bytes: the first two bytes of the field at offset 18.
file(READ "${STUB}" AERIX_STUB_MACHINE OFFSET 18 LIMIT 2 HEX)

# Android ABIs and the e_machine values clang emits for them.
set(AERIX_EXPECTED_arm64-v8a "b700")
set(AERIX_EXPECTED_armeabi-v7a "2800")
set(AERIX_EXPECTED_x86 "0300")
set(AERIX_EXPECTED_x86_64 "3e00")

if(NOT DEFINED ABI OR "${ABI}" STREQUAL "")
    # Host build of this directory on its own (the test harness links the real file instead).
    message(STATUS "shaderc link stub: e_machine ${AERIX_STUB_MACHINE} (no ABI to compare with)")
    return()
endif()

set(AERIX_EXPECTED "${AERIX_EXPECTED_${ABI}}")
if("${AERIX_EXPECTED}" STREQUAL "")
    message(FATAL_ERROR "verify_stub.cmake does not know the ABI '${ABI}'")
endif()

if(NOT "${AERIX_STUB_MACHINE}" STREQUAL "${AERIX_EXPECTED}")
    message(FATAL_ERROR
        "The shaderc link stub was built for the wrong machine.\n"
        "  file:     ${STUB}\n"
        "  e_machine: ${AERIX_STUB_MACHINE} (expected ${AERIX_EXPECTED} for ${ABI})\n"
        "  command:  ${COMMAND_LINE}\n"
        "The compiler was invoked without the target flags CMake uses for this ABI. Check "
        "CMAKE_C_COMPILER_TARGET / CMAKE_SYSROOT in jni/shaderc_bridge/CMakeLists.txt.")
endif()

message(STATUS "shaderc link stub: e_machine ${AERIX_STUB_MACHINE} matches ${ABI}")
