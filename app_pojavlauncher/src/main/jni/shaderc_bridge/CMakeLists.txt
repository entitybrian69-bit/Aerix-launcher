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

# DT_NEEDED is taken from the SONAME of what the bridge links against, so the stub is built with
# the name the runtime loader will look up. See shaderc_link_stub.c.
add_custom_command(
    OUTPUT "${AERIX_SHADERC_STUB}"
    COMMAND ${CMAKE_C_COMPILER} -shared -fPIC -Wl,-soname,libshaderc.so
            -o "${AERIX_SHADERC_STUB}" "${CMAKE_CURRENT_SOURCE_DIR}/shaderc_link_stub.c"
    DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/shaderc_link_stub.c"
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
