#!/usr/bin/env python3
"""Pins the fix for Minecraft 26.4's "Initializing game" crash on Android.

The crash is a class-initialisation failure, not a graphics one:

    java.lang.NullPointerException: A required function is missing: spvSoftwareVersionString
        at org.lwjgl.util.shaderc.SPV$Functions.<clinit>(SPV.java:33)
        at org.lwjgl.util.shaderc.SPV.spvContextCreate(SPV.java:447)
        at com.mojang.renderpearl.frontend.shaders.PipelineValidator.validateSPIRV(...)

LWJGL 3.4.3's SPV class resolves all 55 SPIRV-Tools entry points in one initializer, and the
shaderc this build ships (libs/shaderc.aar -> libshaderc.so, four ABIs) exports 53 of them: no
version strings, no reducer, no fuzzer. The first lookup throws, so every 26.4 launch dies while
the game is still initializing - on any device, whatever the renderer.

jni/shaderc_bridge/aerix_shaderc_bridge.c defines those 15 and is linked against libshaderc.so, so
a dlsym() on the bridge's handle falls through to the real library for the other 40. This test:

  1. rebuilds the exact build the CMake does (link-only libshaderc.so stub with the SONAME the
     runtime loader needs, then the bridge linked against it), against a fake libshaderc.so that
     stands in for the real one, and runs a dlsym() harness over all 17 names - so the fall-through
     that makes a 15-symbol shim sufficient is actually observed, not assumed;
  2. reads libs/shaderc.aar and checks, per ABI, that the vendored libshaderc.so is missing exactly
     the 15 symbols the bridge defines and no others - if the AAR is ever replaced by a build with
     a different API surface, this fails instead of the game;
  3. checks the wiring: the property JavaRunner sets, the CMake target that ships the bridge.

Run: python3 tests/shaderc_bridge_smoke.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BRIDGE_C = ROOT / "app_pojavlauncher/src/main/jni/shaderc_bridge/aerix_shaderc_bridge.c"
HARNESS = ROOT / "tests/shaderc_bridge_test.c"
AAR = ROOT / "app_pojavlauncher/libs/shaderc.aar"

# The 55 entry points org.lwjgl.util.shaderc.SPV resolves at class initialisation (LWJGL 3.4.3).
SPV_ENTRY_POINTS = [
    "spvSoftwareVersionString", "spvSoftwareVersionDetailsString", "spvTargetEnvDescription", "spvParseTargetEnv",
    "spvParseVulkanEnv", "spvContextCreate", "spvContextDestroy", "spvValidatorOptionsCreate",
    "spvValidatorOptionsDestroy", "spvValidatorOptionsSetUniversalLimit", "spvValidatorOptionsSetRelaxStoreStruct", "spvValidatorOptionsSetRelaxLogicalPointer",
    "spvValidatorOptionsSetBeforeHlslLegalization", "spvValidatorOptionsSetRelaxBlockLayout", "spvValidatorOptionsSetUniformBufferStandardLayout", "spvValidatorOptionsSetScalarBlockLayout",
    "spvValidatorOptionsSetWorkgroupScalarBlockLayout", "spvValidatorOptionsSetSkipBlockLayout", "spvValidatorOptionsSetAllowLocalSizeId", "spvValidatorOptionsSetAllowOffsetTextureOperand",
    "spvValidatorOptionsSetAllowVulkan32BitBitwise", "spvValidatorOptionsSetFriendlyNames", "spvOptimizerOptionsCreate", "spvOptimizerOptionsDestroy",
    "spvOptimizerOptionsSetRunValidator", "spvOptimizerOptionsSetValidatorOptions", "spvOptimizerOptionsSetMaxIdBound", "spvOptimizerOptionsSetPreserveBindings",
    "spvOptimizerOptionsSetPreserveSpecConstants", "spvReducerOptionsCreate", "spvReducerOptionsDestroy", "spvReducerOptionsSetStepLimit",
    "spvReducerOptionsSetFailOnValidationError", "spvReducerOptionsSetTargetFunction", "spvFuzzerOptionsCreate", "spvFuzzerOptionsDestroy",
    "spvFuzzerOptionsEnableReplayValidation", "spvFuzzerOptionsSetRandomSeed", "spvFuzzerOptionsSetReplayRange", "spvFuzzerOptionsSetShrinkerStepLimit",
    "spvFuzzerOptionsEnableFuzzerPassValidation", "spvFuzzerOptionsEnableAllPasses", "spvTextToBinary", "spvTextToBinaryWithOptions",
    "spvTextDestroy", "spvBinaryToText", "spvBinaryDestroy", "spvValidate",
    "spvValidateWithOptions", "spvValidateBinary", "spvDiagnosticCreate", "spvDiagnosticDestroy",
    "spvDiagnosticPrint", "spvOpcodeString", "spvBinaryParse",
]

# What the bridge has to add: everything the AAR's libshaderc.so does not export.
BRIDGE_SYMBOLS = [name for name in SPV_ENTRY_POINTS if name in (
    "spvSoftwareVersionString", "spvSoftwareVersionDetailsString",
    "spvReducerOptionsCreate", "spvReducerOptionsDestroy", "spvReducerOptionsSetStepLimit",
    "spvReducerOptionsSetFailOnValidationError", "spvReducerOptionsSetTargetFunction",
    "spvFuzzerOptionsCreate", "spvFuzzerOptionsDestroy", "spvFuzzerOptionsEnableReplayValidation",
    "spvFuzzerOptionsSetRandomSeed", "spvFuzzerOptionsSetReplayRange",
    "spvFuzzerOptionsSetShrinkerStepLimit", "spvFuzzerOptionsEnableFuzzerPassValidation",
    "spvFuzzerOptionsEnableAllPasses",
)]

failures = []


def check(condition: bool, message: str) -> None:
    if not condition:
        failures.append(message)


def read(path: Path) -> str:
    return path.read_text()


# ---- 1. the build the CMake does, against a stand-in for the real library ---------------------
source = read(BRIDGE_C)
for symbol in BRIDGE_SYMBOLS:
    check(re.search(r"\b" + symbol + r"\s*\(", source) is not None,
          f"aerix_shaderc_bridge.c must define {symbol}")

check("extern void spvContextCreate(void);" in source,
      "the bridge must reference a real libshaderc.so symbol, or the linker drops the DT_NEEDED")
check("LINKER:--no-as-needed" in read(ROOT / "app_pojavlauncher/src/main/jni/shaderc_bridge/CMakeLists.txt"),
      "the CMake must keep the dependency, not let --as-needed drop it")

gcc = shutil.which("gcc") or shutil.which("cc")
nm = shutil.which("nm")
if gcc is None or nm is None:
    print("gcc/nm not available; skipped the bridge harness and the AAR symbol diff")
else:
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        fake = tmp / "fake"
        fake.mkdir()

        # A stand-in for libshaderc.so: the shared API the bridge must inherit, and nothing else.
        (fake / "fake_shaderc.c").write_text(
            "void* spvContextCreate(int env) { (void) env; return 0; }\n"
            "const char* spvTargetEnvDescription(int env) { (void) env; return \"fake\"; }\n")
        subprocess.run([gcc, "-shared", "-fPIC", "-Wl,-soname,libshaderc.so",
                        str(fake / "fake_shaderc.c"), "-o", str(fake / "libshaderc.so")], check=True)

        # The link-only stub CMake generates, with the SONAME the runtime loader resolves.
        (tmp / "stub.c").write_text("void spvContextCreate(void) {}\n")
        subprocess.run([gcc, "-shared", "-fPIC", "-Wl,-soname,libshaderc.so",
                        str(tmp / "stub.c"), "-o", str(tmp / "stub_libshaderc.so")], check=True)

        bridge = tmp / "libaerix_shaderc_bridge.so"
        build = subprocess.run(
            [gcc, "-std=c11", "-Wall", "-Wextra", "-Werror", "-shared", "-fPIC", "-Wl,--no-as-needed",
             str(BRIDGE_C), str(tmp / "stub_libshaderc.so"), "-o", str(bridge)],
            capture_output=True, text=True)
        check(build.returncode == 0, f"the bridge must compile and link: {build.stderr}")
        if build.returncode == 0:
            needed = subprocess.run([nm, "-D", "--defined-only", "--format=posix", str(bridge)],
                                    capture_output=True, text=True).stdout
            defined = {line.split()[0] for line in needed.splitlines() if line.strip()}
            for symbol in BRIDGE_SYMBOLS:
                check(symbol in defined, f"the built bridge must export {symbol}")
            for symbol in ("spvContextCreate", "spvTargetEnvDescription"):
                check(symbol not in defined,
                      f"the bridge must not define {symbol} - it has to come from libshaderc.so")

            # The DT_NEEDED name is what the Android loader looks up in the native library dir.
            readelf = shutil.which("readelf")
            if readelf is not None:
                dyn = subprocess.run([readelf, "-d", str(bridge)], capture_output=True, text=True).stdout
                check(re.search(r"\(NEEDED\).*\[libshaderc\.so\]", dyn) is not None,
                      "the bridge must record a DT_NEEDED of libshaderc.so, or dlsym() cannot fall "
                      "through to the real library")

            harness = tmp / "shaderc_bridge_test"
            build = subprocess.run([gcc, "-std=c11", "-Wall", "-Wextra", "-Werror",
                                    str(HARNESS), "-o", str(harness), "-ldl"],
                                   capture_output=True, text=True)
            check(build.returncode == 0, f"the harness must compile: {build.stderr}")
            if build.returncode == 0:
                run = subprocess.run([str(harness), str(bridge)], capture_output=True, text=True,
                                     env={"LD_LIBRARY_PATH": str(fake)})
                check(run.returncode == 0 and "ALL PASSED" in run.stdout,
                      f"the bridge must expose all 17 symbols through one handle: {run.stdout}{run.stderr}")

    # ---- 2. the vendored library must be missing exactly what the bridge adds -------------------
    check(AAR.is_file(), "libs/shaderc.aar must exist")
    if AAR.is_file():
        with zipfile.ZipFile(AAR) as archive:
            for abi in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64"):
                member = f"jni/{abi}/libshaderc.so"
                check(member in archive.namelist(), f"shaderc.aar must carry {member}")
                if member not in archive.namelist():
                    continue
                with tempfile.TemporaryDirectory() as tmp:
                    lib = Path(archive.extract(member, tmp))
                    exported = subprocess.run([nm, "-D", "--defined-only", "--format=posix", str(lib)],
                                              capture_output=True, text=True).stdout
                    have = {line.split()[0] for line in exported.splitlines() if line.strip()}
                    missing = [name for name in SPV_ENTRY_POINTS if name not in have]
                    check(sorted(missing) == sorted(BRIDGE_SYMBOLS),
                          f"{abi}: the shipped libshaderc.so must be missing exactly the bridge's "
                          f"symbols; missing {sorted(set(missing) - set(BRIDGE_SYMBOLS))}, "
                          f"unexpectedly present {sorted(set(BRIDGE_SYMBOLS) - set(missing))}")

# ---- 3. wiring --------------------------------------------------------------------------------
runner = read(ROOT / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/utils/jre/JavaRunner.java")
check("org.lwjgl.shaderc.spirv_tools.libname" in runner,
      "JavaRunner must point the SPIRV-Tools bindings at the bridge")
check("libaerix_shaderc_bridge.so" in runner, "JavaRunner must look for the bridge by name")
check(re.search(r"shadercBridge\.isFile\(\)\s*\)\s*\{", runner) is not None,
      "the property must only be set when the bridge is packaged - a stale property on a build "
      "without it would break shaderc entirely")
check("org.lwjgl.shaderc.libname" not in runner,
      "shaderc_* must keep loading the real libshaderc.so, not the bridge")

root_cmake = read(ROOT / "app_pojavlauncher/src/main/jni/CMakeLists.txt")
check("add_subdirectory(shaderc_bridge)" in root_cmake,
      "the root CMakeLists must pull in the shaderc bridge")

cmake = read(ROOT / "app_pojavlauncher/src/main/jni/shaderc_bridge/CMakeLists.txt")
for needle in ("add_library(aerix_shaderc_bridge SHARED aerix_shaderc_bridge.c)",
               "add_dependencies(aerix_shaderc_bridge aerix_shaderc_link_stub)",
               "-Wl,-soname,libshaderc.so",
               '"${AERIX_SHADERC_STUB}"',
               "project(aerix_shaderc_bridge_lib LANGUAGES C)",
               "-shared -nostdlib -fPIC",
               "verify_stub.cmake",
               '"--target=${AERIX_SHADERC_TARGET}"',
               '"--sysroot=${CMAKE_SYSROOT}"',
               "armv7a-linux-androideabi",
               "aarch64-linux-android"):
    check(needle in cmake, f"the shaderc bridge CMake must contain {needle}")
check(Path(ROOT / "app_pojavlauncher/src/main/jni/shaderc_bridge/verify_stub.cmake").is_file(),
      "the stub's machine check must exist - building it with a compiler invoked without --target "
      "is how the first attempt produced a host x86-64 file and failed as 'incompatible with "
      "aarch64linux'")
check("add_library(aerix_shaderc_link_stub" not in cmake,
      "the stub must stay a custom command: CMake targets are packaged into the APK, and a "
      "packaged libshaderc.so would collide with the one from the AAR")
check("project(" in cmake,
      "the bridge must live in its own CMake project - the root CMakeLists never enables a "
      "language, so ${CMAKE_C_COMPILER} is empty there and the stub command runs as '-shared ...'")
check(Path(ROOT / "app_pojavlauncher/src/main/jni/shaderc_bridge/shaderc_link_stub.c").is_file(),
      "the link-only stub source must exist")

workflow = read(ROOT / ".github/workflows/aerix-debug.yml")
check("libaerix_shaderc_bridge.so" in workflow,
      "the nightly must verify that the bridge is packaged in the APK for every ABI")
check("python3 tests/shaderc_bridge_smoke.py" in workflow,
      "this test must run in the nightly")

if failures:
    print("FAIL shaderc_bridge_smoke:")
    for failure in failures:
        print(" - " + failure)
    sys.exit(1)

print("OK shaderc_bridge_smoke: the bridge exports the 15 SPIRV-Tools entry points the shipped "
      "libshaderc.so lacks and inherits the rest through its DT_NEEDED, so LWJGL's SPV class can "
      "initialise on 26.4")
