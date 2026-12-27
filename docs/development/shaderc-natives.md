# The shaderc / SPIRV-Tools natives (Minecraft 26.4)

Minecraft 26.4 collects shaders as SPIR-V and validates every pipeline it compiles, through LWJGL's
SPIRV-Tools bindings (`com.mojang.renderpearl.frontend.shaders.PipelineValidator.validateSPIRV` ->
`org.lwjgl.util.shaderc.SPV.spvContextCreate`). On Android that died while the game was still
starting, before any window existed:

```
Description: Initializing game
java.lang.ExceptionInInitializerError
    at org.lwjgl.util.shaderc.SPV.spvContextCreate(SPV.java:447)
    at com.mojang.renderpearl.frontend.shaders.PipelineValidator.validateSPIRV(PipelineValidator.java:38)
    ...
Caused by: java.lang.NullPointerException: A required function is missing: spvSoftwareVersionString
    at org.lwjgl.system.APIUtil.requiredFunctionMissing(APIUtil.java:149)
    at org.lwjgl.util.shaderc.SPV$Functions.<clinit>(SPV.java:33)
```

It is not a graphics problem: the log's `Graphics Backend: OpenGL`, `Graphics Vendor: Entitybrian`
and `Graphics Drivers: 3.3 EmesisRenderer-Modern` lines show the context was fine. It is a **symbol**
problem, and it happens on every device with every renderer, because `SPV$Functions` resolves all 55
of its entry points in one class initializer and throws on the first one it cannot find.

## Why the symbols are missing

`libs/shaderc.aar` ships `libshaderc.so` for all four ABIs. That build is a SPIRV-Tools *shared*
build: it exports the core API (`spvContextCreate`, `spvTextToBinary`, `spvValidate`, the optimizer,
…), but not:

* `spvSoftwareVersionString` and `spvSoftwareVersionDetailsString` (the version-reporting pair),
* the SPIR-V reducer (`spvReducerOptions*`),
* the SPIR-V fuzzer (`spvFuzzerOptions*`),

— 15 of the 55, identically on arm64-v8a, armeabi-v7a, x86 and x86_64. LWJGL's own natives are built
with all of them statically linked ("The Shaderc shared library provided by LWJGL is built with the
SPIRV Tools API exposed", `Configuration.SPIRV_TOOLS_LIBRARY_NAME`), which is why the desktop never
sees this.

## The fix

`jni/shaderc_bridge/aerix_shaderc_bridge.c` defines the 15 missing entry points and is **linked
against** `libshaderc.so`, so a `dlsym()` on the bridge's handle falls through to the real library
for the other 40: the Android linker searches a library's `DT_NEEDED` dependencies for a handle-based
lookup, which is exactly what makes a 15-symbol shim enough. `JavaRunner` points only the
SPIRV-Tools bindings at it:

```
-Dorg.lwjgl.shaderc.spirv_tools.libname=<nativeLibraryDir>/libaerix_shaderc_bridge.so
```

`Shaderc` — the shader compiler Sodium and older versions use — keeps loading the real
`libshaderc.so` directly and is untouched. The property is only set when the bridge is actually
packaged, so a build without it behaves exactly as before instead of breaking shaderc outright.

Three build details, all in `jni/shaderc_bridge/CMakeLists.txt`:

* the link needs a `DT_NEEDED` named exactly `libshaderc.so`. The AAR's file is *named*
  `libshaderc.so` but its `SONAME` is `libshaderc_shared.so`, which is not a name on disk, so it
  cannot be linked against directly. CMake generates a tiny link-only stub with
  `-Wl,-soname,libshaderc.so` instead. That stub is a `add_custom_command`, **not** a CMake target:
  every shared library CMake builds here is packaged into the APK, and a packaged `libshaderc.so`
  would collide with the AAR's.
* `-Wl,--no-as-needed` plus one real `libshaderc.so` symbol reference keeps the dependency from
  being dropped by the linker.
* the bridge is its own CMake project (`project(... LANGUAGES C)`): the launcher's top-level
  `CMakeLists.txt` never enables a language, so `${CMAKE_C_COMPILER}` is empty there and the stub
  command ran as `-shared -fPIC ...` (`/bin/sh: 1: -shared: not found`) in the first attempt;
* the stub command also has to carry the target flags (`--target=`, `--sysroot=`) that CMake adds
  to every real compile, reconstructed from `CMAKE_C_COMPILER_TARGET` / `CMAKE_SYSROOT` with an
  `ANDROID_ABI` fallback, and built with `-nostdlib` (it is a link-time artefact that is never
  loaded, so it needs neither the target's crt objects nor its libc). Without them the stub came
  out as a host x86-64 file and the bridge link failed with `libshaderc.so is incompatible with
  aarch64linux`. `verify_stub.cmake` reads the produced file's `e_machine` at build time, so a
  wrong machine is reported there instead.

The version strings report the shim rather than the vendored SPIRV-Tools version: nothing in the game
reads them, they only have to exist. The reducer and fuzzer stubs return `NULL` and change nothing,
so a hypothetical caller gets an unusable options object instead of a class-initialization crash;
Minecraft's `PipelineValidator` uses only the core validator.

## Tests

`tests/shaderc_bridge_smoke.py`:

* rebuilds what CMake builds — the `libshaderc.so` stub with the runtime SONAME, then the bridge —
  against a fake `libshaderc.so` that stands in for the real one, and runs `tests/shaderc_bridge_test.c`,
  which `dlsym()`s all 17 names through the bridge's single handle: 15 from the bridge, 2 inherited.
  That is the exact lookup pattern LWJGL uses, so the fall-through is observed, not assumed;
* opens `libs/shaderc.aar` and checks, per ABI, that the vendored `libshaderc.so` is missing exactly
  the 15 symbols the bridge defines — a replacement AAR with a different API surface fails here
  instead of in the game;
* checks the `JavaRunner` property (and that it is guarded by the file's existence and does not
  touch `org.lwjgl.shaderc.libname`) and the CMake wiring, including that the link stub stays a
  custom command.

It runs in the Aerix Nightly test step.
