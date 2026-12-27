# Graphics backend startup failures

Minecraft 26.x and newer create their graphics backend itself, after the launcher has handed the
game a window and a GL/Vulkan context. When that fails the game shows its own dialog:

```
No supported graphics backend was found.
- Tried OpenGL: Failed to create OpenGL context: Could not create EGL context
  (call to eglCreateContext failed, reporting an error of EGL_SUCCESS)
- Tried Vulkan: Device missing capabilities
```

Aerix cannot delete that dialog - it is the game's - but every cause the launcher owns is now
removed, and the remaining hardware cases get one automatic retry on a renderer that can open a
window on that device instead of a dead launch.

## What the launcher now does

### 1. OpenLTW receives the game's own context request

`MojoExec.prepareEgl` was called with `useGles=true, glesVersion=3` for OpenLTW, which forced an
OpenGL ES context into the provider. OpenLTW is not a translator sitting above an ES context: it is
the EGL implementation itself, and it parses the attribute list the game passes. It accepts only a
desktop GL 3.0+ forward-compatible or 3.2+ core request, so an ES request makes `eglCreateContext`
return `EGL_NO_CONTEXT` *without setting an EGL error* - which is exactly the
`reporting an error of EGL_SUCCESS` in the dialog above. Minecraft's Vulkan probe then fails on the
same device's driver, the dialog appears, and no version starts.

`GLESRenderSpec` now has `NO_OVERRIDE = -1`: a renderer that **is** the EGL implementation returns it
from `glesVersion()` and is prepared with `MojoExec.prepareEgl(library(), nsBypass, false, 0)`, the
same call upstream MojoLauncher makes. `LTWRenderSpec` uses it. Every translator that really does
render into an ES context (GL4ES, Emesis, Proton) keeps asking for its ES major version.

### 2. The GLFW EGL config walk is repaired

`libglfw`'s `egl_context.c` asks each `EGLConfig` for `EGL_RENDERABLE_TYPE` into an uninitialized
`int` and accepts the config only if `EGL_OPENGL_ES2_BIT` is set. Drivers that report **only**
`EGL_OPENGL_ES3_BIT_KHR` on an ES3-capable config, and drivers that fail the query while leaving the
variable untouched, make every config look non-ES2: GLFW then reports
`GLFW error 65542: EGL: Failed to find support for OpenGL ES 2 or later` and the game never gets a
window.

`jni/ltw_guard/egl_config_fix.c` exports `aerix_eglGetConfigAttrib`, and
`jni/CMakeLists.txt` renames `eglGetConfigAttrib` to it for `egl_context.c` only, so `libglfw` links
against the repair while the rest of the process still sees the real symbol. The repair zeroes the
out-parameter before the real call and ORs `EGL_OPENGL_ES2_BIT` in when the driver reported
`EGL_OPENGL_ES3_BIT_KHR`. On a healthy driver both steps are no-ops; desktop-GL configs are never
given an ES bit.

### 3. One automatic retry on a renderer that opens a window

`net.kdt.pojavlaunch.aerix.bridge.GraphicsBackendFallback` runs at the end of a game process
(`GameRunner`, the exit path every normal game exit already takes):

* it reads the last 512 KiB of `latestlog.txt` and looks for a startup failure - `No supported
  graphics backend was found`, `reporting an error of EGL_SUCCESS`, `Could not create EGL context`,
  `GLFW error 65542`, RenderPearl's `Failed to create backend OpenGL`, `Failed to create window`;
* it requires the tail to **not** contain `Sound engine started`. A session that reached the menu
  opened its window, so whatever happened later is not this dialog and must not relaunch the game;
* it only arms the retry for an *automatic* renderer (`RendererDefaults.appliesToAutoSelection`) that
  has a replacement in this build - `LTW`, `Emesis`, `GL4ES`. A renderer the player pinned is never
  overridden by a heuristic;
* it never arms a second retry: `isRetrySession()` is true for the whole retry process, so a device
  that cannot start the version on any renderer ends the way it did before, with the game's own
  dialog, instead of relaunching forever.

The launcher process consumes the flag in `LauncherActivity`, **before** the relaunch asks for
`LAUNCH_GAME`: it switches the automatic renderer to Emesis (desktop GL 3.2 core, so Sodium keeps
working) or GL4ES, whichever this build carries and is not the renderer that failed, persists it
globally **and pins it on the instance that just failed**. The pin matters: the version rule replaces
an automatic renderer at every launch, so without it the next launch would return to OpenLTW and show
the same dialog again. The instance editor's "Follow Global" puts the version rule back under the
player's control. A toast tells the player what changed.

`GameRunner` reads the retry marker at launch start and gates both pre-launch compatibility blocks
(`RendererDefaults` and the older Sodium/compat-context switches) on it for that session, because they
would otherwise select the renderer that just failed.

## Tests

`tests/graphics_backend_smoke.py`:

* compiles and runs `tests/egl_config_fix_test.c` against a fake EGL driver (`-rdynamic`, so the
  repair resolves the harness's `eglGetConfigAttrib` through `RTLD_DEFAULT`) and checks the four
  behaviours: failed query zeroed, ES3-only gains ES2, ES2+ES3 untouched, desktop untouched;
* checks the CMake rename and the OpenLTW / translator split in `GLESRenderSpec.java`;
* checks the retry wiring: signatures, the menu guard, Emesis before GL4ES, the instance pin, both
  `fallbackRetry` gates, the one-shot marker, and the restart-then-kill helper order.

It runs in the Aerix Nightly test step.

26.4 adds a second, unrelated startup failure above the graphics layer - LWJGL's SPIRV-Tools
bindings for pipeline validation; see [shaderc-natives.md](shaderc-natives.md).
