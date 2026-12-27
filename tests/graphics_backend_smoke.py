#!/usr/bin/env python3
"""A version must open a window on the renderer the launcher gives it.

The dialog this pins against is Minecraft's own:

    No supported graphics backend was found.
    - Tried OpenGL: Failed to create OpenGL context: Could not create EGL context
      (call to eglCreateContext failed, reporting an error of EGL_SUCCESS)
    - Tried Vulkan: Device missing capabilities

Both halves of the launcher's answer are checked here:

  1. OpenLTW is an EGL *provider*, not a wrapper above an ES context. It parses the attribute
     list itself and only accepts desktop GL 3.0+ forward-compatible / 3.2+ core requests;
     handed an ES request it returns EGL_NO_CONTEXT without setting an EGL error - which is
     exactly the "EGL_SUCCESS" the dialog quotes. GLESRenderSpec must therefore pass the game's
     own request through for it (NO_OVERRIDE / useGles=false) while every ES-context translator
     (GL4ES, Emesis, Proton) keeps asking for its ES major version.

  2. The GLFW config-walk repair: egl_config_fix.c is compiled into libglfw with
     eglGetConfigAttrib renamed to it inside egl_context.c, it zeroes the out-parameter before
     the real call (a failed query otherwise reads stack garbage), and it restores the ES2 bit
     when the driver reported only the ES3 bit.

  3. One automatic retry: a launch whose log ends in one of the failure signatures and that
     never reached the menu arms a pending flag from the :game process; the launcher consumes
     it before the relaunch, moves to Emesis (or GL4ES), pins that renderer on the instance so
     the version rule cannot put the failed one back, and marks the retry session so GameRunner
     keeps the choice for that launch instead of re-selecting the renderer that just failed.

Run: python3 tests/graphics_backend_smoke.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
failures = []


def read(rel: str) -> str:
    return (ROOT / rel).read_text()


def check(condition: bool, message: str) -> None:
    if not condition:
        failures.append(message)


# ---- 1. the native config repair --------------------------------------------------
fix = read("app_pojavlauncher/src/main/jni/ltw_guard/egl_config_fix.c")
for needle in ("aerix_eglGetConfigAttrib", "EGL_OPENGL_ES2_BIT", "EGL_OPENGL_ES3_BIT_KHR",
               "*value = 0", "RTLD_DEFAULT", "eglGetConfigAttrib", "EGL_RENDERABLE_TYPE"):
    check(needle in fix, f"egl_config_fix.c must contain {needle!r}")
check("*value |= EGL_OPENGL_ES2_BIT" in fix,
      "the repair must OR the ES2 bit in when only the ES3 bit was reported")

cmake = read("app_pojavlauncher/src/main/jni/CMakeLists.txt")
check('"eglGetConfigAttrib=aerix_eglGetConfigAttrib"' in cmake,
      "CMake must rename eglGetConfigAttrib inside egl_context.c to the repair")
check("ltw_guard/egl_config_fix.c" in cmake,
      "egl_config_fix.c must be compiled into libglfw")
check(re.search(r'set_property\(SOURCE "[^"]*egl_context\.c"[\s\S]*?'
                r'"eglGetConfigAttrib=aerix_eglGetConfigAttrib"\)', cmake) is not None,
      "the rename must live on the egl_context.c property block")

# The repair's behaviour, against a fake driver: zeroed failures, ES2 restored on ES3-only
# configs, everything else untouched. Skipped only where there is no host compiler.
gcc = shutil.which("gcc") or shutil.which("cc")
if gcc is None:
    print("gcc not available; skipped the egl_config_fix.c harness")
else:
    with tempfile.TemporaryDirectory() as tmp:
        stub = Path(tmp) / "EGL"
        stub.mkdir()
        (stub / "egl.h").write_text(
            "#ifndef STUB_EGL_H\n#define STUB_EGL_H\n"
            "typedef void* EGLDisplay; typedef void* EGLConfig; typedef unsigned int EGLBoolean;\n"
            "typedef int EGLint; typedef unsigned int EGLenum;\n"
            "#define EGL_FALSE 0\n#define EGL_TRUE 1\n"
            "#define EGL_RENDERABLE_TYPE 0x3040\n#define EGL_OPENGL_ES2_BIT 0x0004\n"
            "#define EGL_OPENGL_ES3_BIT 0x0040\n#define EGL_RED_SIZE 0x3024\n"
            "#endif\n")
        exe = Path(tmp) / "egl_config_fix_test"
        build = subprocess.run(
            [gcc, "-std=c11", "-Wall", "-Wextra", "-Werror", f"-I{tmp}", "-rdynamic",
             str(ROOT / "tests/egl_config_fix_test.c"),
             str(ROOT / "app_pojavlauncher/src/main/jni/ltw_guard/egl_config_fix.c"),
             "-ldl", "-lpthread", "-o", str(exe)],
            capture_output=True, text=True)
        check(build.returncode == 0, f"the egl_config_fix harness must compile: {build.stderr}")
        if build.returncode == 0:
            run = subprocess.run([str(exe)], capture_output=True, text=True)
            check(run.returncode == 0 and "ALL PASSED" in run.stdout,
                  f"the egl_config_fix harness must pass: {run.stdout}{run.stderr}")

# ---- 2. OpenLTW gets the game's own (desktop) context request ----------------------
gles = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/game/renderer/impl/GLESRenderSpec.java")
check("protected static final int NO_OVERRIDE = -1;" in gles,
      "GLESRenderSpec must define NO_OVERRIDE for renderers that are the EGL implementation")
check("return MojoExec.prepareEgl(library(), nsBypass, false, 0);" in gles,
      "a NO_OVERRIDE renderer must be prepared without forcing an ES context")
check(re.search(r"class LTWRenderSpec[\s\S]*?protected int glesVersion\(\)\s*\{\s*return NO_OVERRIDE;", gles)
      is not None,
      "OpenLTW must receive the game's desktop context request (NO_OVERRIDE), or eglCreateContext "
      "fails with EGL_SUCCESS and the game shows 'No supported graphics backend was found'")
for needle in ("return MojoExec.prepareEgl(library(), nsBypass, true, version);",
               "return 2;",):
    check(needle in gles, f"GLESRenderSpec must keep the ES path for translators: {needle!r}")

emesis = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/game/renderer/impl/EmesisRenderSpec.java")
check("MojoExec.prepareEgl(path, false, true, GLES_MAJOR)" in emesis,
      "Emesis translates from a real ES context and must keep asking for one")
proton = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/game/renderer/impl/ProtonRenderSpec.java")
check('MojoExec.prepareEgl("libEGL.so", false, true, GLES_MAJOR)' in proton,
      "Proton translates from a real ES context and must keep asking for one")

# ---- 3. the one-shot retry ---------------------------------------------------------
fallback = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/aerix/bridge/GraphicsBackendFallback.kt")
for needle in ('"No supported graphics backend was found"',
               '"reporting an error of EGL_SUCCESS"',
               '"Could not create EGL context"',
               '"GLFW error 65542: EGL: Failed to find support for OpenGL"',
               '"Failed to create backend OpenGL"',
               "GAME_REACHED_MENU",
               "fun latestLogFailedToOpenWindow",
               "fun fallbackRendererTag",
               "fun writePending",
               "fun consumePending",
               "fun consumeActiveAtLaunch",
               "fun isRetrySession",
               "ACTIVE_NAME", "PENDING_NAME"):
    check(needle in fallback, f"GraphicsBackendFallback must contain {needle!r}")
check("Sound engine started" in fallback,
      "a session that reached the menu must not be treated as a window failure")
check(fallback.index("Renderers.EMESIS_RENDERER") < fallback.index("Renderers.GL4ES_RENDERER"),
      "Emesis (desktop GL 3.2 core, Sodium-compatible) must be tried before GL4ES")
check("it != failedTag" in fallback,
      "the retry must never pick the renderer that just failed")
check('putString("renderer", target)' in fallback,
      "the fallback must persist the chosen renderer as the global preference")
check("instance.renderer = target" in fallback,
      "the instance that failed must be pinned to the retry renderer - the version rule would "
      "otherwise put the failed one back on the next launch")

runner = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/utils/jre/GameRunner.java")
check("boolean fallbackRetry = GraphicsBackendFallback.consumeActiveAtLaunch();" in runner,
      "GameRunner must read the retry marker at launch start")
check(runner.count("!fallbackRetry") >= 2,
      f"both auto-selection blocks must be gated on fallbackRetry, found {runner.count('!fallbackRetry')}")
check(runner.index("boolean fallbackRetry") < runner.index("RendererDefaults.appliesToAutoSelection"),
      "the retry marker must be read before the version-default selection runs")
check(runner.index("boolean fallbackRetry") < runner.index("isCompatContext(versionInfo) && !hasAngelica"),
      "the retry marker must be read before the compat/Sodium upgrade switches run")
check("GraphicsBackendFallback.isRetrySession()" in runner,
      "a failed retry must not arm a second retry")
check("GraphicsBackendFallback.writePending(failedRenderer.tag())" in runner,
      "the :game process must write the pending flag with the renderer that failed")
check("RendererDefaults.appliesToAutoSelection(failedRenderer)" in runner,
      "only an automatic renderer may be replaced by the retry")
check("Tools.restartLauncherActivityAndLaunchThenExit(activity, null);" in runner,
      "the retry must relaunch the game through the shared grace helper")
exit_block = runner[runner.index("RenderSpec failedRenderer = activeRenderer;"):
                    runner.index("Tools.restartLauncherActivityThenExit(activity);")]
check("latestLogFailedToOpenWindow()" in exit_block,
      "the retry must be decided from the launch log")
check("return;" in exit_block,
      "the retry path must return before the plain restart is reached")

tools = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/Tools.java")
helper_at = tools.index("public static void restartLauncherActivityAndLaunchThenExit")
body = tools[helper_at:helper_at + 400]
check("restartLauncherActivityAndLaunch(context, accountKey);" in body,
      "the helper must restart with the relaunch request")
restart_at = body.index("restartLauncherActivityAndLaunch(context, accountKey);")
delayed_at = body.index("MAIN_HANDLER.postDelayed(Tools::fullyExit, RELAUNCH_GRACE_MS);")
check(restart_at < delayed_at, "the helper must restart before scheduling the kill")
check("Tools.fullyExit();" not in body, "the helper must schedule fullyExit, never call it directly")

activity = read("app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/LauncherActivity.java")
check("GraphicsBackendFallback.consumePending()" in activity,
      "the launcher must consume the pending fallback before relaunching")
consume_at = activity.index("GraphicsBackendFallback.consumePending()")
launch_at = activity.index("ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)")
check(consume_at < launch_at,
      "the flag must be consumed before the relaunch asks for LAUNCH_GAME, or the game starts "
      "on the renderer that just failed")
check("aerix_renderer_fallback_toast" in activity, "the player must be told what changed")

strings = read("app_pojavlauncher/src/main/res/values/aerix_strings.xml")
check('name="aerix_renderer_fallback_toast"' in strings, "the fallback toast string must exist")

if failures:
    print("FAIL graphics_backend_smoke:")
    for failure in failures:
        print(" - " + failure)
    sys.exit(1)

print("OK graphics_backend_smoke: OpenLTW gets the game's desktop context request, the GLFW EGL "
      "config walk is repaired and behaviour-tested, and one automatic retry moves an unopenable "
      "launch onto the bundled compatibility renderer")
