#!/usr/bin/env python3
"""Minecraft 26.x crashes at startup without the LWJGL shaderc natives.

renderpearl validates SPIR-V through org.lwjgl.util.shaderc.SPV
(`A required function is missing: spvSoftwareVersionString`), which needs
libshaderc.so for the device architecture. The unilwjgl3-builder releases never
shipped shaderc natives, so these entries used to be skip-only and the library
was never downloaded. Official Maven Central natives are desktop glibc builds
and dlopen() fails on Android with "Failed to dynamically load library ...
(error = null)", so the classifier jars must be the Android (bionic) builds
published by .github/workflows/shaderc-natives.yml. Each lwjgl-shaderc
substitution must now carry:

  * an android-keyed `natives` map (arch selection happens on the main entry,
    while the `:natives-linux` classifier keys stay skipped), and
  * classifier downloads pointing at the Android-built release jars with an
    exact size and NO baked sha1 (the launcher fetches the adjacent .sha1
    sidecar at launch), and
  * the unilwjgl classes artifact (same as every other LWJGL module).

Run: python3 tests/shaderc_natives_smoke.py
"""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SUBS_PATH = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "assets", "substitutions.json")
VERSIONS = ("3.4.1", "3.4.2", "3.4.3")
ARCH_MAP = {
    "android-arm": "natives-linux-arm32",
    "android-arm64": "natives-linux-arm64",
    "android-x86_64": "natives-linux",
    # LWJGL 3.4.x dropped 32-bit linux-x86 entirely; mapping it to the x64 jar
    # keeps 32-bit installs working exactly like they did before (the library
    # still fails to load there, but the version download itself succeeds).
    "android-x86": "natives-linux",
}
CLASSIFIERS = ("natives-linux-arm32", "natives-linux-arm64", "natives-linux")

failures = []


def check(cond, msg):
    if not cond:
        failures.append(msg)


def main():
    with open(SUBS_PATH, "r", encoding="utf-8") as f:
        subs = json.load(f)
    libraries = subs["libraries"]

    for ver in VERSIONS:
        key = "org.lwjgl:lwjgl-shaderc:%s" % ver
        entry = libraries.get(key)
        check(entry is not None, "missing main substitution %s" % key)
        if entry is None:
            continue

        natives = entry.get("natives") or {}
        for arch, expected_cls in ARCH_MAP.items():
            check(natives.get(arch) == expected_cls,
                  "%s: natives[%s] should be %s, got %r" % (key, arch, expected_cls, natives.get(arch)))

        classifiers = (entry.get("downloads") or {}).get("classifiers") or {}
        for cls in CLASSIFIERS:
            art = classifiers.get(cls)
            check(art is not None, "%s: missing classifier download %s" % (key, cls))
            if art is None:
                continue
            check("sha1" not in art,
                  "%s/%s: sha1 must be omitted (runtime fetches the .sha1 sidecar), got %r"
                  % (key, cls, art.get("sha1")))
            check(isinstance(art.get("size"), int) and art["size"] > 5_000_000,
                  "%s/%s: bad size %r (Android shaderc jars are 5-7 MB)" % (key, cls, art.get("size")))
            url = art.get("url") or ""
            check(url == "https://github.com/entitybrian69-bit/Aerix-launcher/releases/download/"
                         "debug-latest/lwjgl-shaderc-3.4.3-%s.jar" % cls,
                  "%s/%s: url should be the Android-built release jar, got %r" % (key, cls, url))
            # The android/ segment cache-busts the local file name, so a jar
            # downloaded by an older build (the glibc Maven one) can never be
            # mistaken for the Android-built jar and reused.
            check(art.get("path") == "org/lwjgl/lwjgl-shaderc/android/%s/lwjgl-shaderc-%s-%s.jar" % (ver, ver, cls)
                  if cls != "natives-linux" else
                  art.get("path") == "org/lwjgl/lwjgl-shaderc/android/%s/lwjgl-shaderc-%s-natives-linux.jar" % (ver, ver),
                  "%s/%s: unexpected path %r" % (key, cls, art.get("path")))

        # Every arch the launcher can run on must resolve to a real download.
        for arch, cls in natives.items():
            check(cls in classifiers,
                  "%s: natives[%s]=%s has no classifier download" % (key, arch, cls))

        # Classes stay on the unilwjgl build (matches the rest of the modules).
        artifact = (entry.get("downloads") or {}).get("artifact") or {}
        check("unilwjgl3-builder" in (artifact.get("url") or ""),
              "%s: classes artifact should come from unilwjgl3-builder" % key)

        # The plain classifier keys stay skipped: arch selection happens on the
        # main entry's natives map, never from the game's natives-linux entry.
        check(libraries.get(key + ":natives-linux") == {"skip": True},
              "%s:natives-linux must remain skip:true" % key)

    # Mojang's pinned artifact name maps onto the fixed 3.4.3 entry.
    check(subs["artifactMapping"].get("org.lwjgl:lwjgl-shaderc:3.4.3-mojang")
          == "org.lwjgl:lwjgl-shaderc:3.4.3",
          "artifactMapping must map lwjgl-shaderc 3.4.3-mojang -> 3.4.3")
    check(libraries.get("org.lwjgl:lwjgl-shaderc:3.4.3-mojang:natives-linux") == {"skip": True},
          "3.4.3-mojang:natives-linux must remain skip:true")
    check(libraries.get("org.lwjgl:lwjgl-shaderc-natives-linux:3.4.2") == {"skip": True},
          "legacy lwjgl-shaderc-natives-linux:3.4.2 must remain skip:true")

    # No shaderc main entry may be skip-only ever again (the 26.4 crash cause).
    for name, value in libraries.items():
        if name.startswith("org.lwjgl:lwjgl-shaderc:") and value == {"skip": True}:
            if ":natives" in name or name.endswith("-natives-linux:3.4.2"):
                continue  # classifier keys: skipping is correct
            failures.append("shaderc main entry %s is skip-only" % name)

    if failures:
        print("FAIL: shaderc natives substitution is incomplete:")
        for msg in failures:
            print("  - " + msg)
        return 1
    print("PASS: lwjgl-shaderc %s carry android natives maps + Android-built classifier downloads"
          % ", ".join(VERSIONS))
    return 0


if __name__ == "__main__":
    sys.exit(main())
