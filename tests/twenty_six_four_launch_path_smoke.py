#!/usr/bin/env python3
"""Minecraft 26.4 launch path: the fixes that make 26.4 start instead of crash.

The reported bug: 26.4 crashes on launch. Upstream MojoLauncher's justicia-h2
release ("Added support for 26.4") fixes it with the substitutions/mojang-suffix
handling (already ported in f6b9c11f7) plus a GameRunner fallback this fork was
missing: 26.4's manifest declares no extractable natives, so
Tools.DIR_CACHE/natives/<versionId> never exists, while shouldSkipArg strips
the version JSON's own -Djava.library.path= - without an else branch the JVM
would get NO java.library.path at all and LWJGL could not load liblwjgl.so
from the launcher's native directory.

Upstream also hardened the jre_launcher ELF hinter against parsing an ELF of
the wrong class (a hard crash while preparing the runtime), made
escapeFileName strip '!' (zip-hostile names), and made the downloader fail
loudly when a file has no URL instead of submitting null.

Checks:
  1. GameRunner sets -Djava.library.path in BOTH the version-natives and the
     no-version-natives (else) branches.
  2. shouldSkipArg still strips the version JSON's java.library.path / jna /
     lwjgl-extract / netty flags so a stale JSON value cannot override them.
  3. The non-sodium LTW switch reports compat_version_not_supported while the
     Sodium/Flashback gate keeps compat_sodium_not_supported.
  4. elf_hinter refuses a wrong-class ELF before touching section offsets,
     proven by a host ASAN harness: a crafted ELF32 scanned on this ELF64
     host returns cleanly with the guard, and dies with a heap-buffer-overflow
     against the same source with the guard removed.
  5. escapeFileName strips '!'.
  6. CheckFileOnDiskTask throws instead of submitting a null URL.
  7. substitutions.json invariants behind the 26.4 support: no artifactMapping
     target is missing from libraries, every 3.4.3-mojang module maps, every
     ':natives-' classifier library entry is skip:true (a desktop ELF must
     never reach the extraction directory), and every plain 3.4.3 module
     downloads Android builds from unilwjgl3-builder.
  8. MoJsonDownloader still strips the '-mojang' suffix before resolving JNA
     AARs.
"""
import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JNI = ROOT / "app_pojavlauncher/src/main/jni"
JAVA = ROOT / "app_pojavlauncher/src/main/java/net/kdt/pojavlaunch"
ASSETS = ROOT / "app_pojavlauncher/src/main/assets"

game_runner = (JAVA / "utils/jre/GameRunner.java").read_text(encoding="utf-8")
mojson = (JAVA / "tasks/MoJsonDownloader.java").read_text(encoding="utf-8")
hinter_c = (JNI / "jre_launcher/elf_hinter.c").read_text(encoding="utf-8")
elf_defs = (JNI / "elf_defs.h").read_text(encoding="utf-8")
file_utils = (JAVA / "utils/FileUtils.java").read_text(encoding="utf-8")
check_task = (JAVA / "downloader/CheckFileOnDiskTask.java").read_text(encoding="utf-8")

# --- 1. GameRunner always contributes -Djava.library.path ------------------
assert 'File versionSpecificNativesDir = new File(Tools.DIR_CACHE, "natives/"+versionId);' in game_runner, \
    "The version-specific natives directory is still probed"
assert 'javaArgList.add("-Djava.library.path="+dirPath+":"+Tools.NATIVE_LIB_DIR);' in game_runner, \
    "The version-natives branch must keep dirPath + NATIVE_LIB_DIR"
assert 'javaArgList.add("-Djava.library.path="+Tools.NATIVE_LIB_DIR);' in game_runner, \
    "The else branch must still set -Djava.library.path to NATIVE_LIB_DIR when " \
    "natives/<versionId> does not exist (26.4 declares no extractable natives)"
else_index = game_runner.index('javaArgList.add("-Djava.library.path="+Tools.NATIVE_LIB_DIR);')
if_index = game_runner.index('javaArgList.add("-Djava.library.path="+dirPath+":"+Tools.NATIVE_LIB_DIR);')
assert else_index > if_index, "The NATIVE_LIB_DIR-only fallback must live in the else branch"
assert "26.4" in game_runner[else_index - 600:else_index], \
    "The else branch must document why 26.4 needs it"

# --- 2. shouldSkipArg still strips the JSON's own library-path flags --------
for flag in ('"-Djava.library.path="', '"-Djna.tmpdir="',
             '"-Dorg.lwjgl.system.SharedLibraryExtractPath="', '"-Dio.netty.native.workdir="'):
    assert flag in game_runner, "shouldSkipArg must keep stripping " + flag
assert "private static boolean shouldSkipArg" in game_runner
assert "if(shouldSkipArg(arg)) continue;" in game_runner, \
    "mergeMoJsonArgs must drop the stripped flags, or a JSON value would override ours"

# --- 3. The right unsupported-version string on each gate -------------------
assert 'R.string.compat_version_not_supported' in game_runner, \
    "The non-sodium LTW switch must report compat_version_not_supported"
ltw_switch = game_runner.split("// Switch renderer to LTW when running 1.21.5")[1].split("}")[0]
assert "compat_version_not_supported" in ltw_switch, \
    "The 1.21.5+/26.x LTW switch must not blame Sodium"
gate_start = game_runner.index("if(!isCompatContext(versionInfo) && isGl4es && (hasSodium(gamedir)")
gate_block = game_runner[gate_start:game_runner.index("}", gate_start)]
assert "compat_sodium_not_supported" in gate_block, \
    "The Sodium/Flashback gate must keep its own message"

# --- 4. elf_hinter wrong-class guard ---------------------------------------
assert "if(ehdr->e_ident[EI_CLASS] != P_ELFCLASS) {" in hinter_c, \
    "elf_hinter must refuse an ELF of the wrong class before reading e_shoff"
assert hinter_c.index("!= P_ELFCLASS") < hinter_c.index("ehdr->e_shoff"), \
    "The class check must run before the section-header pointer is derived"
assert "#define P_ELFCLASS ELFCLASS64" in elf_defs
assert "#define P_ELFCLASS ELFCLASS32" in elf_defs
assert "#include <log.h>" in hinter_c, "The wrong-class branch logs with LOGE"

# --- 5. escapeFileName strips '!' ------------------------------------------
class_match = re.search(r'replaceAll\("(\[.*?\])"', file_utils)
assert class_match, "escapeFileName must keep its replaceAll character class"
assert "!" in class_match.group(1), \
    "escapeFileName must also replace '!' so saved names survive zip round-trips"

# --- 6. Downloader fails loudly on a missing URL ---------------------------
assert "protected void ensureUrlAndSubmit() throws IOException" in check_task, \
    "CheckFileOnDiskTask must guard against a null download URL"
assert 'if(mMetadata.url == null) throw new VerificationException' in check_task
assert "if(!mAfterDownload) ensureUrlAndSubmit();" in check_task, \
    "performTask must go through ensureUrlAndSubmit"

# --- 7. substitutions.json invariants --------------------------------------
subs = json.loads((ASSETS / "substitutions.json").read_text(encoding="utf-8"))
libraries, mapping = subs["libraries"], subs["artifactMapping"]

broken = [f"{k} -> {v}" for k, v in mapping.items() if v not in libraries]
assert not broken, "artifactMapping targets missing from libraries (substitution would silently do nothing): " + \
    ", ".join(broken)

required_343 = {
    "org.lwjgl:lwjgl:3.4.3-mojang",
    "org.lwjgl:lwjgl-opengl:3.4.3-mojang",
    "org.lwjgl:lwjgl-openal:3.4.3-mojang",
    "org.lwjgl:lwjgl-sdl:3.4.3-mojang",
    "org.lwjgl:lwjgl-shaderc:3.4.3-mojang",
    "org.lwjgl:lwjgl-jemalloc:3.4.3-mojang",
    "org.lwjgl:lwjgl-spvc:3.4.3-mojang",
    "org.lwjgl:lwjgl-stb:3.4.3-mojang",
    "org.lwjgl:lwjgl-vma:3.4.3-mojang",
    "org.lwjgl:lwjgl-vulkan:3.4.3-mojang",
    "org.lwjgl:lwjgl-freetype:3.4.3-mojang-2.15.0",
    "org.lwjgl:lwjgl-freetype:3.4.3-mojang-2.15.0.3",
}
missing = sorted(required_343 - set(mapping))
assert not missing, "26.4 (LWJGL 3.4.3-mojang) modules without a mapping: " + ", ".join(missing)

leaked = sorted(k for k, v in libraries.items()
                if ":natives-" in k and not (isinstance(v, dict) and v.get("skip")))
assert not leaked, "natives classifier entries that would extract a desktop ELF: " + ", ".join(leaked)

android_343 = sorted(k for k in libraries
                     if k.endswith(":3.4.3") and "downloads" in libraries[k])
assert android_343, "expected plain LWJGL 3.4.3 replacement entries"
for key in android_343:
    url = libraries[key]["downloads"]["artifact"]["url"]
    assert "unilwjgl3-builder" in url, \
        f"{key} must download the Android build, got {url}"

# --- 8. JNA AAR resolution strips the '-mojang' suffix ---------------------
assert "private static MavenName toVanillaName" in mojson, \
    "MoJsonDownloader must still normalize '-mojang' suffixed names"
assert "toVanillaName(dependentLibrary.name)" in mojson
assert 'name.module.equals("jna")' in mojson, \
    "The JNA Android-natives special case must stay in place"

# --- 4b. Host ASAN harness for the hinter guard ----------------------------
gcc = shutil.which("gcc")
if gcc is None:
    print("gcc not available; skipped the elf_hinter harness")
else:
    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        stub = tmp_path / "inc"
        stub.mkdir()
        (stub / "log.h").write_text(
            "#pragma once\n"
            "#include <stdio.h>\n"
            "#include <limits.h>\n"
            "#define LOGE(...) ((void)0)\n"
            "#define LOGW(...) ((void)0)\n",
            encoding="utf-8")
        harness = tmp_path / "harness.c"
        harness.write_text(
            '#include "elf_hinter.h"\n'
            "int main(int argc, char** argv) {\n"
            "    if (argc < 2) return 2;\n"
            "    hinter_t h;\n"
            "    hinter_process(&h, argv[1]);\n"
            "    hinter_free(&h);\n"
            "    return 0;\n"
            "}\n",
            encoding="utf-8")

        # A 64-byte file that identifies as ELF32 but, read as ELF64, claims a
        # section table at 1 MiB - out of the 64-byte allocation. Without the
        # class guard the sh_type read is a heap-buffer-overflow.
        fake = tmp_path / "wrong_class.so"
        blob = bytearray(64)
        blob[0:4] = b"\x7fELF"
        blob[4] = 1          # EI_CLASS = ELFCLASS32
        blob[5] = 1          # EI_DATA  = little endian
        blob[6] = 1          # EI_VERSION
        blob[40:48] = (0x100000).to_bytes(8, "little")  # e_shoff as ELF64
        blob[60:62] = (1).to_bytes(2, "little")         # e_shnum as ELF64
        fake.write_bytes(bytes(blob))

        def build(source: Path, out: Path) -> None:
            # stdbool: the NDK toolchain provides bool through its headers, the
            # host one does not - force-include it for this harness only.
            cmd = [gcc, "-std=c11", "-D_GNU_SOURCE", "-fsanitize=address",
                   "-include", "stdbool.h",
                   "-I", str(stub), "-I", str(JNI), "-I", str(JNI / "jre_launcher"),
                   str(source), str(harness), "-o", str(out), "-ldl"]
            proc = subprocess.run(cmd, capture_output=True, text=True)
            assert proc.returncode == 0, f"gcc failed:\n{proc.stdout}\n{proc.stderr}"

        guarded_src = tmp_path / "elf_hinter_guarded.c"
        guarded_src.write_text(hinter_c, encoding="utf-8")
        guarded_bin = tmp_path / "hinter_guarded"
        build(guarded_src, guarded_bin)
        run = subprocess.run([str(guarded_bin), str(fake)], capture_output=True, text=True)
        assert run.returncode == 0, \
            "guarded hinter must survive a wrong-class ELF, got " \
            f"rc={run.returncode}\n{run.stdout}\n{run.stderr}"

        # Negative control: the same source with the guard removed must die.
        guard_block = (
            "    if(ehdr->e_ident[EI_CLASS] != P_ELFCLASS) {\n"
            '        LOGE("Hinter failed on %s: wrong elf class", lib_path);\n'
            "        result = false;\n"
            "        goto exit;\n"
            "    }\n\n")
        assert guard_block in hinter_c, "guard block text changed; update this smoke"
        unguarded_src = tmp_path / "elf_hinter_unguarded.c"
        unguarded_src.write_text(hinter_c.replace(guard_block, "", 1), encoding="utf-8")
        unguarded_bin = tmp_path / "hinter_unguarded"
        build(unguarded_src, unguarded_bin)
        run = subprocess.run([str(unguarded_bin), str(fake)], capture_output=True, text=True)
        assert run.returncode != 0, \
            "without the guard the wrong-class ELF must crash the scan"
        negative_output = run.stderr + run.stdout
        assert ("heap-buffer-overflow" in negative_output
                or "ERROR: AddressSanitizer" in negative_output), \
            "expected an ASAN memory error, got:\n" + negative_output

print("ALL PASSED")
