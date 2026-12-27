
cmake_minimum_required(VERSION 3.22.1)

# ------ MojoExec ------

add_subdirectory(mojoexec)

# ------   GLFW   ------

set(GLFW_BUILD_WAYLAND  OFF CACHE BOOL "" FORCE)
set(GLFW_BUILD_X11      OFF CACHE BOOL "" FORCE)
set(GLFW_BUILD_ANDROID  ON  CACHE BOOL "" FORCE)
set(GLFW_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(GLFW_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(GLFW_INSTALL        OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS   ON  CACHE BOOL "" FORCE)

add_subdirectory(glfw)

# Shared by GLFW's game JVM and the Android FPS overlay. No renderer interposition,
# swap-interval changes, Java callback per frame, or edits to the GLFW submodule.
add_library(aerix_frame_counter SHARED fps/frame_counter.c fps/frame_counter_jni.c)
set_target_properties(aerix_frame_counter PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON)
add_library(aerix_ltw_guard SHARED ltw_guard/ltw_compat_guard.c)
set_target_properties(aerix_ltw_guard PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON)
target_link_libraries(aerix_ltw_guard PRIVATE dl log)
get_target_property(AERIX_GLFW_SOURCE_DIR glfw SOURCE_DIR)
set_property(SOURCE "${AERIX_GLFW_SOURCE_DIR}/context.c"
    DIRECTORY "${AERIX_GLFW_SOURCE_DIR}" APPEND PROPERTY
    COMPILE_DEFINITIONS "glfwSwapBuffers=aerixOriginalSwapBuffers")
# _glfwInitEGL is interposed so LTW's eglGetProcAddress wrapper can be installed, and
# eglGetConfigAttrib so ltw_guard/egl_config_fix.c can repair the config walk: drivers that
# report only the ES3 renderable bit (an ES3 config is ES2-capable by definition) or that fail
# the query and leave GLFW's out-parameter uninitialized make every config look non-ES2, which
# ends in "GLFW error 65542: EGL: Failed to find support for OpenGL ES 2 or later" and then in
# Minecraft's "No supported graphics backend was found" dialog.
set_property(SOURCE "${AERIX_GLFW_SOURCE_DIR}/egl_context.c"
    DIRECTORY "${AERIX_GLFW_SOURCE_DIR}" APPEND PROPERTY
    COMPILE_DEFINITIONS
        "_glfwInitEGL=aerixOriginalInitEGL"
        "eglGetConfigAttrib=aerix_eglGetConfigAttrib")
set_property(SOURCE "${AERIX_GLFW_SOURCE_DIR}/android_window.c"
    DIRECTORY "${AERIX_GLFW_SOURCE_DIR}" APPEND PROPERTY
    COMPILE_DEFINITIONS
        "ANativeWindow_fromSurface=aerix_ANativeWindow_fromSurface"
        "ANativeWindow_acquire=aerix_ANativeWindow_acquire"
        "ANativeWindow_release=aerix_ANativeWindow_release"
        "ANativeWindow_setBuffersGeometry=aerix_ANativeWindow_setBuffersGeometry"
        "ANativeWindow_getWidth=aerix_ANativeWindow_getWidth"
        "ANativeWindow_getHeight=aerix_ANativeWindow_getHeight"
        "pthread_cond_wait=aerix_pthread_cond_wait"
        "updateNativeWindowDimensions=aerixOriginalUpdateNativeWindowDimensions"
        "_glfwManageEglSurfaceAndroid=aerixOriginalManageEglSurfaceAndroid"
        "Java_git_artdeell_dnbootstrap_glfw_GLFW_nativeSurfaceCreated=aerixOriginalNativeSurfaceCreated"
        "Java_git_artdeell_dnbootstrap_glfw_GLFW_nativeSurfaceDestroyed=aerixOriginalNativeSurfaceDestroyed"
        "Java_git_artdeell_dnbootstrap_glfw_GLFW_nativeSurfaceUpdated=aerixOriginalNativeSurfaceUpdated")
set_property(SOURCE "${AERIX_GLFW_SOURCE_DIR}/android_window_hook.c"
    DIRECTORY "${AERIX_GLFW_SOURCE_DIR}" APPEND PROPERTY
    COMPILE_DEFINITIONS
        "_glfwDisablePrerotationAndroid=aerixOriginalDisablePrerotationAndroid")
# The upstream double-buffered input queue publishes an event's slot before writing
# the event body, while the consumer resets the slot counter right after draining -
# so a key release racing the once-per-frame drain is read back as stale data or wiped
# before the game sees it, and the key stays "held" ("I let go of W but my character
# keeps walking"). Renaming the queue primitives lets input_guard/aerix_input_queue_guard.c
# provide mutex-protected replacements, again without editing the glfw submodule.
set_property(SOURCE "${AERIX_GLFW_SOURCE_DIR}/android_input_queue.c"
    DIRECTORY "${AERIX_GLFW_SOURCE_DIR}" APPEND PROPERTY
    COMPILE_DEFINITIONS
        "_input_queue_push=aerixOriginalInputQueuePush"
        "_input_queue_dequeue=aerixOriginalInputQueueDequeue"
        "_input_queue_wait=aerixOriginalInputQueueWait"
        "_input_queue_timedwait=aerixOriginalInputQueueTimedWait"
        "_input_queue_wait_unlock=aerixOriginalInputQueueWaitUnlock")
target_sources(glfw PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/fps/glfw_frame_hook.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/fps/glfw_android_guard.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/ltw_guard/glfw_ltw_guard.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/ltw_guard/egl_config_fix.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/input_guard/aerix_input_queue_guard.c")
target_include_directories(glfw PRIVATE
    "${AERIX_GLFW_SOURCE_DIR}"
    "${CMAKE_CURRENT_SOURCE_DIR}/fps"
    "${CMAKE_CURRENT_SOURCE_DIR}/ltw_guard")
target_link_libraries(glfw PRIVATE aerix_frame_counter aerix_ltw_guard)


# ------ shaderc bridge (Minecraft 26.4 pipeline validation) ------
#
# libs/shaderc.aar ships libshaderc.so for every ABI, but it is a SPIRV-Tools *shared* build: it
# exports the 53 functions of the core API and not the two version-reporting entry points, the
# reducer or the fuzzer. LWJGL 3.4.3's org.lwjgl.util.shaderc.SPV resolves all 55 of its entry
# points in one class initializer and throws on the first one it cannot find
# ("A required function is missing: spvSoftwareVersionString"), which kills Minecraft 26.4 during
# "Initializing game" the moment RenderPearl validates its first pipeline.
#
# shaderc_bridge/aerix_shaderc_bridge.c defines the 15 that are missing and is linked against
# libshaderc.so, so a dlsym() on the bridge's handle falls through to the real library for the
# other 40. The stub below only exists to give that link a DT_NEEDED named exactly "libshaderc.so"
# (the name the loader resolves in the app's native library directory); the real file's own SONAME
# is "libshaderc_shared.so", which is not a name on disk, so it cannot be linked against directly.
# It is a custom command rather than a target on purpose: everything CMake builds here is packaged
# into the APK, and a packaged libshaderc.so would collide with the one from the AAR.
set(AERIX_SHADERC_STUB_DIR "${CMAKE_CURRENT_BINARY_DIR}/shaderc_link_stub")
set(AERIX_SHADERC_STUB "${AERIX_SHADERC_STUB_DIR}/libshaderc.so")
file(MAKE_DIRECTORY "${AERIX_SHADERC_STUB_DIR}")
file(WRITE "${AERIX_SHADERC_STUB_DIR}/shaderc_link_stub.c"
    "/* Link-only stand-in for libs/shaderc.aar's libshaderc.so. */\n"
    "void spvContextCreate(void) {}\n")
add_custom_command(
    OUTPUT "${AERIX_SHADERC_STUB}"
    COMMAND ${CMAKE_C_COMPILER} -shared -fPIC -Wl,-soname,libshaderc.so
            -o "${AERIX_SHADERC_STUB}" "${AERIX_SHADERC_STUB_DIR}/shaderc_link_stub.c"
    DEPENDS "${AERIX_SHADERC_STUB_DIR}/shaderc_link_stub.c"
    COMMENT "Building the link-only libshaderc.so stub for aerix_shaderc_bridge"
    VERBATIM)
add_custom_target(aerix_shaderc_link_stub DEPENDS "${AERIX_SHADERC_STUB}")
add_library(aerix_shaderc_bridge SHARED shaderc_bridge/aerix_shaderc_bridge.c)
set_target_properties(aerix_shaderc_bridge PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON)
add_dependencies(aerix_shaderc_bridge aerix_shaderc_link_stub)
# Never let --as-needed drop the dependency: the whole point of this library is that handle.
target_link_options(aerix_shaderc_bridge PRIVATE "LINKER:--no-as-needed")
target_link_libraries(aerix_shaderc_bridge PRIVATE "${AERIX_SHADERC_STUB}")


target_compile_options(glfw PRIVATE -Wno-nullability-completeness)

# ------   SDL   ------

set(SDL_SHARED       ON CACHE BOOL "" FORCE)
set(SDL_VIDEO        ON CACHE BOOL "" FORCE)
set(SDL_AUDIO		 ON CACHE BOOL "" FORCE)
set(SDL_STATIC       OFF CACHE BOOL "" FORCE)
set(SDL_CAMERA		 OFF CACHE BOOL "" FORCE)
set(SDL_TESTS		 OFF CACHE BOOL "" FORCE)
set(SDL_EXAMPLES	 OFF CACHE BOOL "" FORCE)
set(SDL3_MAINPROJECT OFF CACHE BOOL "" FORCE)
add_subdirectory(sdl)
target_link_libraries(SDL3-shared PRIVATE mojoexec)

# ----------------------

project("MojoLauncher")

add_library(pojavexec SHARED
        affinity.c
        jvm_hooks/emui_iterator_fix_hook.c
        jvm_hooks/java_exec_hooks.c
        jvm_hooks/lwjgl_dlopen_hook.c
        jre_launcher/jre_launcher.c
        jre_launcher/native_library_hook.c
        jre_launcher/elf_hinter.c
        jre_launcher/abort_wait.c
        utils.c
        stdio_is.c
        minibridge.c
)

target_include_directories(pojavexec PRIVATE . ltw_guard)
target_link_libraries(pojavexec PRIVATE log mojoexec aerix_ltw_guard)

add_library(pojavexec_awt SHARED
		awt/awt.c
		awt/awt_window.c
		awt/awt_util.c
		awt/awt_input.c
		awt/awt_clipboard.c
        awt/awt_mapper.c
)

target_link_libraries(pojavexec_awt PRIVATE android log)

add_library(awt_headless SHARED 
	awt_xawt/dummy.c
)

add_library(awt_xawt SHARED
        awt_xawt/xawt_fake.c
)
target_link_libraries(awt_xawt PRIVATE awt_headless)
