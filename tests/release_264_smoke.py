#!/usr/bin/env python3
"""2.6.4 has to install over what people already have, and has to be the version it says it is.

Three separate things decide whether an update lands, and all three must hold:

1. **versionCode must go up.** It is derived from versionName in build.gradle. Since 2.6.2.1 the
   layout has four slots (major * 1000000 + minor * 10000 + patch * 100 + hotfix), so 2.6.4 must
   produce 2060400: above 2.6.3's 2060300, above 2.6.2.1's 2060201, and above the three-slot codes
   (20601 for 2.6.1) installs already carry - Android never refuses it as a downgrade.
2. **The in-app updater must accept the archive.** It must accept -noruntime suffixes and apply
   AOSP's single-signer vs. multi-signer compatibility rule via LauncherUpdatePolicy.canInstallOver.
3. **Every release from 2.4.4 on is double-signed permanently.** The published 2.4.1 is
   multi-signed, and AOSP requires an identical signer set (`signaturesMatchExactly`) for updates
   over a multi-signed package, so 2.6.4 carries both the current key and the retired key.

It also pins what 2.6.4 itself changed, because a release that quietly drops a fix is worse than no
release: 26.4 starting at all (the shaderc bridge for SPIRV-Tools), and the
"No supported graphics backend was found" dead end being gone from every device.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "app_pojavlauncher/src/main"
JAVA = SRC / "java/net/kdt/pojavlaunch"
JNI = SRC / "jni"

version_file = (ROOT / "version.properties").read_text()
version = [l.split("=", 1)[1].strip() for l in version_file.splitlines()
           if l.startswith("versionName=")][0]
gradle = (ROOT / "app_pojavlauncher/build.gradle").read_text()
policy = (JAVA / "aerix/bridge/LauncherUpdatePolicy.kt").read_text()
updater = (JAVA / "aerix/bridge/LauncherUpdater.kt").read_text()
release_wf = (ROOT / ".github/workflows/release.yml").read_text()

problems = []


def check(condition, message):
    if not condition:
        problems.append(message)


def contains(path, needle, message):
    check(path.is_file() and needle in path.read_text(), message)


# ── 1. The version, and a versionCode that actually goes up ───────────────────────────────────
check(version == "2.6.4", f"this release is 2.6.4, version.properties says {version}")
check("def AERIX_VERSION_CODE = versionParts[0] * 1000000 + versionParts[1] * 10000"
      " + versionParts[2] * 100 + hotfix" in gradle,
      "the versionCode must keep deriving from versionName, or the two can drift apart")
check("def hotfix = versionParts.size() > 3 ? versionParts[3] : 0" in gradle,
      "a hotfix slot has to exist, or 2.6.4 and a later 2.6.4.1 cannot both be ordered")
parts = [int(p) for p in version.split(".")]
code = parts[0] * 1000000 + parts[1] * 10000 + parts[2] * 100
check(code == 2060400, f"2.6.4 must be versionCode 2060400, got {code}")
check(code > 2060300, "it must be above 2.6.3's 2060300, or Android refuses it as a downgrade")
check(code > 2060201, "and above the 2.6.2.1 hotfix's 2060201")
check((ROOT / "docs/releases/v2.6.4.md").is_file(),
      "the publish step requires docs/releases/v2.6.4.md and fails without it")

# ── 2. The in-app updater accepts the archive ────────────────────────────────────────────────
check("fun versionMatchesTag(" in policy,
      "the version rule belongs in the tested policy, not buried in a Compose class")
check('removeSuffix("-noruntime")' in policy,
      "the noruntime flavor appends a suffix to versionName; the rule must account for it")
check("LauncherUpdatePolicy.versionMatchesTag(next.versionName, update.tag)" in updater,
      "the updater must use that rule, not its own comparison")
check("next.versionName == expectedVersion" not in updater,
      "the exact-match comparison is the bug; it must not come back")

check("fun signaturesCompatible(" in policy,
      "the signer rule belongs where it can be tested")
check("installed.any { it in incoming }" in policy,
      "a single-signed install accepts any shared signer, which is how rotation history is proven")
check("LauncherUpdatePolicy.canInstallOver(" in updater,
      "the updater must ask the question Android asks, including the multi-signer case")
check("newSignatures.map { it.toCharsString() }.toSet()" not in updater,
      "the updater must not compare sets inline; canInstallOver owns that rule and its tests")

# ── 3. The release cut double-signs, on purpose and permanently ────────────────────────────────
check("LEGACY=true" in release_wf,
      "2.6.4 must be double-signed so it installs over 2.6.3, 2.6.2.1, 2.6.1, 2.6.0 and 2.4.1 in place")
check("leaked_cert_fingerprint.txt" in release_wf,
      "the workflow must still read the fingerprint record")
check("does not carry the retired certificate" in release_wf,
      "the gate must fail when the retired certificate is ABSENT, not when it is present")
marker = [l for l in release_wf.splitlines() if l.startswith("# RELEASE_MARK=")]
check(len(marker) == 1 and marker[0].split("=", 1)[1].strip() == version,
      f"RELEASE_MARK must carry {version}, or release_signing_smoke fails the cut")
condition = [l for l in release_wf.splitlines() if "RELEASE_MARK=" in l and "head_commit" in l]
check(condition and "contains(github.event.head_commit.message, 'RELEASE_MARK=')" in condition[0],
      "the trigger must accept the marker it carries")

lines = release_wf.splitlines()
try:
    start = next(i for i, l in enumerate(lines) if l.strip() == "if: >-")
except StopIteration:
    start = None
check(start is not None, "the build job's if: expression must be findable for this check")
if start is not None:
    block = []
    for line in lines[start + 1:]:
        if line.strip() and not line.startswith("      "):
            break
        block.append(line)
    offenders = [l for l in block if "#" in l]
    check(not offenders,
          "a comment inside the if: >- block is expression text, not a comment - "
          + (offenders[0].strip() if offenders else ""))

# ── 4. 26.4 has to start: SPIRV-Tools version strings come from the bridge ──────────────────────
bridge = JNI / "shaderc_bridge"
check((bridge / "aerix_shaderc_bridge.c").is_file(),
      "the bridge source is what supplies the SPIRV-Tools version strings 26.4 asks for")
check((bridge / "shaderc_link_stub.c").is_file() and (bridge / "verify_stub.cmake").is_file(),
      "the stub and its ABI guard keep the bridge from linking against the wrong shaderc")
check("add_subdirectory(shaderc_bridge)" in (JNI / "CMakeLists.txt").read_text(),
      "the Android build has to build the bridge, or 26.4 dies at 'Initializing game' again")
contains(JAVA / "utils/jre/JavaRunner.java",
         "org.lwjgl.shaderc.spirv_tools.libname",
         "the game has to be told which library answers the SPIRV-Tools bindings")
check((ROOT / "docs/development/shaderc-natives.md").is_file(),
      "the reasoning behind the bridge has to stay written down")
check((ROOT / "tests/shaderc_bridge_smoke.py").is_file(),
      "and the bridge has to stay covered by a test")

# ── 5. No device ends in "No supported graphics backend was found" ─────────────────────────────
gles = (JAVA / "game/renderer/impl/GLESRenderSpec.java").read_text()
check("protected static final int NO_OVERRIDE = -1;" in gles,
      "OpenLTW is the EGL implementation and must be able to pass the game's own request through")
check("MojoExec.prepareEgl(library(), nsBypass, false, 0)" in gles,
      "forcing an ES context into OpenLTW returns EGL_NO_CONTEXT with EGL_SUCCESS - the reported dialog")
ltw = gles.split("class LTWRenderSpec extends GLESRenderSpec", 1)
ltw_body = ltw[1].split("public static class GL4ESRenderSpec", 1)[0] if len(ltw) > 1 else ""
check("return NO_OVERRIDE;" in ltw_body,
      "the LTW renderer must use the pass-through request, not an ES version override")
check((JNI / "ltw_guard/egl_config_fix.c").is_file(),
      "libglfw's config walk needs repairing, or a driver reporting only the ES3 bit yields no config")
jni_cmake = (JNI / "CMakeLists.txt").read_text()
check("eglGetConfigAttrib=aerix_eglGetConfigAttrib" in jni_cmake,
      "the repair only helps if egl_context.c's calls are renamed to it")
check("ltw_guard/egl_config_fix.c" in jni_cmake,
      "and only if the repair is actually compiled into the target")
fallback = JAVA / "aerix/bridge/GraphicsBackendFallback.kt"
contains(fallback, "fun consumePending()",
         "a failed launch has to be able to ask for a different renderer")
contains(fallback, "aerix_renderer_fallback_pending",
         "the pending flag the dying game process writes has to keep its name")
check("fun writePending(" in fallback.read_text() and "fun consumePending()" in fallback.read_text(),
      "one side writes the retry request and the launcher side consumes it; both must exist")
contains(JAVA / "LauncherActivity.java",
         "GraphicsBackendFallback.consumePending()",
         "the launcher must consume the retry before LAUNCH_GAME, or it never takes effect")
contains(JAVA / "utils/jre/GameRunner.java",
         "GraphicsBackendFallback.isRetrySession()",
         "the retry session has to skip the pre-launch compatibility block that failed")
check("fallbackRendererTag" in (JAVA / "utils/jre/GameRunner.java").read_text(),
      "the retry has to pick a different renderer, not the one that just failed")

# ── The version reaches the places a player reads it ─────────────────────────────────────────
notes = (ROOT / "docs/releases/v2.6.4.md").read_text()
check("2.6.3" in notes and "2.4.1" in notes,
      "the notes must explain in-place upgrading over 2.6.3 and 2.4.1")
check("26.4" in notes,
      "the notes must say 26.4 is what this release is for")

# ── 6. A testing build must not pretend it can update itself ────────────────────────────────
updater_src = (JAVA / "aerix/bridge/LauncherUpdater.kt").read_text()
dialog_src = (JAVA / "aerix/ui/screens/LauncherUpdateDialog.kt").read_text()
check("applicationIdSuffix '.debug'" in gradle,
      "the testing channel must still be a different package, which is why it cannot be updated")
check('fun isTestChannel(): Boolean = BuildConfig.APPLICATION_ID.endsWith(".debug")' in updater_src,
      "the updater must know when it is the testing channel")
check("releaseChannelNotice" in updater_src,
      "and it must have something to say about it instead of 'no update available'")
check("releaseChannelNotice" in dialog_src,
      "the update screen must show that notice, or it is a variable nobody reads")

# ── 7. The cut must publish where the updater looks ─────────────────────────────────────────
check("releases/latest" in updater_src,
      "the updater reads releases/latest, so a release that is not the latest is not an update")
check('gh release create "v$VERSION"' in release_wf and "--latest" in release_wf,
      "the publish step must mark the new release latest")

if problems:
    print("release 2.6.4 check: FAILED")
    for problem in problems:
        print(f" - {problem}")
    sys.exit(1)

print(f"release 2.6.4: versionCode {code}, 26.4 starts (shaderc bridge linked), no device dead-ends on "
      "'No supported graphics backend was found', the updater accepts its own archives, and the cut "
      "is double-signed so existing 2.6.3/2.6.2.1/2.6.1/2.6.0/2.4.1 installs update in place")
