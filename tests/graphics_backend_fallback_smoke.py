#!/usr/bin/env python3
"""A device whose graphics backend cannot open a window must come back on one that can.

Two failures put the same dialog in front of players on devices that plainly support
OpenGL ES 3: GLFW's config walk rejecting every EGLConfig ("GLFW error 65542: EGL: Failed
to find support for OpenGL ES 2 or later") and LTW's wrapped eglCreateContext returning
EGL_NO_CONTEXT without setting an error ("reporting an error of EGL_SUCCESS"). Minecraft
then shows "No supported graphics backend was found" and the launch is dead.

Contract kept by this test:

  1. egl_config_fix.c repairs the config walk at GLFW's call sites - the CMake renames
     eglGetConfigAttrib inside egl_context.c to it, it zeroes the out-parameter before the
     real call, and it ORs EGL_OPENGL_ES2_BIT in when the driver reported only the ES3 bit;
  2. the :game process recognises the failure signatures in the launch log after the JVM
     ends, and only from OpenLTW, so the retry cannot loop;
  3. the pending flag is consumed by the launcher process before the relaunch fires, the
     fallback renderer is Emesis when bundled (GL 3.2 core, Sodium-compatible) and GL4ES
     otherwise, and a per-instance OpenLTW override is dropped;
  4. the retry session is marked, GameRunner reads the marker and skips BOTH auto-selection
     blocks that would put OpenLTW back (version default, Sodium/1.21.5 upgrade) - without
     both gates the retry re-runs the failure that just happened;
  5. the restart still waits the shared grace before killing the game process.

Run: python3 tests/graphics_backend_fallback_smoke.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "app_pojavlauncher/src/main"
failures = []


def read(rel: str) -> str:
    return (ROOT / rel).read_text()


def check(condition: bool, message: str) -> None:
    if not condition:
        failures.append(message)


# ---- 1. the native config repair ----------------------------------------------
fix = read("app_pojavlauncher/src/main/jni/ltw_guard/egl_config_fix.c")
for needle in ("aerix_eglGetConfigAttrib", "EGL_OPENGL_ES2_BIT", "EGL_OPENGL_ES3_BIT_KHR",
               "*value = 0", "RTLD_DEFAULT", "eglGetConfigAttrib"):
    check(needle in fix, f"egl_config_fix.c must contain {needle!r}")
check("*value |= EGL_OPENGL_ES2_BIT" in fix,
      "the repair must OR the ES2 bit in when only the ES3 bit was reported")

cmake = read("app_pojavlauncher/src/main/jni/CMakeLists.txt")
check('"eglGetConfigAttrib=aerix_eglGetConfigAttrib"' in cmake,
      "CMake must rename eglGetConfigAttrib inside egl_context.c to the repair")
check(re.search(r'set_property\(SOURCE "[^"]*egl_context\.c"[\s\S]*?'
                r'"_glfwInitEGL=aerixOriginalInitEGL"[\s\S]*?'
                r'"eglGetConfigAttrib=aerix_eglGetConfigAttrib"\)', cmake) is not None,
      "the rename must live on the existing egl_context.c property block")
check("ltw_guard/egl_config_fix.c" in cmake,
      "egl_config_fix.c must be compiled into libglfw")

# ---- 2. detection and one-shot arming in the game process ----------------------
runner = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/utils/jre/GameRunner.java")
for needle in ("GraphicsBackendFallback.latestLogFailedToOpenWindow",
               "GraphicsBackendFallback.writePending",
               "restartLauncherActivityAndLaunchThenExit",
               "Renderers.LTW_RENDERER.equals(activeRenderer.tag())"):
    check(needle in runner, f"GameRunner must contain {needle!r}")
check("Tools.restartLauncherActivityThenExit(activity);" in runner,
      "the ordinary game exit must keep going through the shared grace helper")
# Both auto-selection blocks must be gated, or the retry flips back to OpenLTW.
check(runner.count("!fallbackRetry") >= 2,
      f"both renderer auto-selection blocks must be gated on fallbackRetry, found {runner.count('!fallbackRetry')}")
check(runner.index("boolean fallbackRetry") < runner.index("RendererDefaults.appliesToAutoSelection"),
      "the retry marker must be read before the version-default selection runs")
check(runner.index("boolean fallbackRetry") < runner.index("isCompatContext(versionInfo) && !hasAngelica"),
      "the retry marker must be read before the compat/Sodium upgrade switches run")

tools = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/Tools.java")
check("public static void restartLauncherActivityAndLaunchThenExit(Context context, String accountKey)"
      in tools, "Tools must own the restart-and-relaunch-then-exit helper")
helper_at = tools.index("public static void restartLauncherActivityAndLaunchThenExit")
body = tools[helper_at:helper_at + 400]
restart_at = body.index("restartLauncherActivityAndLaunch(context, accountKey);")
delayed_at = body.index("MAIN_HANDLER.postDelayed(Tools::fullyExit, RELAUNCH_GRACE_MS);")
check(restart_at < delayed_at, "the helper must restart before scheduling the kill")
check("Tools.fullyExit();" not in body, "the helper must schedule fullyExit, never call it directly")

# ---- 3. the launcher consumes the flag before the relaunch reads preferences ----
fallback = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/aerix/bridge/GraphicsBackendFallback.kt")
for needle in ('"GLFW error 65542: EGL: Failed to find support for OpenGL"',
               '"No supported graphics backend was found"',
               '"reporting an error of EGL_SUCCESS"',
               "fun writePending", "fun consumePending", "fun consumeActiveAtLaunch",
               "fun fallbackRendererTag", "ACTIVE_NAME", "FLAG_NAME"):
    check(needle in fallback, f"GraphicsBackendFallback must contain {needle!r}")
check("Renderers.EMESIS_RENDERER" in fallback and "Renderers.GL4ES_RENDERER" in fallback,
      "the fallback must prefer Emesis (bundled, GL 3.2 core for Sodium) and fall back to GL4ES")
check('putString("renderer", target)' in fallback,
      "the fallback must persist the chosen renderer as the global preference")
check("instance.renderer = null" in fallback,
      "a per-instance OpenLTW override must be dropped or it wins over the global choice")

activity = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/LauncherActivity.java")
consume_at = activity.index("GraphicsBackendFallback.consumePending(this)")
launch_at = activity.index("ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)")
check(consume_at < launch_at,
      "the flag must be consumed before the relaunch asks for LAUNCH_GAME, or the game starts "
      "on the renderer that just failed")
check("aerix_renderer_fallback_toast" in activity, "the player must be told what changed")

strings = read("app_pojavlauncher/src/main/res/values/aerix_strings.xml")
check('name="aerix_renderer_fallback_toast"' in strings, "the fallback toast string must exist")

# ---- 4. the retry cannot loop ---------------------------------------------------
check("consumeActiveAtLaunch" in runner, "GameRunner must read the retry marker at launch start")
check(fallback.count("ACTIVE_NAME") >= 3,
      "the active marker must be written, read and deleted - a marker that persists would "
      "disable the normal renderer rules for every later launch")

if failures:
    print("FAIL graphics_backend_fallback_smoke:")
    for failure in failures:
        print(" - " + failure)
    sys.exit(1)

print("OK graphics_backend_fallback_smoke: EGL config repair, one-shot OpenLTW retry on the "
      "bundled compatibility renderer, both auto-selection blocks gated, grace kept")
